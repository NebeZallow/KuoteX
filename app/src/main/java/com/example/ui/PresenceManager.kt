package com.example.ui

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.example.data.FirestoreClientProvider
import com.example.data.getFirebaseAuthOrNull
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.MetadataChanges
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/** Application visibility, not individual screens, owns the online lease. */
object PresenceManager : DefaultLifecycleObserver {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var foreground = false
    private var publisher: Job? = null
    @Volatile private var generation = 0L
    private class Session(val uid: String) {
        @Volatile var lastPublished = 0L
        @Volatile var pending = 0L
    }

    private var current: Session? = null
    private val listener = FirebaseAuth.AuthStateListener { reconcile() }

    fun install() {
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)
    }

    override fun onStart(owner: LifecycleOwner) {
        foreground = true
        getFirebaseAuthOrNull()?.addAuthStateListener(listener)
        reconcile()
    }

    override fun onStop(owner: LifecycleOwner) {
        foreground = false
        getFirebaseAuthOrNull()?.removeAuthStateListener(listener)
        stopPublishing()
    }

    internal fun reconcile() {
        val uid = getFirebaseAuthOrNull()?.currentUser?.takeUnless { it.isAnonymous }?.uid
        if (!foreground || uid == current?.uid) return
        stopPublishing()
        if (uid == null) return
        val owner = Session(uid)
        current = owner
        val session = ++generation
        publisher = scope.launch {
            while (isActive && generation == session) {
                val sent = publish(owner, session, true)
                delay(if (sent) HEARTBEAT_MS else 10_000L)
            }
        }
    }

    private fun stopPublishing(): Job? {
        val owner = current ?: return null
        current = null
        publisher?.cancel()
        publisher = null
        val session = ++generation
        return scope.launch { publish(owner, session, false) }
    }

    suspend fun beforeSignOut() = withContext(Dispatchers.Main.immediate) {
        val closing = stopPublishing()
        withTimeoutOrNull(1_500L) { closing?.join() }
        Unit
    }

    // Transactions do not queue old online events while disconnected. A new session
    // invalidates in-flight retries. Never clear another device's more recent lease.
    private suspend fun publish(owner: Session, session: Long, online: Boolean): Boolean {
        val uid = owner.uid
        val db = FirestoreClientProvider.getFirestoreOrNull() ?: return false
        val ref = db.document("users/$uid/presence/status")
        return try {
            db.runTransaction { tx ->
                val current = tx.get(ref)
                if (generation != session || getFirebaseAuthOrNull()?.currentUser?.uid != uid) {
                    return@runTransaction false
                }
                if (!online && !ownsPresence(current.getLong("lastActive"), owner.lastPublished, owner.pending)) {
                    return@runTransaction false
                }
                val now = System.currentTimeMillis()
                if (online) owner.pending = now
                tx.set(ref, mapOf(
                    "isOnline" to online,
                    "lastActive" to now,
                    "updatedAt" to FieldValue.serverTimestamp()
                ))
                true
            }.await().also { written ->
                if (written && online) owner.lastPublished = owner.pending
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    fun observePresence(userId: String): Flow<UserPresence?> = callbackFlow {
        val db = FirestoreClientProvider.getFirestoreOrNull()
        if (db == null || userId.isBlank() || '/' in userId) {
            trySend(null)
            close()
            return@callbackFlow
        }
        val registration = db.document("users/$userId/presence/status")
            .addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
                if (error != null) {
                    // A private status is indistinguishable from an unavailable one.
                    trySend(null)
                    close()
                } else if (snapshot == null || !snapshot.exists()) {
                    trySend(null)
                } else if (!snapshot.metadata.isFromCache && !snapshot.metadata.hasPendingWrites()) {
                    val timestamp = snapshot.getTimestamp("updatedAt")?.toDate()?.time
                        ?: snapshot.getLong("lastActive") ?: 0L
                    trySend(UserPresence(userId, snapshot.getBoolean("isOnline") == true, timestamp))
                }
            }
        awaitClose { registration.remove() }
    }
}

internal fun ownsPresence(stored: Long?, confirmed: Long, pending: Long): Boolean =
    stored != null && stored > 0 && (stored == confirmed || stored == pending)
