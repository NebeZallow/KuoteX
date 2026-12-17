package com.example.notifications

import android.content.Context
import android.util.Log
import com.example.analytics.FirebaseAnalyticsHelper
import com.example.data.CryptoManager
import com.example.data.MessengerRepository
import com.example.data.SecureDatabaseHelper
import com.example.data.UserPreferencesRepository
import com.example.data.dataStore
import com.example.data.repository.FirestoreChatRepositoryImpl
import com.example.data.safeCurrentFirebaseUser
import com.example.di.Injector
import com.example.ui.BotService
import com.example.ui.Chat
import com.example.ui.Message
import com.example.ui.botapi.BotRegistry
import com.example.utils.MessageSanitizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class FCPNotification(
    val id: String = UUID.randomUUID().toString(),
    val chatId: String,
    val senderId: String,
    val senderName: String,
    val senderAvatarUrl: String? = null,
    val chatTitle: String? = null,
    val text: String,
    val isMention: Boolean = false,
    val isGroup: Boolean = false,
    val isChannel: Boolean = false,
    val isBot: Boolean = false,
    val mentionedUsername: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val offerContact: Boolean = false
)

typealias TelegramBubbleNotification = FCPNotification

object InAppNotificationManager {
    private const val TAG = "InAppNotification"
    private const val DEDUP_TTL_MS = 5 * 60 * 1000L

    private val dispatchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var appContext: Context? = null

    private val recentNotifiedKeys = ConcurrentHashMap<String, Long>()

    private val _currentBubble = MutableStateFlow<FCPNotification?>(null)
    val currentBubble: StateFlow<FCPNotification?> = _currentBubble.asStateFlow()

    // Global App Lifecycle State: Tracks whether user is actively in the application
    private val _isAppInForeground = MutableStateFlow(true)
    val isAppInForeground: StateFlow<Boolean> = _isAppInForeground.asStateFlow()

    // Current open chat ID inside the app (if any)
    private val _currentActiveChatId = MutableStateFlow<String?>(null)
    val currentActiveChatId: StateFlow<String?> = _currentActiveChatId.asStateFlow()

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    internal fun appContextOrNull(): Context? = appContext
        ?: runCatching { Injector.get().context.applicationContext }.getOrNull()

    fun setAppForeground(isInForeground: Boolean) {
        _isAppInForeground.value = isInForeground
        if (!isInForeground) {
            _currentBubble.value = null
        }
    }

    fun setActiveChatId(chatId: String?) {
        _currentActiveChatId.value = chatId
        if (chatId != null && _currentBubble.value?.chatId == chatId) {
            _currentBubble.value = null
        }
        if (!chatId.isNullOrBlank()) {
            appContextOrNull()?.let { ctx ->
                NotificationHelper.cancelChatNotifications(ctx, chatId)
            }
        }
    }

    /**
     * Prevents duplicate notifications for the same message arriving via multiple channels
     * (e.g., FCM push + Firestore real-time listener + WorkManager sync).
     */
    fun markMessageNotifiedIfNew(
        chatId: String,
        messageId: String? = null,
        timestamp: Long = System.currentTimeMillis()
    ): Boolean {
        val now = System.currentTimeMillis()
        if (recentNotifiedKeys.size > 256) {
            recentNotifiedKeys.entries.removeIf { now - it.value > DEDUP_TTL_MS }
        }
        val keys = buildList {
            if (!messageId.isNullOrBlank()) add("$chatId:id:$messageId")
            if (timestamp > 0L) add("$chatId:ts:$timestamp")
        }
        if (keys.isEmpty()) return true
        for (key in keys) {
            val previous = recentNotifiedKeys[key]
            if (previous != null && now - previous < DEDUP_TTL_MS) {
                return false
            }
        }
        keys.forEach { key -> recentNotifiedKeys[key] = now }
        return true
    }

    /**
     * Evaluates whether an incoming message should trigger a notification based on global settings
     * and per-chat mute status (users, bots, groups, channels).
     */
    internal fun shouldNotifyForChat(
        notificationsEnabled: Boolean,
        inAppBubblesEnabled: Boolean,
        isChatMuted: Boolean,
        isInForeground: Boolean,
        activeChatId: String?,
        targetChatId: String,
        forceSystemNotification: Boolean
    ): NotificationRoute {
        if (isChatMuted) return NotificationRoute.SUPPRESSED
        val showShade = !isInForeground || forceSystemNotification
        return if (showShade) {
            if (!notificationsEnabled && !forceSystemNotification) {
                NotificationRoute.SUPPRESSED
            } else {
                NotificationRoute.SHADE
            }
        } else {
            if (activeChatId == targetChatId || !inAppBubblesEnabled) {
                NotificationRoute.SUPPRESSED
            } else {
                NotificationRoute.IN_APP_BUBBLE
            }
        }
    }

