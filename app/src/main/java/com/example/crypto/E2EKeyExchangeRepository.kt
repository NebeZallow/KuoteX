package com.example.crypto

import android.util.Base64
import android.util.Log
import com.example.data.FirestoreClientProvider
import com.example.data.OperationType
import com.example.data.handleFirestoreError
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.signal.libsignal.protocol.IdentityKey
import org.signal.libsignal.protocol.ecc.ECPublicKey
import org.signal.libsignal.protocol.kem.KEMPublicKey
import org.signal.libsignal.protocol.state.PreKeyBundle
import java.security.GeneralSecurityException

enum class E2ESessionState {
    ESTABLISHED,
    IDENTITY_KEY_CHANGED,
    BUNDLE_UNAVAILABLE
}

/**
 * Coordinates Signal Protocol X3DH / PQXDH public PreKeyBundle publication and peer session
 * establishment via Firebase Firestore (`/e2e_key_bundles/{userId}`).
 */
class E2EKeyExchangeRepository(
    private val signalProtocolManager: SignalProtocolManager,
    private val firestoreProvider: () -> FirebaseFirestore? = { FirestoreClientProvider.getFirestoreOrNull() }
) {

    companion object {
        private const val TAG = "E2EKeyExchangeRepo"
        private const val BUNDLES_COLLECTION = "e2e_key_bundles"
        private const val ONE_TIME_PREKEYS_SUBCOLLECTION = "one_time_prekeys"
        private const val TARGET_REMOTE_OTP_POOL = 20
        private const val MIN_REMOTE_OTP_THRESHOLD = 5
    }

    private fun getFirestore(): FirebaseFirestore? = try {
        firestoreProvider()
    } catch (e: Exception) {
        Log.w(TAG, "Firestore unavailable for E2E key exchange: ${e.message}")
        null
    }

    suspend fun publishLocalKeyBundle(userId: String): Result<Unit> = withContext(Dispatchers.IO) {
        val normalizedUid = userId.trim()
        if (normalizedUid.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("User ID is blank"))
        }
        val db = getFirestore() ?: return@withContext Result.failure(IllegalStateException("Firestore unavailable"))
        val bundlePath = "$BUNDLES_COLLECTION/$normalizedUid"

        try {
            val publicBundle = signalProtocolManager.generateOrLoadPublicPreKeyBundle(TARGET_REMOTE_OTP_POOL)
            val bundleDoc = hashMapOf<String, Any>(
                "userId" to normalizedUid,
                "registrationId" to publicBundle.registrationId,
                "deviceId" to publicBundle.deviceId,
                "identityKey" to publicBundle.identityKeyBase64,
                "signedPreKeyId" to publicBundle.signedPreKeyId,
                "signedPreKeyPublic" to publicBundle.signedPreKeyPublicBase64,
                "signedPreKeySignature" to publicBundle.signedPreKeySignatureBase64,
                "kyberPreKeyId" to publicBundle.kyberPreKeyId,
                "kyberPreKeyPublic" to publicBundle.kyberPreKeyPublicBase64,
                "kyberPreKeySignature" to publicBundle.kyberPreKeySignatureBase64,
                "updatedAt" to FieldValue.serverTimestamp()
            )

            val docRef = db.collection(BUNDLES_COLLECTION).document(normalizedUid)
            docRef.set(bundleDoc).await()

            var preKeysToUpload = publicBundle.oneTimePreKeys
            if (preKeysToUpload.isEmpty()) {
                val existingRemoteCount = docRef.collection(ONE_TIME_PREKEYS_SUBCOLLECTION)
                    .limit(TARGET_REMOTE_OTP_POOL.toLong())
                    .get()
                    .await()
                    .size()
                if (existingRemoteCount < MIN_REMOTE_OTP_THRESHOLD) {
                    val needed = (TARGET_REMOTE_OTP_POOL - existingRemoteCount).coerceAtLeast(1)
                    preKeysToUpload = signalProtocolManager.generatePreKeys(needed)
                }
            }

            if (preKeysToUpload.isNotEmpty()) {
                val batch = db.batch()
                for (otp in preKeysToUpload) {
                    val otpRef = docRef.collection(ONE_TIME_PREKEYS_SUBCOLLECTION).document(otp.keyId.toString())
                    batch.set(
                        otpRef,
                        mapOf(
                            "keyId" to otp.keyId,
                            "publicKey" to otp.publicKeyBase64,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                batch.commit().await()
            }

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, bundlePath)
            Result.failure(e)
        }
    }

    suspend fun replenishOneTimePreKeysIfNeeded(userId: String): Result<Int> = withContext(Dispatchers.IO) {
        val normalizedUid = userId.trim()
        if (normalizedUid.isEmpty()) return@withContext Result.success(0)
        val db = getFirestore() ?: return@withContext Result.success(0)
        val subPath = "$BUNDLES_COLLECTION/$normalizedUid/$ONE_TIME_PREKEYS_SUBCOLLECTION"

        try {
            val subCol = db.collection(BUNDLES_COLLECTION)
                .document(normalizedUid)
                .collection(ONE_TIME_PREKEYS_SUBCOLLECTION)
            val currentCount = subCol.limit(TARGET_REMOTE_OTP_POOL.toLong()).get().await().size()
            if (currentCount >= MIN_REMOTE_OTP_THRESHOLD) {
                return@withContext Result.success(0)
            }

            val needed = (TARGET_REMOTE_OTP_POOL - currentCount).coerceIn(1, 50)
            val freshKeys = signalProtocolManager.generatePreKeys(needed)
            val batch = db.batch()
            for (otp in freshKeys) {
                batch.set(
                    subCol.document(otp.keyId.toString()),
                    mapOf(
                        "keyId" to otp.keyId,
                        "publicKey" to otp.publicKeyBase64,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(freshKeys.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, subPath)
            Result.failure(e)
        }
    }

    suspend fun ensureSessionWithPeer(remoteUserId: String): Result<E2ESessionState> = withContext(Dispatchers.IO) {
        val normalizedPeer = remoteUserId.trim()
        if (normalizedPeer.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Peer user ID cannot be empty"))
        }

        if (signalProtocolManager.hasIdentityChanged(normalizedPeer)) {
            return@withContext Result.success(E2ESessionState.IDENTITY_KEY_CHANGED)
        }
        if (signalProtocolManager.hasSession(normalizedPeer)) {
            return@withContext Result.success(E2ESessionState.ESTABLISHED)
        }

        val db = getFirestore() ?: return@withContext Result.success(E2ESessionState.BUNDLE_UNAVAILABLE)
        val bundlePath = "$BUNDLES_COLLECTION/$normalizedPeer"

        try {
            val remoteBundle = fetchAndClaimPeerPreKeyBundle(db, normalizedPeer)
                ?: return@withContext Result.success(E2ESessionState.BUNDLE_UNAVAILABLE)

            return@withContext try {
                signalProtocolManager.establishX3DHSession(normalizedPeer, remoteBundle)
                Result.success(E2ESessionState.ESTABLISHED)
            } catch (sec: GeneralSecurityException) {
                if (signalProtocolManager.hasIdentityChanged(normalizedPeer)) {
                    Result.success(E2ESessionState.IDENTITY_KEY_CHANGED)
                } else {
                    Result.failure(sec)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, bundlePath)
            Result.failure(e)
        }
    }

    suspend fun retrustPeerIdentity(remoteUserId: String): Result<Unit> = withContext(Dispatchers.IO) {
        val normalizedPeer = remoteUserId.trim()
        if (normalizedPeer.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Peer user ID cannot be empty"))
        }
        val db = getFirestore() ?: return@withContext Result.failure(IllegalStateException("Firestore unavailable"))
        val bundlePath = "$BUNDLES_COLLECTION/$normalizedPeer"

        try {
            val remoteBundle = fetchAndClaimPeerPreKeyBundle(db, normalizedPeer)
                ?: return@withContext Result.failure(IllegalStateException("Remote PreKeyBundle unavailable"))
            signalProtocolManager.trustUpdatedIdentity(normalizedPeer, remoteBundle)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, bundlePath)
            Result.failure(e)
        }
    }

    fun getSafetyNumber(localUserId: String, remoteUserId: String): String? =
        signalProtocolManager.getSafetyNumber(localUserId, remoteUserId)

    fun hasSession(remoteUserId: String): Boolean =
        signalProtocolManager.hasSession(remoteUserId)

    fun hasIdentityChanged(remoteUserId: String): Boolean =
        signalProtocolManager.hasIdentityChanged(remoteUserId)

    private suspend fun fetchAndClaimPeerPreKeyBundle(
        db: FirebaseFirestore,
        remoteUserId: String
    ): PreKeyBundle? {
        val bundleRef = db.collection(BUNDLES_COLLECTION).document(remoteUserId)
        val candidateOtpRefs = try {
            bundleRef.collection(ONE_TIME_PREKEYS_SUBCOLLECTION)
                .limit(5)
                .get()
                .await()
                .documents
                .map { it.reference }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "OTP PreKey candidate query skipped (${e.javaClass.simpleName}), using Signed+Kyber PreKey")
            emptyList()
        }

        return db.runTransaction { transaction ->
            val bundleSnap = transaction.get(bundleRef)
            if (!bundleSnap.exists()) return@runTransaction null

            val registrationId = (bundleSnap.getLong("registrationId") ?: return@runTransaction null).toInt()
            val deviceId = (bundleSnap.getLong("deviceId") ?: SignalProtocolManager.DEFAULT_DEVICE_ID.toLong()).toInt()
            val identityKeyB64 = bundleSnap.getString("identityKey") ?: return@runTransaction null
            val signedPreKeyId = (bundleSnap.getLong("signedPreKeyId") ?: return@runTransaction null).toInt()
            val signedPreKeyB64 = bundleSnap.getString("signedPreKeyPublic") ?: return@runTransaction null
            val signedPreKeySigB64 = bundleSnap.getString("signedPreKeySignature") ?: return@runTransaction null
            val kyberPreKeyId = (bundleSnap.getLong("kyberPreKeyId") ?: return@runTransaction null).toInt()
            val kyberPreKeyB64 = bundleSnap.getString("kyberPreKeyPublic") ?: return@runTransaction null
            val kyberPreKeySigB64 = bundleSnap.getString("kyberPreKeySignature") ?: return@runTransaction null

            var otpId = PreKeyBundle.NULL_PRE_KEY_ID
            var otpPublicKey: ECPublicKey? = null
            for (otpRef in candidateOtpRefs) {
                val otpSnap = transaction.get(otpRef)
                if (!otpSnap.exists()) continue
                val parsedId = otpSnap.getLong("keyId")?.toInt()
                val parsedB64 = otpSnap.getString("publicKey")
                if (parsedId != null && !parsedB64.isNullOrBlank()) {
                    otpPublicKey = ECPublicKey(Base64.decode(parsedB64, Base64.NO_WRAP))
                    otpId = parsedId
                    transaction.delete(otpRef)
                    break
                }
            }

            val identityKey = IdentityKey(Base64.decode(identityKeyB64, Base64.NO_WRAP))
            val signedPreKey = ECPublicKey(Base64.decode(signedPreKeyB64, Base64.NO_WRAP))
            val signedSignature = Base64.decode(signedPreKeySigB64, Base64.NO_WRAP)
            val kyberPreKey = KEMPublicKey(Base64.decode(kyberPreKeyB64, Base64.NO_WRAP))
            val kyberSignature = Base64.decode(kyberPreKeySigB64, Base64.NO_WRAP)

            PreKeyBundle(
                registrationId,
                deviceId,
                otpId,
                otpPublicKey,
                signedPreKeyId,
                signedPreKey,
                signedSignature,
                identityKey,
                kyberPreKeyId,
                kyberPreKey,
                kyberSignature
            )
        }.await()
    }
}
