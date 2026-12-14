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
import com.example.data.FirestoreClientProvider
import com.example.data.OperationType
import com.example.data.SecureDatabaseHelper
import com.example.data.UserPreferencesRepository
import com.example.data.dataStore
import com.example.data.handleFirestoreError
import com.example.data.repository.FirestoreChatRepositoryImpl
import com.example.data.repository.firestoreMessage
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

            val userPrefs = UserPreferencesRepository(applicationContext.dataStore)
            val cacheEnabled = runCatching { userPrefs.offlineMessageCacheEnabled.first() }.getOrDefault(true)
            val maxCachedPerChat = runCatching { userPrefs.maxCachedMessagesPerChat.first() }
                .getOrDefault(UserPreferencesRepository.DEFAULT_MAX_CACHED_MESSAGES_PER_CHAT)

            val firestoreChatRepo = FirestoreChatRepositoryImpl(
                chatDao = db.chatDao(),
                messageDao = db.messageDao(),
                queuedMessageDao = db.queuedMessageDao(),
                draftDao = db.draftDao(),
                firestoreProvider = { firestore },
                userPreferencesRepository = userPrefs
            )
            try {
                val syncResult = firestoreChatRepo.syncPendingMessages()
                if (syncResult.isSuccess) {
                    totalSyncedMessages += syncResult.getOrDefault(0)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.WRITE, "chats")
            }

            try {
                // Keep the membership query identical to the active listener. Apply
                // the background history budget to the most recent chats locally.
                val chats = firestore.collection("chats")
                    .whereArrayContains("participants", currentUserId)
                    .get()
                    .await()
                    .documents
                    .sortedByDescending { (it.get("lastMessageTimestamp") as? Number)?.toLong() ?: 0L }

                for ((index, chatDoc) in chats.withIndex()) {
                    if (FirebaseAuth.getInstance().currentUser?.uid != currentUserId) {
                        return@withContext Result.success()
                    }
                    val chatId = chatDoc.id
                    firestoreChatRepo.cacheChat(chatId, chatDoc.data.orEmpty(), currentUserId) ?: continue
                    totalSyncedChats++
                    if (!cacheEnabled || index >= 50) continue

                    try {
                        val messages = chatDoc.reference.collection("messages")
                            .orderBy("timestamp", Query.Direction.DESCENDING)
                            .limit(30)
                            .get()
                            .await()
                            .documents.mapNotNull { doc ->
                                firestoreMessage(doc.id, chatId, doc.data.orEmpty())
                            }
                        firestoreChatRepo.cacheMessages(chatId, messages, maxCachedPerChat)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        handleFirestoreError(e, OperationType.LIST, "chats/$chatId/messages")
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
        } catch (e: CancellationException) {
            throw e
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