    internal enum class NotificationRoute {
        SUPPRESSED,
        IN_APP_BUBBLE,
        SHADE
    }

    /**
     * Unified Divided Notification Dispatcher:
     * - Suppresses all alerts if chat/bot/group/channel has notifications muted (`chat.isMuted == true`)
     * - IF user is IN THE APP: triggers floating in-app FCP banner (unless inside the target chat or disabled)
     * - IF user is NOT IN THE APP (or [forceSystemNotification] is true): triggers Android Notification Shade
     */
    fun dispatchIncomingNotification(
        context: Context,
        chatId: String,
        senderId: String,
        senderName: String,
        text: String,
        isMention: Boolean = false,
        chatTitle: String? = null,
        senderAvatarUrl: String? = null,
        isGroup: Boolean = false,
        isChannel: Boolean = false,
        isBot: Boolean = false,
        mentionedUsername: String? = null,
        forceSystemNotification: Boolean = false,
        messageId: String? = null,
        timestamp: Long = System.currentTimeMillis()
    ) {
        init(context)
        dispatchScope.launch {
            dispatchIncomingNotificationSuspend(
                context = context.applicationContext,
                chatId = chatId,
                senderId = senderId,
                senderName = senderName,
                text = text,
                isMention = isMention,
                chatTitle = chatTitle,
                senderAvatarUrl = senderAvatarUrl,
                isGroup = isGroup,
                isChannel = isChannel,
                isBot = isBot,
                mentionedUsername = mentionedUsername,
                forceSystemNotification = forceSystemNotification,
                messageId = messageId,
                timestamp = timestamp
            )
        }
    }

    suspend fun dispatchIncomingNotificationSuspend(
        context: Context,
        chatId: String,
        senderId: String,
        senderName: String,
        text: String,
        isMention: Boolean = false,
        chatTitle: String? = null,
        senderAvatarUrl: String? = null,
        isGroup: Boolean = false,
        isChannel: Boolean = false,
        isBot: Boolean = false,
        mentionedUsername: String? = null,
        forceSystemNotification: Boolean = false,
        messageId: String? = null,
        timestamp: Long = System.currentTimeMillis()
    ) {
        val appCtx = context.applicationContext
        val prefs = runCatching {
            UserPreferencesRepository(appCtx.dataStore).notificationPreferences.first()
        }.getOrDefault(UserPreferencesRepository.NotificationPreferences())

        val existingChat = runCatching {
            SecureDatabaseHelper.getInstance(appCtx).database.chatDao().getChatById(chatId)
        }.getOrNull()

        val resolvedIsMuted = existingChat?.isMuted == true
        val resolvedIsGroup = existingChat?.isGroup ?: isGroup
        val resolvedIsChannel = existingChat?.isChannel ?: isChannel
        val resolvedIsBot = existingChat?.isBot ?: (isBot || senderId.startsWith("bot_", ignoreCase = true))
        val resolvedTitle = chatTitle?.takeIf { it.isNotBlank() } ?: existingChat?.title

        val route = shouldNotifyForChat(
            notificationsEnabled = prefs.notificationsEnabled,
            inAppBubblesEnabled = prefs.inAppBubblesEnabled,
            isChatMuted = resolvedIsMuted,
            isInForeground = _isAppInForeground.value,
            activeChatId = _currentActiveChatId.value,
            targetChatId = chatId,
            forceSystemNotification = forceSystemNotification
        )

        val owner = safeCurrentFirebaseUser()?.uid
        val offerContact = owner != null && !resolvedIsBot && !resolvedIsGroup && !resolvedIsChannel &&
            canOfferContact(owner, chatId, senderId, existingChat) && runCatching {
                UserPreferencesRepository(appCtx.dataStore).claimContactPrompt(owner, chatId)
            }.getOrDefault(false)

        when (route) {
            NotificationRoute.SUPPRESSED -> return
            NotificationRoute.IN_APP_BUBBLE -> {
                _currentBubble.value = FCPNotification(
                    offerContact = offerContact,
                    id = messageId ?: UUID.randomUUID().toString(),
                    chatId = chatId,
                    senderId = senderId,
                    senderName = senderName,
                    senderAvatarUrl = senderAvatarUrl,
                    chatTitle = resolvedTitle,
                    text = text,
                    isMention = isMention,
                    isGroup = resolvedIsGroup,
                    isChannel = resolvedIsChannel,
                    isBot = resolvedIsBot,
                    mentionedUsername = mentionedUsername,
                    timestamp = timestamp
                )
            }
            NotificationRoute.SHADE -> {
                NotificationHelper.showMessageNotification(
                    offerContact = offerContact,
                    context = appCtx,
                    chatId = chatId,
                    senderId = senderId,
                    senderName = senderName,
                    text = text,
                    isMention = isMention,
                    chatTitle = resolvedTitle,
                    senderAvatarUrl = senderAvatarUrl,
                    isGroup = resolvedIsGroup,
                    isChannel = resolvedIsChannel,
                    isBot = resolvedIsBot,
                    soundEnabled = prefs.soundsEnabled,
                    mentionsHighPriority = prefs.mentionsHighPriority,
                    timestamp = timestamp
                )
            }
        }
    }

