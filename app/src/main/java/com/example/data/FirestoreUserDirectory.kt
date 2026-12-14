package com.example.data

import android.util.Log
import com.example.data.ecosystem.KuoteXUserDoc
import com.example.data.ecosystem.toFirestoreMap
import com.example.ui.UserAccount
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.tasks.await

internal object FirestoreUserDirectory {
    private const val COLLECTION = "user_directory"
    private const val TAG = "UserDirectory"
    private const val MAX_RESULTS = 50L

    private data class Owner(val uid: String, val fallback: String)
    private data class LocalProfile(val owner: Owner, val username: String, val name: String)

    private fun owners() = safeAuthStateFlow().map { user ->
        user?.takeUnless { it.isAnonymous }?.let { Owner(it.uid, defaultDirectoryHandle(it.uid, it.email)) }
    }.distinctUntilChanged()

    // All profile editors write to Room. Only publish the active Firebase owner's two fields.
    suspend fun syncActiveProfile(repository: MessengerRepository) {
        owners().collectLatest { owner ->
            if (owner == null) return@collectLatest
            repository.activeAccountFlow.map { account ->
                account?.takeIf { it.id == owner.uid }?.let { LocalProfile(owner, it.username, it.displayName) }
            }.distinctUntilChanged().collectLatest { local ->
                if (local != null) {
                    flow { emit(sync(repository, local)) }.retryWhen { cause, attempt ->
                        val code = (cause as? FirebaseFirestoreException)?.code
                        if (code != FirebaseFirestoreException.Code.UNAVAILABLE &&
                            code != FirebaseFirestoreException.Code.ABORTED &&
                            code != FirebaseFirestoreException.Code.DEADLINE_EXCEEDED
                        ) return@retryWhen false
                        delay(1_000L shl attempt.coerceAtMost(6).toInt())
                        true
                    }.catch { logFailure("Profile sync", it) }.collect {}
                }
            }
        }
    }

    private suspend fun sync(repository: MessengerRepository, local: LocalProfile) {
        val db = FirestoreClientProvider.getFirestoreOrNull() ?: return
        val uid = local.owner.uid
        val fallback = local.owner.fallback
        val profile = DirectoryProfile.from(local.username, local.name, fallback)
        val lastSynced = repository.lastDirectorySync(uid)
        val privateRef = db.collection("users").document(uid)
        val publicRef = db.collection(COLLECTION).document(uid)
        val published = db.runTransaction { tx ->
            val privateDoc = tx.get(privateRef)
            val publicDoc = tx.get(publicRef)
            val server = if (privateDoc.exists()) DirectoryProfile.from(
                privateDoc.getString("username").orEmpty(),
                privateDoc.getString("display_name").orEmpty(),
                fallback
            ) else null
            val selected = resolveDirectoryProfile(profile, server, fallback, lastSynced, publicDoc.exists())
            if (!privateDoc.exists()) {
                tx.set(privateRef, KuoteXUserDoc(
                    userId = uid, username = selected.username, displayName = selected.displayName
                ).toFirestoreMap())
            } else if (privateDoc.getString("username") != selected.username ||
                privateDoc.getString("display_name") != selected.displayName
            ) {
                tx.update(privateRef, mapOf(
                    "username" to selected.username, "display_name" to selected.displayName,
                    "updated_at" to System.currentTimeMillis()
                ))
            }
            val fields = selected.fields()
            if (publicDoc.data != fields) tx.set(publicRef, fields)
            selected
        }.await()
        if (safeCurrentFirebaseUser()?.uid == uid) {
            repository.finishDirectorySync(uid, local.username, local.name, published)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun findByUid(uid: String): UserAccount? {
        if (uid.isBlank() || '/' in uid) return null
        val db = FirestoreClientProvider.getFirestoreOrNull() ?: return null
        return try {
            val profile = db.collection(COLLECTION).document(uid).get().await()
            UserAccount(
                id = uid,
                username = profile.getString("username") ?: return null,
                displayName = profile.getString("display_name") ?: return null,
                profilePicUrl = ""
            )
        } catch (e: FirebaseFirestoreException) {
            logFailure("lookup", e)
            null
        }
    }

    fun search(raw: String): Flow<DirectoryPage> {
        val query = raw.trim().removePrefix("@").trim().lowercase()
        if (query.isBlank()) return flowOf(DirectoryPage())
        return owners().flatMapLatest { owner ->
            val db = FirestoreClientProvider.getFirestoreOrNull()
            if (owner == null || db == null) return@flatMapLatest flowOf(DirectoryPage(status = DirectoryStatus.UNAVAILABLE))
            flow {
                emit(DirectoryPage(status = DirectoryStatus.LOADING))
                delay(250)
                val handles = listen(db, "username", "@$query", owner.uid)
                if (raw.trimStart().startsWith("@")) {
                    emitAll(handles)
                } else {
                    emitAll(combine(handles, listen(db, "display_name_lower", query, owner.uid)) { a, b ->
                        DirectoryPage(a.users + b.users, maxOf(a.status, b.status))
                    })
                }
            }
        }
    }

    private fun listen(db: FirebaseFirestore, field: String, prefix: String, uid: String): Flow<DirectoryPage> =
        callbackFlow {
            val registration = db.collection(COLLECTION)
                .orderBy(field).startAt(prefix).endAt(prefix + "\uf8ff").limit(MAX_RESULTS)
                .addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
                    if (error != null || snapshot == null) {
                        close(error ?: IllegalStateException("Missing directory snapshot"))
                        return@addSnapshotListener
                    }
                    val users = snapshot.documents.mapNotNull { doc ->
                        if (doc.id == uid) return@mapNotNull null
                        val handle = doc.getString("username") ?: return@mapNotNull null
                        val name = doc.getString("display_name") ?: return@mapNotNull null
                        UserAccount(id = doc.id, username = handle, displayName = name, profilePicUrl = "")
                    }
                    val status = if (snapshot.metadata.isFromCache) DirectoryStatus.CACHED else DirectoryStatus.READY
                    trySend(DirectoryPage(users, status))
                }
            awaitClose { registration.remove() }
        }.conflate().onStart { emit(DirectoryPage(status = DirectoryStatus.LOADING)) }
            .catch { error ->
                logFailure("Search", error)
                emit(DirectoryPage(status = DirectoryStatus.UNAVAILABLE))
            }

    private fun logFailure(operation: String, error: Throwable) {
        if (error is CancellationException) throw error
        val reason = (error as? FirebaseFirestoreException)?.code?.name ?: error.javaClass.simpleName
        Log.w(TAG, "$operation failed ($reason)")
    }
}
