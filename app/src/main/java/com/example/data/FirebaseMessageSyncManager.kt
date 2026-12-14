package com.example.data

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.analytics.AnalyticsTracker
import com.example.data.repository.FirestoreChatRepository
import com.example.data.repository.FirestoreChatRepositoryImpl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * FirebaseMessageSyncManager orchestrates persistent local storage caching using Room
 * and automatic synchronization to Firebase when network connectivity is restored.
 */
object FirebaseMessageSyncManager {

    private const val TAG = "FirebaseSyncManager"

    sealed class SyncState {
        object Idle : SyncState()
        data class Syncing(val current: Int, val total: Int) : SyncState()
        data class Success(val syncedCount: Int) : SyncState()
        data class Error(val message: String, val pendingCount: Int) : SyncState()
    }

    private val _syncState = MutableStateFlow<SyncState>(SyncState.Idle)
    val syncState: StateFlow<SyncState> = _syncState.asStateFlow()

    /**
     * Cache an outgoing message into Room persistent storage queue when network is unavailable.
     */
    suspend fun cacheOutgoingMessage(
        repository: MessengerRepository,
        message: QueuedMessage,
        context: Context? = null
    ) = withContext(Dispatchers.IO) {
        try {
            repository.insertQueuedMessage(message)
            Log.d(TAG, "📦 [Room Cache] Outgoing message ${message.id} cached in Room (Chat: ${message.chatId})")

            // Log event in Firebase Analytics
            AnalyticsTracker.logChatAction(
                action = "cache_offline_message",
                chatId = message.chatId,
                metadata = mapOf(
                    "message_id" to message.id,
                    "length" to message.text.length,
                    "has_media" to (message.mediaPath != null || message.audioPath != null),
                    "created_at" to message.createdAt
                )
            )

            // Enqueue WorkManager sync task with Network Constraint to auto-push when restored
            context?.let { ctx ->
                scheduleNetworkRestorationSync(ctx)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to cache outgoing message in Room", e)
        }
    }

    /**
     * Schedule a WorkManager job that waits for internet connection and automatically pushes
     * cached messages from Room to Firebase.
     */
    fun scheduleNetworkRestorationSync(context: Context) {
        try {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val syncRequest = OneTimeWorkRequestBuilder<MessageSyncWorker>()
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                "FirebaseRestorationSync",
                ExistingWorkPolicy.REPLACE,
                syncRequest
            )
            Log.d(TAG, "⏰ WorkManager scheduled for automatic Firebase sync upon network restoration")
        } catch (e: Exception) {
            Log.w(TAG, "Could not enqueue WorkManager restoration sync: ${e.message}")
        }
    }

    /**
     * The Firestore repository owns delivery acknowledgements and queue deletion.
     * Only wait for this account's direct messages present when the sync began.
     */
    suspend fun syncAllCachedMessages(
        repository: MessengerRepository,
        firestoreChatRepository: FirestoreChatRepository,
        userId: String? = safeCurrentFirebaseUser()?.uid
    ): Int = withContext(Dispatchers.IO) {
        if (userId.isNullOrBlank()) {
            _syncState.value = SyncState.Idle
            return@withContext 0
        }

        val pendingIds = repository.getPendingQueueList()
            .filter { message ->
                message.senderId == userId &&
                    FirestoreChatRepositoryImpl.resolveOtherUserId(message.chatId, userId) != null
            }
            .mapTo(mutableSetOf()) { it.id }
        if (pendingIds.isEmpty()) {
            _syncState.value = SyncState.Idle
            return@withContext 0
        }

        _syncState.value = SyncState.Syncing(0, pendingIds.size)
        var remaining = pendingIds.size
        try {
            val synced = firestoreChatRepository.syncPendingMessages().getOrThrow()
            remaining = repository.getPendingQueueList().count { it.id in pendingIds }
            check(remaining == 0) { "Firestore has not confirmed all pending direct messages" }
            _syncState.value = SyncState.Success(synced)
            synced
        } catch (e: CancellationException) {
            _syncState.value = SyncState.Idle
            throw e
        } catch (e: Exception) {
            _syncState.value = SyncState.Error("Не удалось отправить сообщения", remaining)
            throw e
        }
    }
}