    /**
     * Convenience entry point used by bot replies and real-time Firestore chat listeners
     * when application Context may be provided via [init].
     */
    fun notifyIncomingMessageIfEligible(
        chatId: String,
        senderId: String,
        senderName: String,
        text: String,
        messageId: String? = null,
        timestamp: Long = System.currentTimeMillis(),
        chatTitle: String? = null,
        senderAvatarUrl: String? = null,
        isGroup: Boolean = false,
        isChannel: Boolean = false,
        isBot: Boolean = false,
        context: Context? = null
    ) {
        val ctx = context?.applicationContext ?: appContextOrNull() ?: return
        if (chatId.isBlank() || senderId.isBlank()) return
        if (!markMessageNotifiedIfNew(chatId, messageId, timestamp)) return

        dispatchScope.launch {
            val db = runCatching { SecureDatabaseHelper.getInstance(ctx).database }.getOrNull()
            val activeAccount = runCatching { db?.userDao()?.getActiveAccount()?.firstOrNull() }.getOrNull()
            val firebaseUid = safeCurrentFirebaseUser()?.uid
            if (senderId == activeAccount?.id || (!firebaseUid.isNullOrBlank() && senderId == firebaseUid)) {
                return@launch
            }
            val myUsername = activeAccount?.username
                ?.removePrefix("@")
                ?.takeIf { it.isNotBlank() }
                ?.let { "@$it" }
            val cleanText = MessageSanitizer.sanitize(text)
            val isMention = myUsername != null && cleanText.contains(myUsername, ignoreCase = true)

            dispatchIncomingNotificationSuspend(
                context = ctx,
                chatId = chatId,
                senderId = senderId,
                senderName = senderName,
                text = cleanText,
                isMention = isMention,
                chatTitle = chatTitle,
                senderAvatarUrl = senderAvatarUrl,
                isGroup = isGroup,
                isChannel = isChannel,
                isBot = isBot,
                mentionedUsername = if (isMention) myUsername else null,
                messageId = messageId,
                timestamp = timestamp
            )
        }
    }

    fun postNotification(notification: FCPNotification, currentActiveChatId: String? = null) {
        val activeChat = currentActiveChatId ?: _currentActiveChatId.value
        if (activeChat != null && activeChat == notification.chatId) {
            return
        }
        _currentBubble.value = notification
    }

    fun dismissBubble() {
        _currentBubble.value = null
    }

    fun dismissIfChatId(chatId: String) {
        if (_currentBubble.value?.chatId == chatId) {
            _currentBubble.value = null
        }
    }

    fun markAsRead(chatId: String, context: Context, onCompleted: () -> Unit = {}) {
        val appCtx = context.applicationContext
        dispatchScope.launch {
            try {
                handleMarkAsRead(appCtx, chatId)
            } catch (e: Exception) {
                Log.e(TAG, "Error marking as read: ${e.message}")
            } finally {
                CoroutineScope(Dispatchers.Main).launch {
                    onCompleted()
                }
            }
        }
    }

    fun sendReply(
        chatId: String,
        replyText: String,
        context: Context,
        onCompleted: () -> Unit = {}
    ) {
        if (replyText.isBlank()) return
        val appCtx = context.applicationContext
        dispatchScope.launch {
            try {
                handleQuickReply(
                    context = appCtx,
                    chatId = chatId,
                    replyText = replyText,
                    transportType = "bubble_quick_reply"
                )
            } catch (e: Exception) {
                Log.e(TAG, "Error sending reply: ${e.message}")
            } finally {
                CoroutineScope(Dispatchers.Main).launch {
                    onCompleted()
                }
            }
        }
    }

