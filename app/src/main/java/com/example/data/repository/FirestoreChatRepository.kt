package com.example.data.repository

import android.util.Log
import com.example.analytics.AnalyticsTracker
import com.example.analytics.FirebaseAnalyticsHelper
import com.example.crypto.E2EKeyExchangeRepository
import com.example.crypto.E2ESessionState
import com.example.crypto.GroupSessionManager
import com.example.crypto.SignalProtocolManager
import com.example.data.ChatDao
import com.example.data.CryptoManager
import com.example.data.DraftDao
import com.example.data.MessageDao
import com.example.data.QueuedMessage
import com.example.data.QueuedMessageDao
import com.example.ui.Chat
import com.example.ui.Draft
import com.example.ui.Message
import com.example.data.FirestoreClientProvider
import com.example.data.OperationType
import com.example.data.UserPreferencesRepository
import com.example.data.handleFirestoreError
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import java.security.GeneralSecurityException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Firestore-based Chat Repository Interface.
 * Handles 1-on-1 direct message persistence, real-time syncing between two users,
 * read receipts, and typing status updates with cloud Firestore and local Room caching.
 */
interface FirestoreChatRepository {

    /**
     * Retrieves or creates a deterministic direct chat between two users.
     */
    suspend fun getOrCreateDirectChat(
        currentUserId: String,
        otherUserId: String,
        currentUserName: String = "",
        otherUserName: String = ""
    ): Result<Chat>

    /**
     * Sends a message between two users:
     * 1. Persists optimistically in Room.
     * 2. Pushes document to Firestore collection 'chats/{chatId}/messages/{messageId}'.
     * 3. Updates conversation metadata in 'chats/{chatId}'.
     * 4. Updates delivery status to delivered upon successful cloud push.
     */
    suspend fun sendMessage(
        chatId: String,
        senderId: String,
        receiverId: String,
        text: String,
        audioPath: String? = null,
        mediaPath: String? = null,
        mediaType: String? = null,
        documentData: String? = null,
        locationData: String? = null,
        replyToMessageId: String? = null,
        replyToMessageText: String? = null,
        expiresIn: Long? = null
    ): Result<Message>

    /**
     * Real-time stream of messages for a chat synced from Firestore.
     * Automatically updates local Room cache upon receiving remote messages from the other user.
     */
    fun observeMessagesRealtime(chatId: String): Flow<List<Message>>

    /**
     * Real-time stream of chats for a user from Firestore.
     */
    fun observeUserChatsRealtime(userId: String): Flow<List<Chat>>

    /**
     * Marks all messages from the other user as read in both Firestore and local Room.
     */
    suspend fun markMessagesAsRead(chatId: String, currentUserId: String, otherUserId: String): Result<Unit>

    /**
     * Sets user's real-time typing status in a direct chat.
     */
    suspend fun setTypingStatus(chatId: String, userId: String, isTyping: Boolean): Result<Unit>

    /**
     * Real-time stream of typing status for the other participant.
     */
    fun observeTypingStatus(chatId: String, otherUserId: String): Flow<Boolean>

    /**
     * Sets or updates reaction on a message in Firestore and local Room.
     */
    suspend fun setMessageReaction(chatId: String, messageId: String, reaction: String?): Result<Unit>

    /**
     * Deletes a message from Firestore and Room.
     */
    suspend fun deleteMessage(chatId: String, messageId: String, forEveryone: Boolean = true): Result<Unit>

    /**
     * Syncs any locally pending / offline queued messages to Firestore.
     */
    suspend fun syncPendingMessages(): Result<Int>

    /**
     * Local Room accessors
     */
    fun getLocalMessages(chatId: String): Flow<List<Message>>
    fun getLocalChats(): Flow<List<Chat>>
    suspend fun saveDraft(chatId: String, draftText: String)
    suspend fun getDraft(chatId: String): Draft?
    suspend fun clearDraft(chatId: String)
}

/**
 * Production implementation of FirestoreChatRepository.
 */
