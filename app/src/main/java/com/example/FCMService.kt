package com.example

import android.util.Log
import com.example.data.CryptoManager
import com.example.data.SecureDatabaseHelper
import com.example.data.UserPreferencesRepository
import com.example.data.dataStore
import com.example.data.safeCurrentFirebaseUser
import com.example.notifications.FcmTokenManager
import com.example.notifications.InAppNotificationManager
import com.example.ui.Chat
import com.example.ui.Message
import com.example.utils.MessageSanitizer
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import java.util.UUID

class FCMService : FirebaseMessagingService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.d("FCMService", "FCM Registration Token refreshed")
        serviceScope.launch {
            FcmTokenManager.saveAndSyncToken(applicationContext, token)
        }
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        Log.d("FCMService", "FCM Message received from: ${remoteMessage.from}")

        val data = remoteMessage.data
        if (data["type"] == "story" || data["type"] == "story_reaction") {
            // Complete the bounded read before Android tears down the FCM service.
            kotlinx.coroutines.runBlocking {
                kotlinx.coroutines.withTimeoutOrNull(7000) {
                    try {
                        com.example.notifications.notifyStory(applicationContext, data)
                    } catch (e: Exception) {
                        Log.w("FCMService", "Story unavailable", e)
                    }
                }
            }
            return
        }

        val rawChatId = (data["chat_id"] ?: data["chatId"])?.takeIf { it.isNotBlank() } ?: return
        val rawSenderId = (data["sender_id"] ?: data["senderId"])?.takeIf { it.isNotBlank() } ?: return
        val rawSenderName = data["sender_name"] ?: data["senderName"] ?: remoteMessage.notification?.title ?: "Пользователь"
        val rawText = data["text"] ?: data["body"] ?: data["message"] ?: remoteMessage.notification?.body ?: "Новое сообщение"
        val chatTitle = data["chat_title"] ?: data["chatTitle"]
        val avatarUrl = data["avatar_url"] ?: data["sender_avatar"]
        val isGroup = data["is_group"]?.toBooleanStrictOrNull()
            ?: data["isGroup"]?.toBooleanStrictOrNull()
            ?: false
        val isChannel = data["is_channel"]?.toBooleanStrictOrNull()
            ?: data["isChannel"]?.toBooleanStrictOrNull()
            ?: false
        val isBot = data["is_bot"]?.toBooleanStrictOrNull()
            ?: data["isBot"]?.toBooleanStrictOrNull()
            ?: rawSenderId.startsWith("bot_", ignoreCase = true)

        val sanitizedText = MessageSanitizer.sanitize(rawText)
        val isExplicitMention = data["is_mention"]?.toBooleanStrictOrNull() == true ||
            data["isMention"]?.toBooleanStrictOrNull() == true

        val msgTimestamp = data["timestamp"]?.toLongOrNull() ?: System.currentTimeMillis()
        val messageId = (data["message_id"] ?: data["messageId"])?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()

        serviceScope.launch {
            try {
                InAppNotificationManager.init(applicationContext)
                val db = SecureDatabaseHelper.getInstance(applicationContext).database
                val activeAccount = db.userDao().getActiveAccount().firstOrNull()
                val firebaseUid = safeCurrentFirebaseUser()?.uid

                // Never notify for own echoed messages
                if (rawSenderId == activeAccount?.id || (!firebaseUid.isNullOrBlank() && rawSenderId == firebaseUid)) {
                    return@launch
                }

                val direct = rawChatId.startsWith("direct_")
                if (direct) {
                    val uid = firebaseUid ?: return@launch
                    if (activeAccount?.id != uid ||
                        com.example.data.repository.FirestoreChatRepositoryImpl.resolveOtherUserId(rawChatId, uid) != rawSenderId
                    ) return@launch
                }
                val cloudHistory = direct || rawChatId.startsWith("group_")
                if (cloudHistory) {
                    val hidden = UserPreferencesRepository(applicationContext.dataStore)
                        .hiddenMessages(rawChatId, firebaseUid.orEmpty()).first()
                    if (messageId in hidden || msgTimestamp in hidden.values) return@launch
                }

                // Skip duplicate delivery for messages already handled by real-time sync
                if (!InAppNotificationManager.markMessageNotifiedIfNew(rawChatId, messageId, msgTimestamp)) {
                    return@launch
                }

                val myUsername = activeAccount?.username
                    ?.removePrefix("@")
                    ?.takeIf { it.isNotBlank() }
                    ?.let { "@$it" }
                val isMention = isExplicitMention || (myUsername != null && sanitizedText.contains(myUsername, ignoreCase = true))

                // A push contains a preview, not the attachment. Replacing the synced row here
                // would discard its URL, or recreate a message after it was deleted.
                if (!cloudHistory) {
                    db.messageDao().insertMessage(Message(
                        id = messageId,
                        chatId = rawChatId,
                        senderId = rawSenderId,
                        senderDisplayName = rawSenderName,
                        senderAvatarUrl = avatarUrl,
                        text = CryptoManager.encrypt(sanitizedText),
                        timestamp = msgTimestamp,
                        isDelivered = true
                    ))
                }

                // Create or update local Chat entry while preserving mute state
                val existingChat = db.chatDao().getChatById(rawChatId)
                val updatedChat = if (cloudHistory && existingChat != null &&
                    existingChat.lastMessageTimestamp >= msgTimestamp && existingChat.lastMessage.isNotBlank()) {
                    existingChat
                } else if (existingChat != null) {
                    existingChat.copy(
                        lastMessage = sanitizedText,
                        lastMessageTimestamp = maxOf(existingChat.lastMessageTimestamp, msgTimestamp),
                        lastMessageSenderName = rawSenderName,
                        unreadCount = existingChat.unreadCount + 1
                    )
                } else {
                    Chat(
                        id = rawChatId,
                        title = chatTitle?.takeIf { it.isNotBlank() } ?: rawSenderName,
                        isChannel = isChannel,
                        isGroup = isGroup,
                        isBot = isBot,
                        lastMessage = sanitizedText,
                        lastMessageTimestamp = msgTimestamp,
                        lastMessageSenderName = rawSenderName,
                        unreadCount = 1,
                        isMuted = false
                    )
                }
                if (updatedChat != existingChat) db.chatDao().insertChat(updatedChat)

                val prefs = runCatching {
                    UserPreferencesRepository(applicationContext.dataStore).notificationPreferences.first()
                }.getOrDefault(UserPreferencesRepository.NotificationPreferences())

                if (!prefs.notificationsEnabled || updatedChat.isMuted) {
                    return@launch
                }

                InAppNotificationManager.dispatchIncomingNotification(
                    context = applicationContext,
                    chatId = rawChatId,
                    senderId = rawSenderId,
                    senderName = rawSenderName,
                    text = sanitizedText,
                    isMention = isMention,
                    chatTitle = chatTitle ?: updatedChat.title,
                    senderAvatarUrl = avatarUrl,
                    isGroup = updatedChat.isGroup,
                    isChannel = updatedChat.isChannel,
                    isBot = updatedChat.isBot,
                    mentionedUsername = if (isMention) myUsername else null,
                    messageId = messageId,
                    timestamp = msgTimestamp
                )

                com.example.analytics.FirebaseAnalyticsHelper.logMessageSendSuccess(
                    messageId = messageId,
                    chatId = rawChatId,
                    durationMs = 20L,
                    transportType = "fcm_push",
                    retryCount = 0,
                    wasCachedOffline = false
                )
            } catch (e: Exception) {
                Log.e("FCMService", "Error processing FCM push notification: ${e.message}", e)
            }
        }
    }
}
