package com.example.data.repository

import android.util.Log
import com.example.analytics.AnalyticsTracker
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
import com.example.data.safeCurrentFirebaseUser
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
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
    private val userPreferencesRepository: UserPreferencesRepository? = null
) : FirestoreChatRepository {

    companion object {
        private const val TAG = "FirestoreChatRepo"
        private const val CHATS_COLLECTION = "chats"
        private const val MESSAGES_SUBCOLLECTION = "messages"
        private const val TYPING_SUBCOLLECTION = "typing"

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

        internal fun buildChatPreviewText(
            text: String,
            mediaType: String?,
            documentData: String?,
            audioPath: String?
        ): String {
            val cleaned = text.trim()
            if (cleaned.isNotEmpty()) return cleaned.take(4000)

            val docJson = documentData?.takeIf { it.isNotBlank() }?.let { raw ->
                runCatching { org.json.JSONObject(raw) }.getOrNull()
            }
            val normalizedType = mediaType?.trim()?.lowercase().orEmpty()
            return when {
                normalizedType == "video_note" -> "📹 Видеосообщение"
                normalizedType == "voice_note" -> "🎤 Голосовое сообщение"
                normalizedType == "video" -> "🎬 Видео"
                normalizedType == "image" || normalizedType == "photo" -> "📷 Фото"
                normalizedType == "sticker" -> "Стикер"
                normalizedType == "gif" -> "GIF"
                normalizedType == "audio" || !audioPath.isNullOrBlank() -> {
                    val title = docJson?.optString("title", "").orEmpty().trim()
                        .ifBlank { docJson?.optString("fileName", "").orEmpty().trim() }
                    if (title.isNotEmpty()) "🎵 $title".take(4000) else "🎵 Аудио"
                }
                normalizedType == "file" || docJson != null -> {
                    val name = docJson?.optString("name", "").orEmpty().trim()
                        .ifBlank { docJson?.optString("title", "").orEmpty().trim() }
                    if (name.isNotEmpty()) "📎 $name".take(4000) else "📎 Файл"
                }
                else -> ""
            }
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

    private suspend fun commitMessage(
        db: FirebaseFirestore,
        message: QueuedMessage,
        receiverId: String,
        retry: Boolean = false
    ) {
        val payload = mapOf(
            "id" to message.id,
            "chatId" to message.chatId,
            "senderId" to message.senderId,
            "receiverId" to receiverId,
            "text" to message.text,
            "audioPath" to message.audioPath,
            "mediaPath" to message.mediaPath,
            "mediaType" to message.mediaType,
            "documentData" to message.documentData,
            "locationData" to message.locationData,
            "replyToMessageId" to message.replyToMessageId,
            "replyToMessageText" to message.replyToMessageText?.take(500),
            "timestamp" to message.createdAt,
            "expiresAt" to message.expiresIn?.let { message.createdAt + it },
            "isDelivered" to true,
            "isRead" to false,
            "createdAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }
        val chatRef = db.collection(CHATS_COLLECTION).document(message.chatId)
        val messageRef = chatRef.collection(MESSAGES_SUBCOLLECTION).document(message.id)
        val previewText = buildChatPreviewText(
            text = message.text,
            mediaType = message.mediaType,
            documentData = message.documentData,
            audioPath = message.audioPath
        )
        val preview = mutableMapOf<String, Any>(
            "lastMessage" to previewText,
            "lastMessageTimestamp" to message.createdAt,
            "lastSenderId" to message.senderId
        )
        // set(merge) interprets dotted keys literally. Merge the recipient's
        // nested unread count without replacing the other participants' counts.
        if (receiverId.isNotBlank()) {
            preview["unreadCounts"] = mapOf(receiverId to FieldValue.increment(1L))
        }
        if (retry) {
            // A worker may restart after the server committed but before Room
            // removed the queued row. Never increment the unread count twice.
            db.runTransaction { transaction ->
                val existing = transaction.get(messageRef)
                if (existing.exists()) {
                    check(existing.getString("senderId") == message.senderId &&
                        existing.getString("chatId") == message.chatId)
                } else {
                    transaction.set(messageRef, payload)
                    transaction.set(chatRef, preview, SetOptions.merge())
                }
                Unit
            }.await()
        } else {
            val batch = db.batch()
            batch.set(messageRef, payload)
            batch.set(chatRef, preview, SetOptions.merge())
            batch.commit().await()
        }
    }

    override suspend fun getOrCreateDirectChat(
        currentUserId: String,
        otherUserId: String,
        currentUserName: String,
        otherUserName: String
    ): Result<Chat> = withContext(Dispatchers.IO) {
        val chatId = getDirectChatId(currentUserId, otherUserId)
        val chatTitle = otherUserName.ifBlank { otherUserId }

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
            messageDao.insertMessage(localMessage.encryptedForCache())
            val currentChat = chatDao.getChatById(chatId)
            if (currentChat != null) {
                val localPreview = buildChatPreviewText(
                    text = text,
                    mediaType = mediaType,
                    documentData = documentData,
                    audioPath = audioPath
                )
                chatDao.insertChat(
                    currentChat.copy(
                        lastMessage = localPreview,
                        lastMessageTimestamp = timestamp,
                        lastMessageSenderName = "Вы"
                    )
                )
            }
            draftDao.clearDraft(chatId)
        } catch (e: Exception) {
            Log.e(TAG, "Local message persistence error", e)
        }

        val outgoing = QueuedMessage(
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
            expiresIn = expiresIn,
            createdAt = timestamp
        )
        val db = getFirestore()
        if (db == null) {
            queuedMessageDao.insertQueuedMessage(outgoing)
            return@withContext Result.success(localMessage)
        }

        val effectiveReceiverId = receiverId.ifBlank { resolveOtherUserId(chatId, senderId).orEmpty() }
        val msgPath = "$CHATS_COLLECTION/$chatId/$MESSAGES_SUBCOLLECTION/$messageId"
        try {
            commitMessage(db, outgoing, effectiveReceiverId)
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
            if (e is com.google.firebase.firestore.FirebaseFirestoreException &&
                e.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED &&
                mediaType in listOf("voice", "video_note")) {
                messageDao.deleteMessage(messageId)
                return@withContext Result.failure(IllegalStateException("Нет разрешения отправлять голосовые или видеосообщения в этот чат"))
            }
            handleFirestoreError(e, OperationType.WRITE, msgPath)
            queuedMessageDao.insertQueuedMessage(outgoing.copy(status = "FAILED"))
            Result.success(localMessage)
        }
    }

    override fun observeMessagesRealtime(chatId: String): Flow<List<Message>> {
        // Room is authoritative while caching is enabled. With caching disabled keep
        // the server history in memory and merge only unsent local messages.
        val remote = flow<List<Message>?> {
            emit(null)
            val db = getFirestore() ?: return@flow
            val path = "$CHATS_COLLECTION/$chatId/$MESSAGES_SUBCOLLECTION"
            try {
                db.collection(path)
                    .orderBy("timestamp", Query.Direction.ASCENDING)
                    .snapshots(MetadataChanges.INCLUDE)
                    .collect { snapshot ->
                        val cacheEnabled = userPreferencesRepository?.offlineMessageCacheEnabled?.firstOrNull() ?: true
                        if (!cacheEnabled) {
                            emit(snapshot.documents.mapNotNull { doc ->
                                firestoreMessage(doc.id, chatId, doc.data.orEmpty())
                            })
                            return@collect
                        }

                        val changes = snapshot.getDocumentChanges(MetadataChanges.INCLUDE)
                        val changed = changes.mapNotNull { change ->
                            val doc = change.document
                            // An optimistic local write may be rolled back. Only an
                            // acknowledged snapshot can replace our queued copy.
                            if (doc.metadata.hasPendingWrites()) return@mapNotNull null
                            if (change.type == DocumentChange.Type.REMOVED) {
                                val cached = messageDao.getMessageById(doc.id)
                                if (cached?.chatId == chatId && cached.isDelivered) {
                                    messageDao.deleteMessage(doc.id)
                                }
                                null
                            } else {
                                firestoreMessage(doc.id, chatId, doc.data)
                            }
                        }
                        val maxPerChat = userPreferencesRepository?.maxCachedMessagesPerChat?.firstOrNull()
                            ?: UserPreferencesRepository.DEFAULT_MAX_CACHED_MESSAGES_PER_CHAT
                        cacheMessages(chatId, changed, maxPerChat)
                        emit(null)
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.LIST, path)
            }
        }
        return getLocalMessages(chatId).combine(remote) { local, online ->
            if (online == null) local
            else (online + local.filterNot { it.isDelivered }).distinctBy { it.id }.sortedBy { it.timestamp }
        }.distinctUntilChanged().flowOn(Dispatchers.IO)
    }

    internal suspend fun cacheMessages(chatId: String, messages: List<Message>, maxPerChat: Int) {
        if (messages.isNotEmpty()) {
            messageDao.insertMessages(messages.map { it.encryptedForCache() })
            if (maxPerChat > 0) messageDao.trimChatMessageCache(chatId, maxPerChat)
        }
        userPreferencesRepository?.recordChatCacheSync(chatId)
    }

    override fun observeUserChatsRealtime(userId: String): Flow<List<Chat>> = channelFlow<List<Chat>> {
        if (userId.isBlank()) {
            send(emptyList())
            return@channelFlow
        }
        launch {
            getLocalChats().collect { chats ->
                send(chats.filter { !it.id.startsWith("direct_") || resolveOtherUserId(it.id, userId) != null })
            }
        }

        val db = getFirestore() ?: return@channelFlow
        try {
            // Room orders chats by lastMessageTimestamp. Ordering this query would
            // require a composite index and omit chats without a first message.
            var isInitialSnapshot = true
            db.collection(CHATS_COLLECTION)
                .whereArrayContains("participants", userId)
                .snapshots()
                .collect { snapshot ->
                    for (change in snapshot.documentChanges) {
                        if (change.type == DocumentChange.Type.REMOVED) continue
                        cacheChat(
                            chatId = change.document.id,
                            fields = change.document.data,
                            userId = userId,
                            notifyOnNewMessage = !isInitialSnapshot && !change.document.metadata.hasPendingWrites()
                        )
                    }
                    isInitialSnapshot = false
                }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, CHATS_COLLECTION)
        }
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    internal suspend fun cacheChat(
        chatId: String,
        fields: Map<String, Any>,
        userId: String,
        notifyOnNewMessage: Boolean = false
    ): Chat? {
        val existing = chatDao.getChatById(chatId)
        val chat = firestoreChat(chatId, fields, userId, existing) ?: return null
        if (chat != existing) chatDao.insertChat(chat)

        if (notifyOnNewMessage && !chat.isMuted) {
            val senderId = fields["lastSenderId"] as? String
            val previousTimestamp = existing?.lastMessageTimestamp ?: 0L
            val previousUnread = existing?.unreadCount ?: 0
            val isNewIncoming = !senderId.isNullOrBlank() &&
                senderId != userId &&
                chat.lastMessage.isNotBlank() &&
                chat.lastMessageTimestamp > previousTimestamp &&
                chat.unreadCount > previousUnread
            if (isNewIncoming) {
                val names = fields["participantNames"] as? Map<*, *>
                val senderName = (names?.get(senderId) as? String)?.takeIf { it.isNotBlank() }
                    ?: chat.lastMessageSenderName?.takeIf { it.isNotBlank() }
                    ?: chat.title
                com.example.notifications.InAppNotificationManager.notifyIncomingMessageIfEligible(
                    chatId = chatId,
                    senderId = senderId!!,
                    senderName = senderName,
                    text = chat.lastMessage,
                    timestamp = chat.lastMessageTimestamp,
                    chatTitle = chat.title,
                    senderAvatarUrl = null,
                    isGroup = chat.isGroup,
                    isChannel = chat.isChannel,
                    isBot = chat.isBot || senderId.startsWith("bot_", ignoreCase = true)
                )
            }
        }

        return chat
    }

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
            batch.update(chatRef, FieldPath.of("unreadCounts", currentUserId), 0)

            batch.commit().await()
            Log.d(TAG, "✅ Marked ${unreadDocs.size()} messages as read for chat $chatId")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A private read receipt must not prevent clearing our own unread counter.
            if (e is com.google.firebase.firestore.FirebaseFirestoreException &&
                e.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                try {
                    db.collection(CHATS_COLLECTION).document(chatId)
                        .update(FieldPath.of("unreadCounts", currentUserId), 0).await()
                    return@withContext Result.success(Unit)
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (counterError: Exception) { return@withContext Result.failure(counterError) }
            }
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
        val currentUser = safeCurrentFirebaseUser() ?: return@withContext Result.success(0)
        val pending = queuedMessageDao.getPendingQueueList()
        var syncedCount = 0
        for (queued in pending) {
            if (queued.senderId != currentUser.uid) continue
            val receiverId = resolveOtherUserId(queued.chatId, currentUser.uid) ?: continue
            val msgPath = "$CHATS_COLLECTION/${queued.chatId}/$MESSAGES_SUBCOLLECTION/${queued.id}"
            try {
                // An offline first message may precede creation of its chat on the server.
                getOrCreateDirectChat(
                    currentUser.uid, receiverId, currentUser.displayName.orEmpty(),
                    chatDao.getChatById(queued.chatId)?.title.orEmpty()
                )
                commitMessage(db, queued, receiverId, retry = true)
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

    private fun decryptMessage(msg: Message): Message {
        return msg.copy(
            text = CryptoManager.decrypt(msg.text),
            audioPath = msg.audioPath?.let { CryptoManager.decrypt(it) },
            mediaPath = msg.mediaPath?.let { CryptoManager.decrypt(it) },
            documentData = msg.documentData?.let { CryptoManager.decrypt(it) }
        )
    }
}

internal fun firestoreChat(
    chatId: String,
    fields: Map<String, Any>,
    userId: String,
    existing: Chat?
): Chat? {
    val participants = fields["participants"] as? List<*> ?: return null
    if (userId.isBlank() || userId !in participants) return null
    val peer = participants.filterIsInstance<String>().firstOrNull { it != userId }
    val names = fields["participantNames"] as? Map<*, *>
    val isChannel = fields["isChannel"] as? Boolean ?: existing?.isChannel ?: false
    val isGroup = fields["isGroup"] as? Boolean ?: existing?.isGroup ?: (participants.size > 2 && !isChannel)
    val title = (fields["title"] as? String)?.takeIf { it.isNotBlank() }
        ?: (fields["name"] as? String)?.takeIf { it.isNotBlank() }
    val peerName = (names?.get(peer) as? String)?.takeIf { it.isNotBlank() }
    val displayTitle = if (isGroup || isChannel) title else peerName ?: title
    val chat = existing ?: Chat(id = chatId, title = "", lastMessage = "")
    val timestamp = (fields["lastMessageTimestamp"] as? Number)?.toLong() ?: 0L
    val unreadCounts = fields["unreadCounts"] as? Map<*, *>
    val sender = fields["lastSenderId"] as? String
    val keepPreview = chat.lastMessage.isNotBlank() && chat.lastMessageTimestamp > timestamp
    return chat.copy(
        title = displayTitle ?: chat.title.ifBlank { if (isGroup || isChannel) chatId else peer ?: chatId },
        isGroup = isGroup,
        isChannel = isChannel,
        lastMessage = if (keepPreview) chat.lastMessage else fields["lastMessage"] as? String ?: chat.lastMessage,
        lastMessageTimestamp = if (keepPreview) chat.lastMessageTimestamp else timestamp,
        lastMessageSenderName = when {
            keepPreview -> chat.lastMessageSenderName
            sender == userId -> "Вы"
            else -> names?.get(sender) as? String
        },
        unreadCount = (unreadCounts?.get(userId) as? Number)?.toInt() ?: 0,
        pinnedMessageId = fields["pinnedMessageId"] as? String ?: chat.pinnedMessageId,
        linkedDiscussionGroupId = fields["linkedDiscussionGroupId"] as? String
            ?: fields["linked_discussion_group_id"] as? String ?: chat.linkedDiscussionGroupId,
        linkedChannelId = fields["linkedChannelId"] as? String ?: chat.linkedChannelId
    )
}

internal fun firestoreMessage(id: String, chatId: String, fields: Map<String, Any>): Message? {
    val senderId = fields["senderId"] as? String ?: return null
    val timestamp = (fields["timestamp"] as? Number)?.toLong() ?: return null
    val expiresAt = (fields["expiresAt"] as? Number)?.toLong()
    if (expiresAt != null && expiresAt <= System.currentTimeMillis()) return null
    return Message(
        id = id,
        chatId = chatId,
        senderId = senderId,
        text = fields["text"] as? String ?: "",
        audioPath = fields["audioPath"] as? String,
        mediaPath = fields["mediaPath"] as? String,
        mediaType = fields["mediaType"] as? String,
        documentData = fields["documentData"] as? String,
        locationData = fields["locationData"] as? String,
        replyToMessageId = fields["replyToMessageId"] as? String,
        replyToMessageText = fields["replyToMessageText"] as? String,
        replyAuthorName = fields["replyAuthorName"] as? String,
        replySourceChatId = fields["replySourceChatId"] as? String,
        replySourceChatTitle = fields["replySourceChatTitle"] as? String,
        replyIsFragmentQuote = fields["replyIsFragmentQuote"] as? Boolean ?: false,
        isForwarded = fields["isForwarded"] as? Boolean ?: false,
        forwardOriginalSenderId = fields["forwardOriginalSenderId"] as? String,
        forwardOriginalSenderName = fields["forwardOriginalSenderName"] as? String,
        senderIdentityId = fields["senderIdentityId"] as? String,
        senderIdentityType = fields["senderIdentityType"] as? String,
        senderDisplayName = fields["senderDisplayName"] as? String,
        senderAvatarUrl = fields["senderAvatarUrl"] as? String,
        senderCustomTag = fields["senderCustomTag"] as? String,
        senderEmojiStatus = fields["senderEmojiStatus"] as? String,
        timestamp = timestamp,
        reaction = fields["reaction"] as? String,
        expiresAt = expiresAt,
        isPinned = fields["isPinned"] as? Boolean ?: false,
        isDelivered = fields["isDelivered"] as? Boolean ?: true,
        isRead = fields["isRead"] as? Boolean ?: false
    )
}

private fun Message.encryptedForCache(): Message = copy(
    text = CryptoManager.encrypt(text),
    audioPath = audioPath?.let { CryptoManager.encrypt(it) },
    mediaPath = mediaPath?.let { CryptoManager.encrypt(it) },
    documentData = documentData?.let { CryptoManager.encrypt(it) }
)