class FirestoreChatRepositoryImpl(
    private val chatDao: ChatDao,
    private val messageDao: MessageDao,
    private val queuedMessageDao: QueuedMessageDao,
    private val draftDao: DraftDao,
    private val firestoreProvider: () -> FirebaseFirestore? = { FirestoreClientProvider.getFirestoreOrNull() },
    private val signalProtocolManager: SignalProtocolManager? = null,
    private val e2eKeyExchangeRepository: E2EKeyExchangeRepository? = null,
    private val groupSessionManager: GroupSessionManager? = null,
    private val userPreferencesRepository: UserPreferencesRepository? = null
) : FirestoreChatRepository {

    private val repositoryScope = CoroutineScope(Dispatchers.IO)

    companion object {
        private const val TAG = "FirestoreChatRepo"
        private const val CHATS_COLLECTION = "chats"
        private const val MESSAGES_SUBCOLLECTION = "messages"
        private const val TYPING_SUBCOLLECTION = "typing"
        private const val ENCRYPTED_PREVIEW_LABEL = "🔒 Зашифрованное сообщение"
        private const val ENCRYPTED_REPLY_LABEL = "🔒 Ответ на сообщение"
        private const val GROUP_CHAT_ID_PREFIX = "group_"

        /**
         * Computes a deterministic chat channel ID for two users so both users access the exact same document.
         */
        fun getDirectChatId(userA: String, userB: String): String {
            return if (userA < userB) "direct_${userA}_${userB}" else "direct_${userB}_${userA}"
        }

        /**
         * Extracts the other participant UID from a deterministic `direct_<uidA>_<uidB>` chat ID.
         */
        fun resolveOtherUserId(chatId: String, knownUserId: String): String? {
            if (!chatId.startsWith("direct_") || knownUserId.isBlank()) return null
            val body = chatId.removePrefix("direct_")
            val prefix = "${knownUserId}_"
            if (body.startsWith(prefix)) {
                return body.removePrefix(prefix).takeIf { it.isNotBlank() }
            }
            val suffix = "_${knownUserId}"
            if (body.endsWith(suffix)) {
                return body.removeSuffix(suffix).takeIf { it.isNotBlank() }
            }
            return null
        }
    }

    private fun getFirestore(): FirebaseFirestore? {
        return try {
            firestoreProvider()
        } catch (e: Exception) {
            Log.w(TAG, "Firestore not available: ${e.message}")
            null
        }
    }

    /**
     * Resolves whether [chatId] is a group conversation. Group chat IDs generated by the
     * app carry the `group_` prefix; legacy Room chats are checked via the [Chat.isGroup] flag.
     */
    private suspend fun isGroupChat(chatId: String): Boolean {
        if (chatId.startsWith(GROUP_CHAT_ID_PREFIX)) return true
        return try {
            chatDao.getChatById(chatId)?.isGroup == true
        } catch (e: Exception) {
            Log.w(TAG, "Failed to resolve group flag for chat $chatId: ${e.message}")
            false
        }
    }

    /**
     * Offline queue helper. The stored payload stays plaintext locally (SQLCipher-protected
     * Room DB); E2E encryption happens at dispatch time in [syncPendingMessages].
     */
    private suspend fun queueForRetry(
        messageId: String,
        chatId: String,
        senderId: String,
        text: String,
        audioPath: String?,
        mediaPath: String?,
        mediaType: String?,
        documentData: String?,
        replyToMessageId: String?,
        replyToMessageText: String?,
        expiresIn: Long?,
        status: String
    ) {
        queuedMessageDao.insertQueuedMessage(
            QueuedMessage(
                id = messageId,
                chatId = chatId,
                senderId = senderId,
                text = text,
                audioPath = audioPath,
                mediaPath = mediaPath,
                mediaType = mediaType,
                documentData = documentData,
                replyToMessageId = replyToMessageId,
                replyToMessageText = replyToMessageText,
                expiresIn = expiresIn,
                status = status
            )
        )
    }

    override suspend fun getOrCreateDirectChat(
        currentUserId: String,
        otherUserId: String,
        currentUserName: String,
        otherUserName: String
    ): Result<Chat> = withContext(Dispatchers.IO) {
        val chatId = getDirectChatId(currentUserId, otherUserId)
        val chatTitle = otherUserName.ifBlank { "User $otherUserId" }

        // 1. Check local Room DB first
        val existingLocalChat = chatDao.getChatById(chatId)
        val localChat = existingLocalChat ?: Chat(
            id = chatId,
            title = chatTitle,
            isChannel = false,
            isGroup = false,
            isBot = false,
            isSecret = false,
            lastMessage = "",
            lastMessageTimestamp = System.currentTimeMillis(),
            unreadCount = 0
        ).also { chatDao.insertChat(it) }

        // 2. Ensure Firestore chat document exists
        val db = getFirestore()
        if (db != null) {
            val chatDocPath = "$CHATS_COLLECTION/$chatId"
            try {
                val chatDocRef = db.collection(CHATS_COLLECTION).document(chatId)
                val snapshot = chatDocRef.get().await()
                if (!snapshot.exists()) {
                    val initialData = hashMapOf<String, Any>(
                        "id" to chatId,
                        "participants" to listOf(currentUserId, otherUserId),
                        "participantNames" to mapOf(
                            currentUserId to currentUserName,
                            otherUserId to otherUserName
                        ),
                        "lastMessage" to "",
                        "lastMessageTimestamp" to System.currentTimeMillis(),
                        "lastSenderId" to "",
                        "unreadCounts" to mapOf(
                            currentUserId to 0,
                            otherUserId to 0
                        ),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "isDirect" to true
                    )
                    chatDocRef.set(initialData, SetOptions.merge()).await()
                    Log.d(TAG, "✅ Direct Firestore chat created: $chatId")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.WRITE, chatDocPath)
            }
        }

        Result.success(localChat)
    }

    override suspend fun sendMessage(
        chatId: String,
        senderId: String,
        receiverId: String,
        text: String,
        audioPath: String?,
        mediaPath: String?,
        mediaType: String?,
        documentData: String?,
        locationData: String?,
        replyToMessageId: String?,
        replyToMessageText: String?,
        expiresIn: Long?
    ): Result<Message> = withContext(Dispatchers.IO) {
        val messageId = java.util.UUID.randomUUID().toString()
        val timestamp = System.currentTimeMillis()
        val expiresAt = expiresIn?.let { timestamp + it }

        val localMessage = Message(
            id = messageId,
            chatId = chatId,
            senderId = senderId,
            text = text,
            audioPath = audioPath,
            mediaPath = mediaPath,
            mediaType = mediaType,
            documentData = documentData,
            locationData = locationData,
            replyToMessageId = replyToMessageId,
            replyToMessageText = replyToMessageText,
            timestamp = timestamp,
            expiresAt = expiresAt,
            isDelivered = false,
            isRead = false
        )

        // 1. Optimistic local persistence in Room
        try {
            messageDao.insertMessage(
                localMessage.copy(
                    text = CryptoManager.encrypt(text),
                    audioPath = audioPath?.let { CryptoManager.encrypt(it) },
                    mediaPath = mediaPath?.let { CryptoManager.encrypt(it) },
                    documentData = documentData?.let { CryptoManager.encrypt(it) }
                )
            )

            // Update parent local chat
            val currentChat = chatDao.getChatById(chatId)
            if (currentChat != null) {
                chatDao.insertChat(
                    currentChat.copy(
                        lastMessage = text,
                        lastMessageTimestamp = timestamp,
                        lastMessageSenderName = "You"
                    )
                )
            }
            draftDao.clearDraft(chatId)
        } catch (e: Exception) {
            Log.e(TAG, "Local message persistence error", e)
        }

        // 2. Dispatch to Firebase Firestore (fail-closed E2E encryption for direct peers)
        val db = getFirestore()
        if (db == null) {
            // Queue for offline background sync
            val queued = QueuedMessage(
                id = messageId,
                chatId = chatId,
                senderId = senderId,
                text = text,
                audioPath = audioPath,
                mediaPath = mediaPath,
                mediaType = mediaType,
                documentData = documentData,
                replyToMessageId = replyToMessageId,
                replyToMessageText = replyToMessageText,
                expiresIn = expiresIn,
                status = "QUEUED"
            )
            queuedMessageDao.insertQueuedMessage(queued)
            return@withContext Result.success(localMessage)
        }

        val effectiveReceiverId = receiverId.ifBlank { resolveOtherUserId(chatId, senderId).orEmpty() }
        val wireText: String
        val wireLastMessage: String
        val wireReplyText: String?
        var wireAudioPath: String? = audioPath
        var wireMediaPath: String? = mediaPath
        var wireDocumentData: String? = documentData
        var wireLocationData: String? = locationData

        when {
            // --- Group chat: Signal Sender Keys E2E (fail-closed) ---
            isGroupChat(chatId) && groupSessionManager != null && senderId.isNotBlank() -> {
                try {
                    wireText = groupSessionManager.encryptGroupMessage(chatId, senderId, text)
                    wireAudioPath = audioPath?.takeIf { it.isNotBlank() }?.let {
                        groupSessionManager.encryptGroupMessage(chatId, senderId, it)
                    }
                    wireMediaPath = mediaPath?.takeIf { it.isNotBlank() }?.let {
                        groupSessionManager.encryptGroupMessage(chatId, senderId, it)
                    }
                    wireDocumentData = documentData?.takeIf { it.isNotBlank() }?.let {
                        groupSessionManager.encryptGroupMessage(chatId, senderId, it)
                    }
                    wireLocationData = locationData?.takeIf { it.isNotBlank() }?.let {
                        groupSessionManager.encryptGroupMessage(chatId, senderId, it)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Group E2E encryption unavailable, queueing message for retry: ${e.message}")
                    queueForRetry(
                        messageId = messageId,
                        chatId = chatId,
                        senderId = senderId,
                        text = text,
                        audioPath = audioPath,
                        mediaPath = mediaPath,
                        mediaType = mediaType,
                        documentData = documentData,
                        replyToMessageId = replyToMessageId,
                        replyToMessageText = replyToMessageText,
                        expiresIn = expiresIn,
                        status = "WAITING_E2E_KEY"
                    )
                    return@withContext Result.success(localMessage)
                }
                wireLastMessage = ENCRYPTED_PREVIEW_LABEL
                wireReplyText = replyToMessageText?.takeIf { it.isNotBlank() }?.let { ENCRYPTED_REPLY_LABEL }
            }

            // --- Direct chat: pairwise X3DH / PQXDH + Double Ratchet (fail-closed) ---
            effectiveReceiverId.isNotBlank() && signalProtocolManager != null && e2eKeyExchangeRepository != null -> {
            val sessionResult = e2eKeyExchangeRepository.ensureSessionWithPeer(effectiveReceiverId)
            val sessionState = sessionResult.getOrNull()
            if (sessionResult.isFailure) {
                val err = sessionResult.exceptionOrNull()
                if (err is GeneralSecurityException) {
                    return@withContext Result.failure(err)
                }
                queueForRetry(
                    messageId = messageId,
                    chatId = chatId,
                    senderId = senderId,
                    text = text,
                    audioPath = audioPath,
                    mediaPath = mediaPath,
                    mediaType = mediaType,
                    documentData = documentData,
                    replyToMessageId = replyToMessageId,
                    replyToMessageText = replyToMessageText,
                    expiresIn = expiresIn,
                    status = "QUEUED"
                )
                return@withContext Result.success(localMessage)
            }
            if (sessionState == E2ESessionState.IDENTITY_KEY_CHANGED) {
                return@withContext Result.failure(
                    GeneralSecurityException("Ключ безопасности собеседника изменился. Подтвердите новый ключ.")
                )
            }
            if (sessionState != E2ESessionState.ESTABLISHED) {
                // Fail-closed: never push plaintext to Firestore if peer bundle is missing; queue for retry
                queueForRetry(
                    messageId = messageId,
                    chatId = chatId,
                    senderId = senderId,
                    text = text,
                    audioPath = audioPath,
                    mediaPath = mediaPath,
                    mediaType = mediaType,
                    documentData = documentData,
                    replyToMessageId = replyToMessageId,
                    replyToMessageText = replyToMessageText,
                    expiresIn = expiresIn,
                    status = "WAITING_E2E_KEY"
                )
                return@withContext Result.success(localMessage)
            }

            wireText = try {
                signalProtocolManager.encryptForPeer(effectiveReceiverId, text)
            } catch (sec: GeneralSecurityException) {
                return@withContext Result.failure(sec)
            }
            // Attachment references (storage URLs, document payloads, location payloads) are
            // encrypted with the same session so they never travel to Firestore in plaintext.
            try {
                wireAudioPath = audioPath?.takeIf { it.isNotBlank() }?.let {
                    signalProtocolManager.encryptForPeer(effectiveReceiverId, it)
                }
                wireMediaPath = mediaPath?.takeIf { it.isNotBlank() }?.let {
                    signalProtocolManager.encryptForPeer(effectiveReceiverId, it)
                }
                wireDocumentData = documentData?.takeIf { it.isNotBlank() }?.let {
                    signalProtocolManager.encryptForPeer(effectiveReceiverId, it)
                }
                wireLocationData = locationData?.takeIf { it.isNotBlank() }?.let {
                    signalProtocolManager.encryptForPeer(effectiveReceiverId, it)
                }
            } catch (sec: GeneralSecurityException) {
                return@withContext Result.failure(sec)
            }
            wireLastMessage = ENCRYPTED_PREVIEW_LABEL
            wireReplyText = replyToMessageText?.takeIf { it.isNotBlank() }?.let { ENCRYPTED_REPLY_LABEL }
            }

            // --- Legacy / plaintext transport (bots, channels, E2E unavailable) ---
            else -> {
                wireText = text
                wireLastMessage = text
                wireReplyText = replyToMessageText
            }
        }

        val msgPath = "$CHATS_COLLECTION/$chatId/$MESSAGES_SUBCOLLECTION/$messageId"
        try {
            val messagePayload = hashMapOf<String, Any?>(
                "id" to messageId,
                "chatId" to chatId,
                "senderId" to senderId,
                "receiverId" to effectiveReceiverId.ifBlank { receiverId },
                "text" to wireText,
                "audioPath" to wireAudioPath,
                "mediaPath" to wireMediaPath,
                "mediaType" to mediaType,
                "documentData" to wireDocumentData,
                "locationData" to wireLocationData,
                "replyToMessageId" to replyToMessageId,
                "replyToMessageText" to wireReplyText,
                "timestamp" to timestamp,
                "expiresAt" to expiresAt,
                "isDelivered" to true,
                "isRead" to false,
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            val chatRef = db.collection(CHATS_COLLECTION).document(chatId)
            val msgRef = chatRef.collection(MESSAGES_SUBCOLLECTION).document(messageId)

            // Firestore Batch write
            val batch = db.batch()
            batch.set(msgRef, messagePayload)
            batch.set(
                chatRef,
                mapOf(
                    "lastMessage" to wireLastMessage,
                    "lastMessageTimestamp" to timestamp,
                    "lastSenderId" to senderId,
                    "unreadCounts.$effectiveReceiverId" to FieldValue.increment(1)
                ),
                SetOptions.merge()
            )

            batch.commit().await()

            // 3. Mark delivered in local Room DB
            messageDao.updateMessageDelivery(messageId, true)
            Log.d(TAG, "🔥 [Firestore Sync] Message $messageId synced to cloud chat $chatId")

            AnalyticsTracker.logChatAction(
                action = "firestore_message_sent",
                chatId = chatId,
                metadata = mapOf(
                    "message_id" to messageId,
                    "length" to text.length
                )
            )

            Result.success(localMessage.copy(isDelivered = true))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, msgPath)
            queueForRetry(
                messageId = messageId,
                chatId = chatId,
                senderId = senderId,
                text = text,
                audioPath = audioPath,
                mediaPath = mediaPath,
                mediaType = mediaType,
                documentData = documentData,
                replyToMessageId = replyToMessageId,
                replyToMessageText = replyToMessageText,
                expiresIn = expiresIn,
                status = "FAILED"
            )
            Result.success(localMessage)
        }
    }

    override fun observeMessagesRealtime(chatId: String): Flow<List<Message>> = callbackFlow {
        // Offline-first: immediately stream locally cached Room messages so full history is
        // available instantly while offline or before Firestore delivers network updates.
        val localCacheJob = launch {
            messageDao.getMessagesForChat(chatId).collect { cachedList ->
                trySend(cachedList.map { decryptMessage(it) })
            }
        }

        val db = getFirestore()
        if (db == null) {
            awaitClose { localCacheJob.cancel() }
            return@callbackFlow
        }

        val pathForMessages = "$CHATS_COLLECTION/$chatId/$MESSAGES_SUBCOLLECTION"
        var listener: ListenerRegistration? = null
        try {
            listener = db.collection(CHATS_COLLECTION)
                .document(chatId)
                .collection(MESSAGES_SUBCOLLECTION)
                .orderBy("timestamp", Query.Direction.ASCENDING)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        // Room cache stream stays active even if Firestore listener errors or is offline.
                        handleFirestoreError(error, OperationType.LIST, pathForMessages)
                        return@addSnapshotListener
                    }

                    if (snapshot != null) {
                        val rawMessages = snapshot.documents.mapNotNull { doc ->
                            parseMessageDocument(doc, chatId)
                        }

                        // Decrypt remote Signal envelopes on Dispatchers.IO before caching/emitting
                        repositoryScope.launch {
                            val currentUid = runCatching { FirebaseAuth.getInstance().currentUser?.uid }.getOrNull().orEmpty()
                            var needsOtpReplenish = false
                            // Own group messages whose envelope cannot be decrypted locally keep the
                            // optimistic plaintext copy already stored in Room (skip overwrite).
                            val failedOwnGroupMessages = HashSet<String>()
                            val decryptedMessages = rawMessages.map { raw ->
                                when {
                                    // --- Group Sender Keys envelope (e2e:gsk:<distId>:<payload>) ---
                                    raw.text.startsWith(GroupSessionManager.WIRE_PREFIX) -> {
                                        val plain = groupSessionManager?.decryptGroupMessage(chatId, raw.senderId, raw.text)
                                        val resolved = plain?.takeUnless { it == SignalProtocolManager.DECRYPTION_FAILED }
                                        if (resolved == null && raw.senderId == currentUid) {
                                            failedOwnGroupMessages.add(raw.id)
                                        }
                                        raw.copy(
                                            text = resolved ?: ENCRYPTED_PREVIEW_LABEL,
                                            audioPath = decryptGroupAttachmentField(raw.audioPath, chatId, raw.senderId),
                                            mediaPath = decryptGroupAttachmentField(raw.mediaPath, chatId, raw.senderId),
                                            documentData = decryptGroupAttachmentField(raw.documentData, chatId, raw.senderId),
                                            locationData = decryptGroupAttachmentField(raw.locationData, chatId, raw.senderId),
                                            isE2EEncrypted = true
                                        )
                                    }
                                    // --- Direct pairwise envelope or strict-mode downgrade check ---
                                    raw.text.startsWith("e2e:") || (chatId.startsWith("direct_") && raw.text.isNotBlank()) -> {
                                        if (raw.text.startsWith("e2e:signal:3:") && raw.senderId != currentUid) {
                                            needsOtpReplenish = true
                                        }
                                        val peerId = if (raw.senderId == currentUid) {
                                            resolveOtherUserId(chatId, currentUid) ?: raw.senderId
                                        } else {
                                            raw.senderId
                                        }
                                        val plain = signalProtocolManager?.decryptFromPeer(peerId, raw.text)
                                            ?: raw.text
                                        raw.copy(
                                            text = plain,
                                            audioPath = decryptDirectAttachmentField(raw.audioPath, peerId),
                                            mediaPath = decryptDirectAttachmentField(raw.mediaPath, peerId),
                                            documentData = decryptDirectAttachmentField(raw.documentData, peerId),
                                            locationData = decryptDirectAttachmentField(raw.locationData, peerId),
                                            isE2EEncrypted = raw.text.startsWith("e2e:") &&
                                                plain != SignalProtocolManager.DECRYPTION_FAILED &&
                                                plain != SignalProtocolManager.DOWNGRADE_REJECTED
                                        )
                                    }
                                    else -> raw
                                }
                            }

                            if (needsOtpReplenish && currentUid.isNotBlank()) {
                                runCatching {
                                    e2eKeyExchangeRepository?.replenishOneTimePreKeysIfNeeded(currentUid)
                                }
                            }

                            val cacheEnabled = userPreferencesRepository?.offlineMessageCacheEnabled?.firstOrNull() ?: true
                            if (cacheEnabled) {
                                val toPersist = decryptedMessages
                                    .filterNot { it.id in failedOwnGroupMessages }
                                    .map { msg ->
                                        msg.copy(
                                            text = CryptoManager.encrypt(msg.text),
                                            audioPath = msg.audioPath?.let { CryptoManager.encrypt(it) },
                                            mediaPath = msg.mediaPath?.let { CryptoManager.encrypt(it) },
                                            documentData = msg.documentData?.let { CryptoManager.encrypt(it) }
                                        )
                                    }
                                if (toPersist.isNotEmpty()) {
                                    messageDao.insertMessages(toPersist)
                                    val maxPerChat = userPreferencesRepository?.maxCachedMessagesPerChat?.firstOrNull()
                                        ?: UserPreferencesRepository.DEFAULT_MAX_CACHED_MESSAGES_PER_CHAT
                                    if (maxPerChat > 0) {
                                        messageDao.trimChatMessageCache(chatId, maxPerChat)
                                    }
                                }
                                userPreferencesRepository?.recordChatCacheSync(chatId)
                            } else {
                                trySend(decryptedMessages)
                            }
                        }
                    }
                }
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, pathForMessages)
        }

        awaitClose {
            localCacheJob.cancel()
            listener?.remove()
        }
    }.flowOn(Dispatchers.IO)

    /**
     * Decrypts a group attachment reference field previously encrypted by [encryptGroupMessage].
     * Non-envelope values pass through unchanged; failed decryptions keep the original value.
     */
    private suspend fun decryptGroupAttachmentField(
        value: String?,
        groupId: String,
        senderId: String
    ): String? {
        val envelope = value?.takeIf { it.startsWith(GroupSessionManager.WIRE_PREFIX) } ?: return value
        if (groupSessionManager == null) return value
        val plain = groupSessionManager.decryptGroupMessage(groupId, senderId, envelope)
        return plain.takeUnless { it == SignalProtocolManager.DECRYPTION_FAILED } ?: value
    }

    /**
     * Decrypts a direct-chat attachment reference field previously encrypted by [SignalProtocolManager.encryptForPeer].
     * Non-envelope values pass through unchanged; failed decryptions keep the original value.
     */
    private fun decryptDirectAttachmentField(value: String?, peerId: String): String? {
        val envelope = value?.takeIf { it.startsWith("e2e:") } ?: return value
        if (signalProtocolManager == null) return value
        return signalProtocolManager.tryDecryptFromPeer(peerId, envelope) ?: value
    }

    override fun observeUserChatsRealtime(userId: String): Flow<List<Chat>> = callbackFlow {
        // Offline-first: emit locally cached Room chats immediately
        val localChatsJob = launch {
            chatDao.getAllChats().collect { cachedChats ->
                trySend(cachedChats)
            }
        }

        val db = getFirestore()
        if (db == null) {
            awaitClose { localChatsJob.cancel() }
            return@callbackFlow
        }

        var listener: ListenerRegistration? = null
        try {
            listener = db.collection(CHATS_COLLECTION)
                .whereArrayContains("participants", userId)
                .orderBy("lastMessageTimestamp", Query.Direction.DESCENDING)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        handleFirestoreError(error, OperationType.LIST, CHATS_COLLECTION)
                        return@addSnapshotListener
                    }

                    if (snapshot != null) {
                        val chats = snapshot.documents.mapNotNull { doc ->
                            val id = doc.getString("id") ?: doc.id
                            val participants = (doc.get("participants") as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
                            val otherId = participants.firstOrNull { it != userId } ?: ""
                            val participantNames = doc.get("participantNames") as? Map<*, *>
                            val title = (participantNames?.get(otherId) as? String)?.ifBlank { null }
                                ?: "User $otherId"
                            val lastMessage = doc.getString("lastMessage") ?: ""
                            val lastTimestamp = doc.getLong("lastMessageTimestamp") ?: 0L
                            val unreadMap = doc.get("unreadCounts") as? Map<*, *>
                            val unread = (unreadMap?.get(userId) as? Number)?.toInt() ?: 0

                            Chat(
                                id = id,
                                title = title,
                                lastMessage = lastMessage,
                                lastMessageTimestamp = lastTimestamp,
                                unreadCount = unread
                            )
                        }

                        // Persist to local Room; localChatsJob automatically emits updated list
                        repositoryScope.launch {
                            for (chat in chats) {
                                val existing = chatDao.getChatById(chat.id)
                                if (existing != null) {
                                    chatDao.insertChat(existing.copy(
                                        lastMessage = chat.lastMessage,
                                        lastMessageTimestamp = chat.lastMessageTimestamp,
                                        unreadCount = chat.unreadCount
                                    ))
                                } else {
                                    chatDao.insertChat(chat)
                                }
                            }
                        }
                    }
                }
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, CHATS_COLLECTION)
        }

        awaitClose {
            localChatsJob.cancel()
            listener?.remove()
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun markMessagesAsRead(
        chatId: String,
        currentUserId: String,
        otherUserId: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        // 1. Update local Room DB
        messageDao.markAsRead(chatId, currentUserId)
        val chat = chatDao.getChatById(chatId)
        if (chat != null) {
            chatDao.insertChat(chat.copy(unreadCount = 0))
        }

        // 2. Update Firestore
        val db = getFirestore() ?: return@withContext Result.success(Unit)
        val messagesPath = "$CHATS_COLLECTION/$chatId/$MESSAGES_SUBCOLLECTION"
        try {
            val unreadDocs = db.collection(CHATS_COLLECTION)
                .document(chatId)
                .collection(MESSAGES_SUBCOLLECTION)
                .whereEqualTo("senderId", otherUserId)
                .whereEqualTo("isRead", false)
                .get()
                .await()

            val batch = db.batch()
            for (doc in unreadDocs.documents) {
                batch.update(doc.reference, "isRead", true)
            }

            // Reset current user's unread counter
            val chatRef = db.collection(CHATS_COLLECTION).document(chatId)
            batch.update(chatRef, "unreadCounts.$currentUserId", 0)

            batch.commit().await()
            Log.d(TAG, "✅ Marked ${unreadDocs.size()} messages as read for chat $chatId")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, messagesPath)
            Result.failure(e)
        }
    }

    override suspend fun setTypingStatus(
        chatId: String,
        userId: String,
        isTyping: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val db = getFirestore() ?: return@withContext Result.success(Unit)
        val typingPath = "$CHATS_COLLECTION/$chatId/$TYPING_SUBCOLLECTION/$userId"
        try {
            db.collection(CHATS_COLLECTION)
                .document(chatId)
                .collection(TYPING_SUBCOLLECTION)
                .document(userId)
                .set(
                    mapOf(
                        "isTyping" to isTyping,
                        "timestamp" to FieldValue.serverTimestamp()
                    ),
                    SetOptions.merge()
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, typingPath)
            Result.failure(e)
        }
    }

    override fun observeTypingStatus(chatId: String, otherUserId: String): Flow<Boolean> = callbackFlow {
        val db = getFirestore()
        if (db == null) {
            trySend(false)
            awaitClose { }
            return@callbackFlow
        }

        val typingPath = "$CHATS_COLLECTION/$chatId/$TYPING_SUBCOLLECTION/$otherUserId"
        var listener: ListenerRegistration? = null
        try {
            listener = db.collection(CHATS_COLLECTION)
                .document(chatId)
                .collection(TYPING_SUBCOLLECTION)
                .document(otherUserId)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        handleFirestoreError(error, OperationType.GET, typingPath)
                        trySend(false)
                        return@addSnapshotListener
                    }
                    val isTyping = snapshot?.getBoolean("isTyping") ?: false
                    trySend(isTyping)
                }
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, typingPath)
            trySend(false)
        }

        awaitClose { listener?.remove() }
    }.flowOn(Dispatchers.IO)

    override suspend fun setMessageReaction(
        chatId: String,
        messageId: String,
        reaction: String?
    ): Result<Unit> = withContext(Dispatchers.IO) {
        messageDao.updateReaction(messageId, reaction ?: "")
        val db = getFirestore() ?: return@withContext Result.success(Unit)
        val msgPath = "$CHATS_COLLECTION/$chatId/$MESSAGES_SUBCOLLECTION/$messageId"
        try {
            db.collection(CHATS_COLLECTION)
                .document(chatId)
                .collection(MESSAGES_SUBCOLLECTION)
                .document(messageId)
                .update("reaction", reaction ?: FieldValue.delete())
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, msgPath)
            Result.failure(e)
        }
    }

    override suspend fun deleteMessage(
        chatId: String,
        messageId: String,
        forEveryone: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        messageDao.deleteMessage(messageId)
        if (!forEveryone) return@withContext Result.success(Unit)

        val db = getFirestore() ?: return@withContext Result.success(Unit)
        val msgPath = "$CHATS_COLLECTION/$chatId/$MESSAGES_SUBCOLLECTION/$messageId"
        try {
            db.collection(CHATS_COLLECTION)
                .document(chatId)
                .collection(MESSAGES_SUBCOLLECTION)
                .document(messageId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, msgPath)
            Result.failure(e)
        }
    }

    override suspend fun syncPendingMessages(): Result<Int> = withContext(Dispatchers.IO) {
        val db = getFirestore() ?: return@withContext Result.failure(Exception("Firestore unavailable"))
        val pending = queuedMessageDao.getPendingQueueList()
        var syncedCount = 0

        for (queued in pending) {
            val msgPath = "$CHATS_COLLECTION/${queued.chatId}/$MESSAGES_SUBCOLLECTION/${queued.id}"
            try {
                val receiverId = resolveOtherUserId(queued.chatId, queued.senderId)
                val wireText: String
                val wireLastMessage: String
                val wireReplyText: String?
                val wireAudioPath: String?
                val wireMediaPath: String?
                val wireDocumentData: String?

                when {
                    // --- Group chat: Sender Keys E2E, fail-closed until distribution is published ---
                    isGroupChat(queued.chatId) && groupSessionManager != null -> {
                        try {
                            wireText = groupSessionManager.encryptGroupMessage(queued.chatId, queued.senderId, queued.text)
                            wireAudioPath = queued.audioPath?.takeIf { it.isNotBlank() }?.let {
                                groupSessionManager.encryptGroupMessage(queued.chatId, queued.senderId, it)
                            }
                            wireMediaPath = queued.mediaPath?.takeIf { it.isNotBlank() }?.let {
                                groupSessionManager.encryptGroupMessage(queued.chatId, queued.senderId, it)
                            }
                            wireDocumentData = queued.documentData?.takeIf { it.isNotBlank() }?.let {
                                groupSessionManager.encryptGroupMessage(queued.chatId, queued.senderId, it)
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.w(TAG, "Group E2E encryption unavailable for queued message, will retry: ${e.message}")
                            continue
                        }
                        wireLastMessage = ENCRYPTED_PREVIEW_LABEL
                        wireReplyText = queued.replyToMessageText?.takeIf { it.isNotBlank() }?.let { ENCRYPTED_REPLY_LABEL }
                    }

                    // --- Direct chat: pairwise session must be established first ---
                    receiverId != null && signalProtocolManager != null && e2eKeyExchangeRepository != null -> {
                        val sessionState = e2eKeyExchangeRepository.ensureSessionWithPeer(receiverId).getOrNull()
                        if (sessionState != E2ESessionState.ESTABLISHED) {
                            // Skip syncing this queued message until peer's PreKeyBundle is available/trusted
                            continue
                        }
                        try {
                            wireText = signalProtocolManager.encryptForPeer(receiverId, queued.text)
                            wireAudioPath = queued.audioPath?.takeIf { it.isNotBlank() }?.let {
                                signalProtocolManager.encryptForPeer(receiverId, it)
                            }
                            wireMediaPath = queued.mediaPath?.takeIf { it.isNotBlank() }?.let {
                                signalProtocolManager.encryptForPeer(receiverId, it)
                            }
                            wireDocumentData = queued.documentData?.takeIf { it.isNotBlank() }?.let {
                                signalProtocolManager.encryptForPeer(receiverId, it)
                            }
                        } catch (sec: GeneralSecurityException) {
                            Log.w(TAG, "Skipping pending message sync due to E2E error: ${sec.message}")
                            continue
                        }
                        wireLastMessage = ENCRYPTED_PREVIEW_LABEL
                        wireReplyText = queued.replyToMessageText?.takeIf { it.isNotBlank() }?.let { ENCRYPTED_REPLY_LABEL }
                    }

                    else -> {
                        wireText = queued.text
                        wireLastMessage = queued.text
                        wireReplyText = queued.replyToMessageText
                        wireAudioPath = queued.audioPath
                        wireMediaPath = queued.mediaPath
                        wireDocumentData = queued.documentData
                    }
                }

                val payload = hashMapOf<String, Any?>(
                    "id" to queued.id,
                    "chatId" to queued.chatId,
                    "senderId" to queued.senderId,
                    "receiverId" to receiverId,
                    "text" to wireText,
                    "audioPath" to wireAudioPath,
                    "mediaPath" to wireMediaPath,
                    "mediaType" to queued.mediaType,
                    "documentData" to wireDocumentData,
                    "replyToMessageId" to queued.replyToMessageId,
                    "replyToMessageText" to wireReplyText,
                    "timestamp" to queued.createdAt,
                    "isDelivered" to true,
                    "isRead" to false,
                    "createdAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }

                val chatRef = db.collection(CHATS_COLLECTION).document(queued.chatId)
                val msgRef = chatRef.collection(MESSAGES_SUBCOLLECTION).document(queued.id)

                val batch = db.batch()
                batch.set(msgRef, payload)
                batch.set(
                    chatRef,
                    mapOf(
                        "lastMessage" to wireLastMessage,
                        "lastMessageTimestamp" to queued.createdAt,
                        "lastSenderId" to queued.senderId
                    ),
                    SetOptions.merge()
                )
                batch.commit().await()

                messageDao.updateMessageDelivery(queued.id, true)
                queuedMessageDao.deleteQueuedMessage(queued.id)
                syncedCount++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.WRITE, msgPath)
            }
        }

        Result.success(syncedCount)
    }

    override fun getLocalMessages(chatId: String): Flow<List<Message>> {
        return messageDao.getMessagesForChat(chatId)
            .map { list -> list.map { decryptMessage(it) } }
            .flowOn(Dispatchers.IO)
    }

    override fun getLocalChats(): Flow<List<Chat>> {
        return chatDao.getAllChats().flowOn(Dispatchers.IO)
    }

    override suspend fun saveDraft(chatId: String, draftText: String) {
        if (draftText.isBlank()) {
            draftDao.clearDraft(chatId)
        } else {
            draftDao.insertDraft(Draft(chatId, draftText))
        }
    }

    override suspend fun getDraft(chatId: String): Draft? = draftDao.getDraft(chatId)

    override suspend fun clearDraft(chatId: String) = draftDao.clearDraft(chatId)

    private fun parseMessageDocument(doc: DocumentSnapshot, chatId: String): Message? {
        val id = doc.getString("id") ?: doc.id
        val senderId = doc.getString("senderId") ?: return null
        val text = doc.getString("text") ?: ""
        val timestamp = doc.getLong("timestamp") ?: System.currentTimeMillis()
        val isDelivered = doc.getBoolean("isDelivered") ?: true
        val isRead = doc.getBoolean("isRead") ?: false
        val audioPath = doc.getString("audioPath")
        val mediaPath = doc.getString("mediaPath")
        val mediaType = doc.getString("mediaType")
        val documentData = doc.getString("documentData")
        val locationData = doc.getString("locationData")
        val replyToMessageId = doc.getString("replyToMessageId")
        val replyToMessageText = doc.getString("replyToMessageText")
        val replyAuthorName = doc.getString("replyAuthorName")
        val replySourceChatId = doc.getString("replySourceChatId")
        val replySourceChatTitle = doc.getString("replySourceChatTitle")
        val replyIsFragmentQuote = doc.getBoolean("replyIsFragmentQuote") ?: false
        val reaction = doc.getString("reaction")
        val expiresAt = doc.getLong("expiresAt")

        return Message(
            id = id,
            chatId = chatId,
            senderId = senderId,
            text = text,
            audioPath = audioPath,
            mediaPath = mediaPath,
            mediaType = mediaType,
            documentData = documentData,
            locationData = locationData,
            replyToMessageId = replyToMessageId,
            replyToMessageText = replyToMessageText,
            replyAuthorName = replyAuthorName,
            replySourceChatId = replySourceChatId,
            replySourceChatTitle = replySourceChatTitle,
            replyIsFragmentQuote = replyIsFragmentQuote,
            timestamp = timestamp,
            reaction = reaction,
            expiresAt = expiresAt,
            isDelivered = isDelivered,
            isRead = isRead
        )
    }

    private fun decryptMessage(msg: Message): Message {
        return msg.copy(
            text = CryptoManager.decrypt(msg.text),
            audioPath = msg.audioPath?.let { CryptoManager.decrypt(it) },
            mediaPath = msg.mediaPath?.let { CryptoManager.decrypt(it) },
            documentData = msg.documentData?.let { CryptoManager.decrypt(it) }
        )
    }
}
