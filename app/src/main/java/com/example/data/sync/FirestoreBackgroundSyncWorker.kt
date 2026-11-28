package com.example.data.sync

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.analytics.AnalyticsTracker
import com.example.crypto.E2EKeyExchangeRepository
import com.example.crypto.GroupSessionManager
import com.example.crypto.SignalProtocolManager
import com.example.data.AppDatabase
import com.example.data.CryptoManager
import com.example.data.FirebaseMessageSyncManager
import com.example.data.FirestoreClientProvider
import com.example.data.OperationType
import com.example.data.SecureDatabaseHelper
import com.example.data.UserPreferencesRepository
import com.example.data.dataStore
import com.example.data.handleFirestoreError
import com.example.data.repository.FirestoreChatRepositoryImpl
import com.example.ui.Chat
import com.example.ui.Message
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Background WorkManager Worker that periodically synchronizes local Room database
 * caches with the Firebase / Firestore backend silently without user notifications.
 *
 * Responsibilities:
 * 1. Synchronize outgoing offline queued messages to Firestore.
 * 2. Fetch remote incoming messages and conversation metadata into local Room cache.
 * 3. Update user profiles, roles, and contacts from Firestore into Room.
 * 4. Clean up expired disappearing messages silently.
 */
class FirestoreBackgroundSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    companion object {
        const val WORK_NAME_PERIODIC = "firestore_periodic_cache_sync"
        const val WORK_NAME_EXPEDIENT = "firestore_immediate_cache_sync"
        private const val TAG = "FirestoreSyncWorker"
        private const val DEFAULT_SYNC_INTERVAL_MINUTES = 15L
        private const val DEFAULT_FLEX_INTERVAL_MINUTES = 5L

