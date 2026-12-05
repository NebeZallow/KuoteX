package com.example.webrtc

import android.util.Log
import com.example.data.FirestoreClientProvider
import com.example.data.OperationType
import com.example.data.handleFirestoreError
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Firestore-backed signaling repository for peer-to-peer WebRTC calls.
 * Mirrors /calls/{callId} and /calls/{callId}/(callerCandidates|calleeCandidates) in firestore.rules.
 */
class FirebaseCallSignalingRepository(
    private val firestoreProvider: () -> FirebaseFirestore? = { FirestoreClientProvider.getFirestoreOrNull() }
) {
    companion object {
        private const val TAG = "CallSignalingRepo"
        private const val CALLS_COLLECTION = "calls"
        private const val CALLER_CANDIDATES = "callerCandidates"
        private const val CALLEE_CANDIDATES = "calleeCandidates"
        private val VALID_ID_REGEX = Regex("^[a-zA-Z0-9_\\-]{1,128}$")

        fun sanitizeId(raw: String): String {
            val cleaned = raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
            return cleaned.take(128).ifBlank { "id_${System.currentTimeMillis()}" }
        }
    }

    private fun requireUid(): String {
        return com.example.data.safeCurrentFirebaseUser()?.uid
            ?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Authenticated user required for WebRTC call signaling")
    }

    private fun getDb(): FirebaseFirestore {
        return firestoreProvider()
            ?: throw IllegalStateException("Firestore database is unavailable")
    }

    suspend fun createCallOffer(
        callId: String,
        chatId: String,
        callerId: String,
        callerName: String,
        calleeId: String,
        calleeName: String,
        callerAvatarUrl: String,
        isVideo: Boolean,
        offerSdp: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val safeCallId = sanitizeId(callId)
        val path = "$CALLS_COLLECTION/$safeCallId"
        try {
            val uid = requireUid()
            require(uid == callerId) { "callerId must match authenticated user UID" }
            require(VALID_ID_REGEX.matches(safeCallId)) { "Invalid callId" }
            val safeChatId = chatId.take(128).ifBlank { safeCallId }
            val safeCalleeId = calleeId.take(128).ifBlank { safeChatId }

            val payload = linkedMapOf<String, Any>(
                "callerId" to uid,
                "calleeId" to safeCalleeId,
                "chatId" to safeChatId,
                "participantIds" to listOf(uid, safeCalleeId),
                "callerName" to callerName.take(100),
                "calleeName" to calleeName.take(100),
                "callerAvatarUrl" to callerAvatarUrl.take(500),
                "isVideo" to isVideo,
                "status" to CallSignalStatus.RINGING.wireValue,
                "offer" to mapOf(
                    "type" to "offer",
                    "sdp" to offerSdp.take(65536)
                ),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            getDb().collection(CALLS_COLLECTION)
                .document(safeCallId)
                .set(payload)
                .await()

            Log.d(TAG, "Created WebRTC call offer doc at $path")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun publishAnswer(callId: String, answerSdp: String): Result<Unit> = withContext(Dispatchers.IO) {
        val safeCallId = sanitizeId(callId)
        val path = "$CALLS_COLLECTION/$safeCallId"
        try {
            requireUid()
            val updateMap = mapOf(
                "answer" to mapOf(
                    "type" to "answer",
                    "sdp" to answerSdp.take(65536)
                ),
                "status" to CallSignalStatus.ACTIVE.wireValue,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            getDb().collection(CALLS_COLLECTION)
                .document(safeCallId)
                .update(updateMap)
                .await()

            Log.d(TAG, "Published SDP answer at $path")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun addIceCandidate(
        callId: String,
        isCaller: Boolean,
        candidate: IceCandidatePayload
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val safeCallId = sanitizeId(callId)
        val subcollection = if (isCaller) CALLER_CANDIDATES else CALLEE_CANDIDATES
        val candId = sanitizeId("cand_${System.nanoTime()}")
        val path = "$CALLS_COLLECTION/$safeCallId/$subcollection/$candId"
        try {
            val uid = requireUid()
            val payload = mapOf(
                "senderId" to uid,
                "sdpMid" to candidate.sdpMid.take(128),
                "sdpMLineIndex" to candidate.sdpMLineIndex.coerceIn(0, 32),
                "candidate" to candidate.candidate.take(4096),
                "createdAt" to FieldValue.serverTimestamp()
            )
            getDb().collection(CALLS_COLLECTION)
                .document(safeCallId)
                .collection(subcollection)
                .document(candId)
                .set(payload)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateCallStatus(callId: String, status: CallSignalStatus): Result<Unit> = withContext(Dispatchers.IO) {
        val safeCallId = sanitizeId(callId)
        val path = "$CALLS_COLLECTION/$safeCallId"
        try {
            requireUid()
            val updateMap = hashMapOf<String, Any>(
                "status" to status.wireValue,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (status == CallSignalStatus.ENDED ||
                status == CallSignalStatus.DECLINED ||
                status == CallSignalStatus.MISSED
            ) {
                updateMap["endedAt"] = FieldValue.serverTimestamp()
            }
            getDb().collection(CALLS_COLLECTION)
                .document(safeCallId)
                .update(updateMap)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateVideoState(callId: String, isVideo: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        val safeCallId = sanitizeId(callId)
        val path = "$CALLS_COLLECTION/$safeCallId"
        try {
            requireUid()
            getDb().collection(CALLS_COLLECTION)
                .document(safeCallId)
                .update(
                    mapOf(
                        "isVideo" to isVideo,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observeCall(callId: String): Flow<FirestoreCallDoc?> = callbackFlow {
        val safeCallId = sanitizeId(callId)
        val path = "$CALLS_COLLECTION/$safeCallId"
        val db = try {
            getDb()
        } catch (e: Exception) {
            close(e)
            return@callbackFlow
        }

        val registration = db.collection(CALLS_COLLECTION)
            .document(safeCallId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    handleFirestoreError(error, OperationType.GET, path)
                    if (error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                        trySend(null)
                    }
                    return@addSnapshotListener
                }
                if (snapshot != null && snapshot.exists()) {
                    trySend(parseCallDoc(snapshot))
                } else {
                    trySend(null)
                }
            }

        awaitClose { registration.remove() }
    }.flowOn(Dispatchers.IO)

    fun observeIceCandidates(
        callId: String,
        listenForCallerCandidates: Boolean
    ): Flow<IceCandidatePayload> = callbackFlow {
        val safeCallId = sanitizeId(callId)
        val subcollection = if (listenForCallerCandidates) CALLER_CANDIDATES else CALLEE_CANDIDATES
        val path = "$CALLS_COLLECTION/$safeCallId/$subcollection"
        val db = try {
            getDb()
        } catch (e: Exception) {
            close(e)
            return@callbackFlow
        }

        val seenCandidateKeys = HashSet<String>()
        val registration = db.collection(CALLS_COLLECTION)
            .document(safeCallId)
            .collection(subcollection)
            .addSnapshotListener { snapshots, error ->
                if (error != null) {
                    handleFirestoreError(error, OperationType.LIST, path)
                    return@addSnapshotListener
                }
                snapshots?.documentChanges?.forEach { change ->
                    if (change.type == DocumentChange.Type.ADDED) {
                        val doc = change.document
                        val candidateStr = doc.getString("candidate").orEmpty()
                        if (candidateStr.isNotBlank() && seenCandidateKeys.add(doc.id)) {
                            val payload = IceCandidatePayload(
                                senderId = doc.getString("senderId").orEmpty(),
                                sdpMid = doc.getString("sdpMid").orEmpty(),
                                sdpMLineIndex = (doc.get("sdpMLineIndex") as? Number)?.toInt() ?: 0,
                                candidate = candidateStr
                            )
                            trySend(payload)
                        }
                    }
                }
            }

        awaitClose { registration.remove() }
    }.flowOn(Dispatchers.IO)

    fun observeIncomingCalls(currentUserId: String): Flow<List<FirestoreCallDoc>> = callbackFlow {
        if (currentUserId.isBlank()) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val db = try {
            getDb()
        } catch (e: Exception) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }

        val registration = db.collection(CALLS_COLLECTION)
            .whereArrayContains("participantIds", currentUserId)
            .whereEqualTo("status", CallSignalStatus.RINGING.wireValue)
            .addSnapshotListener { snapshots, error ->
                if (error != null) {
                    handleFirestoreError(error, OperationType.LIST, CALLS_COLLECTION)
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                val incoming = snapshots?.documents
                    ?.mapNotNull { parseCallDoc(it) }
                    ?.filter { it.calleeId == currentUserId && it.callerId != currentUserId }
                    ?.sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                    .orEmpty()
                trySend(incoming)
            }

        awaitClose { registration.remove() }
    }.flowOn(Dispatchers.IO)

    fun observeCallHistory(currentUserId: String): Flow<List<FirestoreCallDoc>> = callbackFlow {
        if (currentUserId.isBlank()) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val db = try {
            getDb()
        } catch (e: Exception) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }

        val registration = db.collection(CALLS_COLLECTION)
            .whereArrayContains("participantIds", currentUserId)
            .addSnapshotListener { snapshots, error ->
                if (error != null) {
                    handleFirestoreError(error, OperationType.LIST, CALLS_COLLECTION)
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                val history = snapshots?.documents
                    ?.mapNotNull { parseCallDoc(it) }
                    ?.sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                    .orEmpty()
                trySend(history)
            }

        awaitClose { registration.remove() }
    }.flowOn(Dispatchers.IO)

    @Suppress("UNCHECKED_CAST")
    private fun parseCallDoc(snapshot: DocumentSnapshot): FirestoreCallDoc? {
        if (!snapshot.exists()) return null
        val offerMap = snapshot.get("offer") as? Map<*, *>
        val answerMap = snapshot.get("answer") as? Map<*, *>
        val offer = offerMap?.let {
            val sdp = it["sdp"] as? String ?: ""
            val type = it["type"] as? String ?: "offer"
            if (sdp.isNotBlank()) SdpPayload(type = type, sdp = sdp) else null
        }
        val answer = answerMap?.let {
            val sdp = it["sdp"] as? String ?: ""
            val type = it["type"] as? String ?: "answer"
            if (sdp.isNotBlank()) SdpPayload(type = type, sdp = sdp) else null
        }
        val participants = (snapshot.get("participantIds") as? List<*>)
            ?.mapNotNull { it as? String }
            .orEmpty()

        return FirestoreCallDoc(
            id = snapshot.id,
            callerId = snapshot.getString("callerId").orEmpty(),
            calleeId = snapshot.getString("calleeId").orEmpty(),
            chatId = snapshot.getString("chatId").orEmpty(),
            participantIds = participants,
            callerName = snapshot.getString("callerName").orEmpty(),
            calleeName = snapshot.getString("calleeName").orEmpty(),
            callerAvatarUrl = snapshot.getString("callerAvatarUrl").orEmpty(),
            isVideo = snapshot.getBoolean("isVideo") ?: true,
            status = snapshot.getString("status") ?: CallSignalStatus.ENDED.wireValue,
            offer = offer,
            answer = answer,
            createdAt = snapshot.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: Timestamp.now(),
            updatedAt = snapshot.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
            endedAt = snapshot.getTimestamp("endedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        )
    }
}
