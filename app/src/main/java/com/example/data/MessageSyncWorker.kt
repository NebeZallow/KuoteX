package com.example.data

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.di.Injector
import kotlinx.coroutines.CancellationException

class MessageSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return try {
            val container = Injector.get()
            FirebaseMessageSyncManager.syncAllCachedMessages(
                repository = container.messengerRepository,
                firestoreChatRepository = container.firestoreChatRepository
            )
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("MessageSyncWorker", "Background sync failed", e)
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }
}