        /**
         * Schedules periodic background sync using Android WorkManager.
         * Runs quietly every [intervalMinutes] when network connectivity is available.
         */
        fun schedulePeriodicSync(
            context: Context,
            intervalMinutes: Long = DEFAULT_SYNC_INTERVAL_MINUTES,
            flexIntervalMinutes: Long = DEFAULT_FLEX_INTERVAL_MINUTES
        ) {
            try {
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()

                val periodicWorkRequest = PeriodicWorkRequestBuilder<FirestoreBackgroundSyncWorker>(
                    intervalMinutes, TimeUnit.MINUTES,
                    flexIntervalMinutes, TimeUnit.MINUTES
                )
                    .setConstraints(constraints)
                    .setBackoffCriteria(
                        BackoffPolicy.EXPONENTIAL,
                        30,
                        TimeUnit.SECONDS
                    )
                    .addTag("firestore_sync")
                    .build()

                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    WORK_NAME_PERIODIC,
                    ExistingPeriodicWorkPolicy.KEEP,
                    periodicWorkRequest
                )

                Log.d(TAG, "Scheduled periodic background cache sync (every $intervalMinutes min)")
            } catch (e: Exception) {
                Log.w(TAG, "Failed to schedule periodic sync: ${e.message}")
            }
        }

        /**
         * Triggers an immediate one-time background sync pass (e.g. on network reconnection).
         */
        fun syncImmediately(context: Context) {
            try {
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()

                val oneTimeWork = OneTimeWorkRequestBuilder<FirestoreBackgroundSyncWorker>()
                    .setConstraints(constraints)
                    .addTag("firestore_sync_immediate")
                    .build()

                WorkManager.getInstance(context).enqueueUniqueWork(
                    WORK_NAME_EXPEDIENT,
                    ExistingWorkPolicy.REPLACE,
                    oneTimeWork
                )

                Log.d(TAG, "Triggered immediate background cache sync")
            } catch (e: Exception) {
                Log.w(TAG, "Failed to trigger immediate sync: ${e.message}")
            }
        }

        /**
         * Cancels all scheduled background sync tasks.
         */
        fun cancelSync(context: Context) {
            try {
                WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME_PERIODIC)
                WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME_EXPEDIENT)
                Log.d(TAG, "Cancelled background cache sync tasks")
            } catch (e: Exception) {
                Log.w(TAG, "Failed to cancel sync tasks: ${e.message}")
            }
        }
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        Log.d(TAG, "Starting silent background Firestore cache sync...")

        val db = try {
            SecureDatabaseHelper.getInstance(applicationContext).database
        } catch (e: Exception) {
            Log.e(TAG, "Failed to access local Room DB", e)
            return@withContext if (runAttemptCount < 3) Result.retry() else Result.failure()
        }

        val currentUserId = runCatching { FirebaseAuth.getInstance().currentUser?.uid }.getOrNull()
        if (currentUserId.isNullOrBlank()) {
            Log.d(TAG, "Skipping background Firestore sync: user not signed in yet.")
            return@withContext Result.success()
        }

        val firestore = try {
            FirestoreClientProvider.getFirestore(applicationContext)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "chats")
            return@withContext if (runAttemptCount < 3) Result.retry() else Result.failure()
        }

        try {
            var totalSyncedMessages = 0
            var totalSyncedChats = 0

            val signalManager = SignalProtocolManager(applicationContext)
            val keyExchangeRepo = E2EKeyExchangeRepository(signalManager) { firestore }
            // Shared Signal store singleton so the group Sender Keys state matches the app process
            val groupSessionManager = GroupSessionManager(
                store = SignalProtocolManager.resolveStore(applicationContext),
                context = applicationContext,
                firestoreProvider = { firestore }
            )

            val userPrefs = UserPreferencesRepository(applicationContext.dataStore)
            val cacheEnabled = runCatching { userPrefs.offlineMessageCacheEnabled.first() }.getOrDefault(true)
            val maxCachedPerChat = runCatching { userPrefs.maxCachedMessagesPerChat.first() }
                .getOrDefault(UserPreferencesRepository.DEFAULT_MAX_CACHED_MESSAGES_PER_CHAT)

            // 1. Sync pending offline queued messages to Firestore & Firebase
            try {
                val queuedDao = db.queuedMessageDao()
                val messageDao = db.messageDao()
                val firestoreChatRepo = FirestoreChatRepositoryImpl(
                    chatDao = db.chatDao(),
                    messageDao = messageDao,
                    queuedMessageDao = queuedDao,
                    draftDao = db.draftDao(),
                    firestoreProvider = { firestore },
                    signalProtocolManager = signalManager,
                    e2eKeyExchangeRepository = keyExchangeRepo,
                    groupSessionManager = groupSessionManager,
                    userPreferencesRepository = userPrefs
                )
                val syncResult = firestoreChatRepo.syncPendingMessages()
                if (syncResult.isSuccess) {
                    totalSyncedMessages += syncResult.getOrDefault(0)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.WRITE, "chats")
            }

            // 2. Fetch updated Firestore remote chats and messages into Room cache
            try {
                // Query all direct/group chats where current user is a participant
                val chatsSnapshot = firestore.collection("chats")
                    .whereArrayContains("participants", currentUserId)
                    .orderBy("lastMessageTimestamp", Query.Direction.DESCENDING)
                    .limit(50)
                    .get()
                    .await()

                val chatDao = db.chatDao()
                val messageDao = db.messageDao()

                for (chatDoc in chatsSnapshot.documents) {
                    val chatId = chatDoc.getString("id") ?: chatDoc.id
                    val participants = (chatDoc.get("participants") as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
                    val otherUserId = participants.firstOrNull { it != currentUserId } ?: ""
                    val participantNames = chatDoc.get("participantNames") as? Map<*, *>
                    val title = (participantNames?.get(otherUserId) as? String)?.ifBlank { null }
                        ?: chatDoc.getString("title")
                        ?: "Chat with $otherUserId"
                    val lastMessage = chatDoc.getString("lastMessage") ?: ""
                    val lastTimestamp = chatDoc.getLong("lastMessageTimestamp") ?: System.currentTimeMillis()
                    val unreadMap = chatDoc.get("unreadCounts") as? Map<*, *>
                    val unread = (unreadMap?.get(currentUserId) as? Long)?.toInt() ?: 0

                    val existingChat = chatDao.getChatById(chatId)
                    if (existingChat != null) {
                        chatDao.insertChat(
                            existingChat.copy(
                                lastMessage = lastMessage,
                                lastMessageTimestamp = lastTimestamp,
                                unreadCount = unread
                            )
                        )
                    } else {
                        chatDao.insertChat(
                            Chat(
                                id = chatId,
                                title = title,
                                lastMessage = lastMessage,
                                lastMessageTimestamp = lastTimestamp,
                                unreadCount = unread
                            )
                        )
                    }
                    totalSyncedChats++

                    // Pull latest messages for this chat and update Room cache
                    if (cacheEnabled) {
                        try {
                            val messagesSnapshot = chatDoc.reference.collection("messages")
                                .orderBy("timestamp", Query.Direction.DESCENDING)
                                .limit(30)
                                .get()
                                .await()

                            val batchToCache = mutableListOf<Message>()
                            for (msgDoc in messagesSnapshot.documents) {
                                val msgId = msgDoc.getString("id") ?: msgDoc.id
                                val senderId = msgDoc.getString("senderId") ?: continue
                                val rawText = msgDoc.getString("text") ?: ""
                                if (rawText.startsWith("e2e:signal:3:") && senderId != currentUserId) {
                                    runCatching { keyExchangeRepo.replenishOneTimePreKeysIfNeeded(currentUserId) }
                                }
                                val peerId = if (senderId == currentUserId) {
                                    FirestoreChatRepositoryImpl.resolveOtherUserId(chatId, currentUserId) ?: chatId
                                } else {
                                    senderId
                                }
                                // --- E2E text resolution (group Sender Keys vs pairwise Signal) ---
                                val resolvedText: String
                                var keepOptimisticRoomCopy = false
                                when {
                                    rawText.startsWith(GroupSessionManager.WIRE_PREFIX) -> {
                                        val plain = groupSessionManager.decryptGroupMessage(chatId, senderId, rawText)
                                        if (plain == SignalProtocolManager.DECRYPTION_FAILED) {
                                            resolvedText = rawText
                                            // Keep the optimistic plaintext copy already stored by the sender flow
                                            keepOptimisticRoomCopy = senderId == currentUserId
                                        } else {
                                            resolvedText = plain
                                        }
                                    }
                                    rawText.startsWith("e2e:") || (chatId.startsWith("direct_") && rawText.isNotBlank()) -> {
                                        resolvedText = signalManager.decryptFromPeer(peerId, rawText)
                                    }
                                    else -> {
                                        resolvedText = rawText
                                    }
                                }
                                if (keepOptimisticRoomCopy) continue

                                // Attachment reference fields (storage URLs, document/location payloads)
                                suspend fun resolveAttachmentField(fieldValue: String?): String? {
                                    val raw = fieldValue ?: return null
                                    return when {
                                        raw.startsWith(GroupSessionManager.WIRE_PREFIX) ->
                                            groupSessionManager.decryptGroupMessage(chatId, senderId, raw)
                                                .takeUnless { it == SignalProtocolManager.DECRYPTION_FAILED } ?: raw
                                        raw.startsWith("e2e:") ->
                                            signalManager.tryDecryptFromPeer(peerId, raw) ?: raw
                                        else -> raw
                                    }
                                }

                                val audioPath = resolveAttachmentField(msgDoc.getString("audioPath"))
                                val mediaPath = resolveAttachmentField(msgDoc.getString("mediaPath"))
                                val mediaType = msgDoc.getString("mediaType")
                                val documentData = resolveAttachmentField(msgDoc.getString("documentData"))
                                val locationData = resolveAttachmentField(msgDoc.getString("locationData"))
                                val timestamp = msgDoc.getLong("timestamp") ?: System.currentTimeMillis()
                                val isDelivered = msgDoc.getBoolean("isDelivered") ?: true
                                val isRead = msgDoc.getBoolean("isRead") ?: false
                                val replyToMessageId = msgDoc.getString("replyToMessageId")
                                val replyToMessageText = msgDoc.getString("replyToMessageText")
                                val replyAuthorName = msgDoc.getString("replyAuthorName")
                                val replySourceChatId = msgDoc.getString("replySourceChatId")
                                val replySourceChatTitle = msgDoc.getString("replySourceChatTitle")
                                val replyIsFragmentQuote = msgDoc.getBoolean("replyIsFragmentQuote") ?: false
                                val reaction = msgDoc.getString("reaction")
                                val expiresAt = msgDoc.getLong("expiresAt")

                                val encryptedMsg = Message(
                                    id = msgId,
                                    chatId = chatId,
                                    senderId = senderId,
                                    text = CryptoManager.encrypt(resolvedText),
                                    audioPath = audioPath?.let { CryptoManager.encrypt(it) },
                                    mediaPath = mediaPath?.let { CryptoManager.encrypt(it) },
                                    mediaType = mediaType,
                                    documentData = documentData?.let { CryptoManager.encrypt(it) },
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
                                batchToCache.add(encryptedMsg)
                            }
                            if (batchToCache.isNotEmpty()) {
                                messageDao.insertMessages(batchToCache)
                                if (maxCachedPerChat > 0) {
                                    messageDao.trimChatMessageCache(chatId, maxCachedPerChat)
                                }
                            }
                            userPrefs.recordChatCacheSync(chatId)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            handleFirestoreError(e, OperationType.LIST, "chats/$chatId/messages")
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.LIST, "chats")
            }

            // 3. Purge expired disappearing messages silently
            try {
                db.messageDao().deleteExpiredMessages(System.currentTimeMillis())
            } catch (e: Exception) {
                Log.d(TAG, "Expired messages purge: ${e.message}")
            }

            Log.d(TAG, "✅ Silent background Firestore cache sync complete: $totalSyncedMessages messages pushed, $totalSyncedChats chats refreshed.")
            
            AnalyticsTracker.logEvent(
                "firestore_cache_synced",
                mapOf(
                    "messages_pushed" to totalSyncedMessages,
                    "chats_refreshed" to totalSyncedChats
                )
            )

            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Firestore background sync encountered error", e)
            if (runAttemptCount < 3) {
                Result.retry()
            } else {
                Result.failure()
            }
        }
    }
}