    internal fun canOfferContact(owner: String, chatId: String, sender: String, chat: Chat?): Boolean =
        sender != owner && FirestoreChatRepositoryImpl.resolveOtherUserId(chatId, owner) == sender &&
            chat?.isContact != true && chat?.isActionMenuDismissed != true && chat?.isBlocked != true &&
            chat?.isGroup != true && chat?.isChannel != true && chat?.isBot != true

    internal suspend fun addContactFromNotification(chatId: String, sender: String, name: String): Boolean {
        val owner = safeCurrentFirebaseUser()?.uid ?: return false
        val repository = Injector.get().messengerRepository
        if (repository.activeAccountFlow.firstOrNull()?.id != owner) return false
        val chat = repository.getChatById(chatId)
        if (!canOfferContact(owner, chatId, sender, chat)) return false
        repository.setPeerContact(owner, sender, name.ifBlank { chat?.title.orEmpty() }, true)
        return true
    }

    internal suspend fun handleMarkAsRead(context: Context, chatId: String) {
        val appCtx = context.applicationContext
        val db = SecureDatabaseHelper.getInstance(appCtx).database
        val activeAccount = db.userDao().getActiveAccount().firstOrNull()
        val firebaseUid = safeCurrentFirebaseUser()?.uid?.takeIf { it.isNotBlank() }
        val localUserId = activeAccount?.id ?: firebaseUid ?: ""

        if (localUserId.isNotBlank()) {
            db.messageDao().markAsRead(chatId, localUserId)
        }
        val chat = db.chatDao().getChatById(chatId)
        if (chat != null) {
            db.chatDao().insertChat(chat.copy(unreadCount = 0))
        }

        if (chatId.startsWith("direct_") && firebaseUid != null) {
            val peerId = FirestoreChatRepositoryImpl.resolveOtherUserId(chatId, firebaseUid)
            if (peerId != null) {
                val firestoreRepo = runCatching { Injector.get().firestoreChatRepository }.getOrNull()
                firestoreRepo?.markMessagesAsRead(chatId, firebaseUid, peerId)
            }
        }

        NotificationHelper.cancelChatNotifications(appCtx, chatId)
        dismissIfChatId(chatId)
    }

