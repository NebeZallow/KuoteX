package com.example.notifications

import android.content.Context
import android.util.Log
import com.example.data.FirestoreClientProvider
import com.example.data.OperationType
import com.example.data.SecureDatabaseHelper
import com.example.data.UserPreferencesRepository
import com.example.data.dataStore
import com.example.data.handleFirestoreError
import com.example.data.safeCurrentFirebaseUser
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.SetOptions
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.security.MessageDigest

/**
 * Manages Firebase Cloud Messaging (FCM) auto-init, registration token lifecycle,
 * and per-user device token & muted-chat synchronization with Firestore.
 */
object FcmTokenManager {
    private const val TAG = "FcmTokenManager"
    private const val USERS_COLLECTION = "users"
    private const val FCM_TOKENS_SUBCOLLECTION = "fcm_tokens"
    private const val MAX_MUTED_CHAT_IDS = 200

    fun tokenDocId(token: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(token.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(64)
    }

    suspend fun setNotificationsEnabled(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext
        val prefs = UserPreferencesRepository(appContext.dataStore)
        prefs.saveNotificationsEnabled(enabled)
        syncAutoInit(appContext, enabled)
        if (!enabled) {
            NotificationHelper.cancelAllMessageNotifications(appContext)
            InAppNotificationManager.dismissBubble()
        }
        val savedToken = prefs.fcmRegistrationToken.first()
        if (!savedToken.isNullOrBlank()) {
            syncTokenToFirestore(appContext, savedToken, enabledOverride = enabled)
        } else if (enabled) {
            fetchAndSyncToken(appContext)
        }
    }

    suspend fun syncAutoInit(context: Context, enabledOverride: Boolean? = null) {
        val appContext = context.applicationContext
        val enabled = enabledOverride ?: runCatching {
            UserPreferencesRepository(appContext.dataStore).notificationsEnabled.first()
        }.getOrDefault(true)
        runCatching {
            if (FirebaseApp.getApps(appContext).isNotEmpty()) {
                FirebaseMessaging.getInstance().isAutoInitEnabled = enabled
            }
        }.onFailure { err ->
            Log.w(TAG, "FCM auto-init configuration notice: ${err.message}")
        }
    }

    suspend fun fetchAndSyncToken(context: Context) = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val prefs = UserPreferencesRepository(appContext.dataStore)
        val enabled = runCatching { prefs.notificationsEnabled.first() }.getOrDefault(true)
        syncAutoInit(appContext, enabled)
        if (!enabled) return@withContext
        if (runCatching { FirebaseApp.getApps(appContext).isEmpty() }.getOrDefault(true)) {
            return@withContext
        }
        try {
            val token = FirebaseMessaging.getInstance().token.await()
            if (token.isNotBlank()) {
                saveAndSyncToken(appContext, token)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            val msg = e.message ?: "Unknown error"
            when {
                msg.contains("TOO_MANY_REGISTRATIONS", ignoreCase = true) ->
                    Log.w(TAG, "FCM: Too many app registrations on device/emulator: $msg")
                msg.contains("SERVICE_NOT_AVAILABLE", ignoreCase = true) ->
                    Log.w(TAG, "FCM: Google Play Services unavailable for push tokens: $msg")
                else ->
                    Log.w(TAG, "FCM token retrieval notice: $msg")
            }
        }
    }

    suspend fun saveAndSyncToken(context: Context, token: String) = withContext(Dispatchers.IO) {
        val trimmed = token.trim()
        if (trimmed.isBlank()) return@withContext
        val appContext = context.applicationContext
        val prefs = UserPreferencesRepository(appContext.dataStore)
        runCatching { prefs.saveFcmRegistrationToken(trimmed) }
        syncTokenToFirestore(appContext, trimmed)
    }

    suspend fun syncMutedChatsToFirestore(context: Context) = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val prefs = UserPreferencesRepository(appContext.dataStore)
        val token = runCatching { prefs.fcmRegistrationToken.first() }.getOrNull()
        if (token.isNullOrBlank()) {
            fetchAndSyncToken(appContext)
            return@withContext
        }
        syncTokenToFirestore(appContext, token)
    }

    suspend fun syncTokenToFirestore(
        context: Context,
        token: String,
        enabledOverride: Boolean? = null
    ) = withContext(Dispatchers.IO) {
        val trimmedToken = token.trim()
        if (trimmedToken.isBlank() || trimmedToken.length > 1024) return@withContext
        val appContext = context.applicationContext
        val user = safeCurrentFirebaseUser() ?: return@withContext
        if (user.isAnonymous || user.uid.isBlank()) return@withContext
        val firestore = FirestoreClientProvider.getFirestoreOrNull(appContext) ?: return@withContext

        val prefs = UserPreferencesRepository(appContext.dataStore)
        val enabled = enabledOverride ?: runCatching { prefs.notificationsEnabled.first() }.getOrDefault(true)
        val mutedIds = runCatching {
            SecureDatabaseHelper.getInstance(appContext).database.chatDao()
                .getAllChats()
                .first()
                .filter { it.isMuted }
                .map { it.id }
                .filter { it.isNotBlank() && it.length <= 128 }
                .distinct()
                .take(MAX_MUTED_CHAT_IDS)
        }.getOrDefault(emptyList())

        val docId = tokenDocId(trimmedToken)
        val path = "$USERS_COLLECTION/${user.uid}/$FCM_TOKENS_SUBCOLLECTION/$docId"
        val payload = hashMapOf<String, Any>(
            "userId" to user.uid,
            "token" to trimmedToken,
            "platform" to "android",
            "enabled" to enabled,
            "mutedChatIds" to mutedIds,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        try {
            firestore.collection(USERS_COLLECTION)
                .document(user.uid)
                .collection(FCM_TOKENS_SUBCOLLECTION)
                .document(docId)
                .set(payload, SetOptions.merge())
                .await()
            Log.d(TAG, "FCM token synced for user ${user.uid}")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
        }
    }
}
