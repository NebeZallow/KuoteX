package com.example.data.secret

import android.content.Context
import com.example.data.FirestoreClientProvider
import com.example.data.FirestoreUserDirectory
import com.example.data.safeCurrentFirebaseUser
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

internal const val SECRET_PREFIX = "secret_"

internal data class SecretSession(
    val id: String,
    val owner: String,
    val initiator: String,
    val recipient: String,
    val initiatorKey: String,
    val recipientKey: String,
    val updated: Long,
    val incoming: Boolean,
    val peerName: String = ""
) {
    val pending get() = recipientKey.isEmpty()
    val peer get() = if (initiator == owner) recipient else initiator
    val canAccept get() = pending && owner == recipient
}

internal data class SecretInbox(
    val sessions: List<SecretSession> = emptyList(),
    val loading: Boolean = true,
    val failed: Boolean = false
)

internal data class SecretMessage(val id: String, val mine: Boolean, val text: String?, val time: Long)

private fun DocumentSnapshot.toSecretSession(owner: String): SecretSession? {
    val members = get("participants") as? List<*> ?: return null
    if (members.size != 2 || owner !in members || members[0] == members[1]) return null
    val key = getString("recipientKey") ?: return null
    if (getString("status") != (if (key.isEmpty()) "pending" else "active")) return null
    return SecretSession(
        id, owner, members[0] as? String ?: return null, members[1] as? String ?: return null,
        getString("initiatorKey") ?: return null, key, getTimestamp("updatedAt")?.toDate()?.time ?: return null,
        incoming = getString("lastSender") != owner
    )
}

// Keep these documents out of the normal chat repository, Room, drafts, search and push previews.
internal class SecretChatRepository(context: Context) {
    private val keys = SecretChatKeys(context)
    private val database get() = checkNotNull(FirestoreClientProvider.getFirestoreOrNull())
    private val sessions get() = database.collection("secret_chats")

    private fun checkOwner(owner: String) {
        val auth = safeCurrentFirebaseUser()
        check(auth != null && !auth.isAnonymous && auth.uid == owner)
    }

    private fun Query.snapshotsConfirmed(): Flow<QuerySnapshot> = callbackFlow {
        val registration = addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
            if (error != null) close(error)
            else if (snapshot != null && !snapshot.metadata.hasPendingWrites()) trySend(snapshot)
        }
        awaitClose { registration.remove() }
    }.conflate()

    fun inbox(owner: String): Flow<SecretInbox> {
        val labels = mutableMapOf<String, String>()
        return sessions.whereArrayContains("participants", owner).snapshotsConfirmed().map { snapshot ->
            val active = snapshot.documents.mapNotNull { it.toSecretSession(owner) }
            SecretInbox(active.map { session ->
                val name = labels[session.peer] ?: FirestoreUserDirectory.findByUid(session.peer)
                    ?.let { it.displayName.ifBlank { it.username } }?.also { labels[session.peer] = it }
                session.copy(peerName = name ?: "Пользователь KuoteX")
            }, loading = snapshot.metadata.isFromCache && active.isEmpty())
        }.catch { emit(SecretInbox(loading = false, failed = true)) }.flowOn(Dispatchers.IO)
    }

    suspend fun invite(owner: String, peer: String): String = withContext(Dispatchers.IO) {
        checkOwner(owner)
        require(owner != peer && peer.isNotBlank() && '/' !in peer)
        val doc = sessions.document()
        val key = keys.create(owner, doc.id)
        val fields = mapOf(
            "participants" to listOf(owner, peer), "initiatorKey" to key, "recipientKey" to "",
            "status" to "pending", "updatedAt" to FieldValue.serverTimestamp(), "lastSender" to owner
        )
        // Transactions fail offline. An old account must never queue a new invitation.
        database.runTransaction { transaction ->
            checkOwner(owner)
            transaction.set(doc, fields)
            doc.id
        }.await()
    }

    suspend fun accept(session: SecretSession) = withContext(Dispatchers.IO) {
        check(session.canAccept)
        checkOwner(session.owner)
        val key = keys.create(session.owner, session.id)
        // Validate and pin the initiator key before acknowledging the invitation.
        open(session.copy(recipientKey = key))
        changeStatus(session, mapOf("status" to "active", "recipientKey" to key))
    }

    suspend fun close(session: SecretSession) = changeStatus(session, mapOf("status" to "closed"))

    private suspend fun changeStatus(session: SecretSession, update: Map<String, String>) {
        val doc = sessions.document(session.id)
        database.runTransaction { tx ->
            checkOwner(session.owner)
            val current = checkNotNull(tx.get(doc).toSecretSession(session.owner))
            check(current.initiator == session.initiator && current.recipient == session.recipient &&
                current.initiatorKey == session.initiatorKey && current.recipientKey == session.recipientKey)
            tx.update(doc, update + mapOf("updatedAt" to FieldValue.serverTimestamp(), "lastSender" to session.owner))
            Unit
        }.await()
    }

    suspend fun open(session: SecretSession): SecretCipher = withContext(Dispatchers.IO) {
        checkOwner(session.owner)
        check(!session.pending)
        keys.open(session.owner, session.id, session.initiator, session.recipient,
            session.initiatorKey, session.recipientKey)
    }

    fun messages(session: SecretSession, cipher: SecretCipher, limit: Long): Flow<List<SecretMessage>> =
        sessions.document(session.id).collection("messages").orderBy("sentAt").limitToLast(limit)
            .snapshotsConfirmed().map { snapshot ->
                checkOwner(session.owner)
                snapshot.documents.asReversed().map { doc ->
                    val sender = doc.getString("senderId").orEmpty()
                    val body = try {
                        cipher.decrypt(doc.id, sender, doc.getString("ciphertext").orEmpty())
                    } catch (_: Exception) {
                        null // Never display raw data on an authentication failure.
                    }
                    SecretMessage(doc.id, sender == session.owner, body, doc.getTimestamp("sentAt")?.toDate()?.time ?: 0)
                }
            }.flowOn(Dispatchers.IO)

    suspend fun send(session: SecretSession, cipher: SecretCipher, text: String) = withContext(Dispatchers.IO) {
        require(text.isNotBlank() && text.length <= 4096 && !session.pending)
        checkOwner(session.owner)
        val chat = sessions.document(session.id)
        val message = chat.collection("messages").document()
        val ciphertext = cipher.encrypt(message.id, session.owner, text)
        database.runTransaction { tx ->
            checkOwner(session.owner)
            val current = checkNotNull(tx.get(chat).toSecretSession(session.owner))
            check(session.initiatorKey == current.initiatorKey && session.recipientKey == current.recipientKey)
            tx.set(message, mapOf("senderId" to session.owner, "ciphertext" to ciphertext,
                "sentAt" to FieldValue.serverTimestamp()))
            tx.update(chat, "updatedAt", FieldValue.serverTimestamp(), "lastSender", session.owner)
            Unit
        }.await()
    }
}