    internal suspend fun handleQuickReply(
        context: Context,
        chatId: String,
        replyText: String,
        transportType: String,
        notificationId: Int = -1
    ): Boolean {
        val sanitizedReply = MessageSanitizer.sanitize(replyText)
        if (sanitizedReply.isBlank()) return false

        val appCtx = context.applicationContext
        val db = SecureDatabaseHelper.getInstance(appCtx).database
        val activeAccount = db.userDao().getActiveAccount().firstOrNull()
        val firebaseUid = safeCurrentFirebaseUser()?.uid?.takeIf { it.isNotBlank() }
        val senderId = activeAccount?.id ?: firebaseUid ?: return false
        val chat = db.chatDao().getChatById(chatId)

        // Mark unread messages in this chat as read when user replies
        db.messageDao().markAsRead(chatId, senderId)
        if (chat != null && chat.unreadCount > 0) {
            db.chatDao().insertChat(chat.copy(unreadCount = 0))
        }

        var sentMessageId = UUID.randomUUID().toString()

        if (chatId.startsWith("direct_")) {
            val effectiveUid = firebaseUid ?: senderId
            val peerId = FirestoreChatRepositoryImpl.resolveOtherUserId(chatId, effectiveUid)
            val firestoreRepo = runCatching { Injector.get().firestoreChatRepository }.getOrNull()
            if (peerId != null && firestoreRepo != null) {
                val sendResult = firestoreRepo.sendMessage(
                    chatId = chatId,
                    senderId = effectiveUid,
                    receiverId = peerId,
                    text = sanitizedReply
                )
                sendResult.getOrNull()?.let { sentMessageId = it.id }
                firestoreRepo.markMessagesAsRead(chatId, effectiveUid, peerId)
            } else {
                insertLocalReplyAndUpdateChat(db, chat, chatId, senderId, activeAccount?.displayName, sanitizedReply, sentMessageId)
            }
        } else {
            val replyMsg = insertLocalReplyAndUpdateChat(
                db = db,
                chat = chat,
                chatId = chatId,
                senderId = senderId,
                senderDisplayName = activeAccount?.displayName,
                sanitizedReply = sanitizedReply,
                messageId = sentMessageId
            )

            // Clear shade / bubble immediately so inline reply spinner finishes before any bot response arrives
            if (notificationId != -1) {
                NotificationHelper.cancelNotification(appCtx, notificationId)
            } else {
                NotificationHelper.cancelChatNotifications(appCtx, chatId)
            }
            dismissIfChatId(chatId)

            val effectiveChat: Chat = chat ?: Chat(
                id = chatId,
                title = chatId,
                isBot = chatId.equals("botfather", ignoreCase = true) || BotRegistry.getBot(chatId) != null,
                lastMessage = sanitizedReply,
                lastMessageTimestamp = replyMsg.timestamp
            )
            if (effectiveChat.isBot || chatId.equals("botfather", ignoreCase = true) || effectiveChat.isGroup) {
                runCatching {
                    BotRegistry.initAndAwait(db.botDao())
                    val messengerRepo: MessengerRepository = runCatching { Injector.get().messengerRepository }.getOrElse {
                        MessengerRepository(
                            botDao = db.botDao(),
                            userDao = db.userDao(),
                            chatDao = db.chatDao(),
                            messageDao = db.messageDao(),
                            groupMemberDao = db.groupMemberDao(),
                            draftDao = db.draftDao(),
                            contactDao = db.contactDao(),
                            paymentTransactionDao = db.paymentTransactionDao(),
                            queuedMessageDao = db.queuedMessageDao(),
                            sharedPrefs = appCtx.getSharedPreferences("neon_messenger_prefs", Context.MODE_PRIVATE),
                            webSocketManager = Injector.get().webSocketManager,
                            groupInviteLinkDao = db.groupInviteLinkDao(),
                            groupJoinRequestDao = db.groupJoinRequestDao(),
                            userPrivacyRuleDao = db.userPrivacyRuleDao(),
                            channelPostCommentDao = db.channelPostCommentDao()
                        )
                    }
                    BotService.handleMessage(
                        message = replyMsg.copy(text = sanitizedReply),
                        chat = effectiveChat,
                        repository = messengerRepo,
                        senderUsername = activeAccount?.username
                    )
                }.onFailure { err ->
                    Log.w(TAG, "Bot dispatch from quick reply failed: ${err.message}")
                }
            }

            FirebaseAnalyticsHelper.logMessageSendSuccess(
                messageId = sentMessageId,
                chatId = chatId,
                durationMs = 25L,
                transportType = transportType,
                retryCount = 0,
                wasCachedOffline = false
            )
            return true
        }

        if (notificationId != -1) {
            NotificationHelper.cancelNotification(appCtx, notificationId)
        } else {
            NotificationHelper.cancelChatNotifications(appCtx, chatId)
        }
        dismissIfChatId(chatId)

        FirebaseAnalyticsHelper.logMessageSendSuccess(
            messageId = sentMessageId,
            chatId = chatId,
            durationMs = 25L,
            transportType = transportType,
            retryCount = 0,
            wasCachedOffline = false
        )
        return true
    }

    private suspend fun insertLocalReplyAndUpdateChat(
        db: com.example.data.AppDatabase,
        chat: Chat?,
        chatId: String,
        senderId: String,
        senderDisplayName: String?,
        sanitizedReply: String,
        messageId: String
    ): Message {
        val encryptedText = CryptoManager.encrypt(sanitizedReply)
        val now = System.currentTimeMillis()
        val replyMsg = Message(
            id = messageId,
            chatId = chatId,
            senderId = senderId,
            senderDisplayName = senderDisplayName?.takeIf { it.isNotBlank() },
            text = encryptedText,
            timestamp = now,
            isDelivered = true,
            isRead = true
        )
        db.messageDao().insertMessage(replyMsg)
        if (chat != null) {
            db.chatDao().insertChat(
                chat.copy(
                    lastMessage = sanitizedReply,
                    lastMessageTimestamp = now,
                    lastMessageSenderName = senderDisplayName?.takeIf { it.isNotBlank() } ?: "Вы",
                    unreadCount = 0
                )
            )
        }
        return replyMsg
    }

    internal fun clearTestState() {
        recentNotifiedKeys.clear()
        _currentBubble.value = null
        _currentActiveChatId.value = null
        _isAppInForeground.value = true
    }
}
