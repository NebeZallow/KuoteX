package com.example.crypto

import android.content.Context
import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import org.signal.libsignal.protocol.DuplicateMessageException
import org.signal.libsignal.protocol.IdentityKey
import org.signal.libsignal.protocol.InvalidKeyException
import org.signal.libsignal.protocol.InvalidMessageException
import org.signal.libsignal.protocol.NoSessionException
import org.signal.libsignal.protocol.SessionBuilder
import org.signal.libsignal.protocol.SessionCipher
import org.signal.libsignal.protocol.SignalProtocolAddress
import org.signal.libsignal.protocol.UntrustedIdentityException
import org.signal.libsignal.protocol.ecc.ECKeyPair
import org.signal.libsignal.protocol.fingerprint.NumericFingerprintGenerator
import org.signal.libsignal.protocol.kem.KEMKeyPair
import org.signal.libsignal.protocol.kem.KEMKeyType
import org.signal.libsignal.protocol.message.CiphertextMessage
import org.signal.libsignal.protocol.message.PreKeySignalMessage
import org.signal.libsignal.protocol.message.SignalMessage
import org.signal.libsignal.protocol.state.KyberPreKeyRecord
import org.signal.libsignal.protocol.state.PreKeyBundle
import org.signal.libsignal.protocol.state.PreKeyRecord
import org.signal.libsignal.protocol.state.SignedPreKeyRecord
import java.security.GeneralSecurityException

/**
 * Public PreKeyBundle fields safe for publishing to the key distribution server (Firestore).
 * Contains ZERO private keys. Includes PQXDH Kyber-1024 public prekey + signature.
 */
data class LocalPublicPreKeyBundle(
    val registrationId: Int,
    val deviceId: Int,
    val identityKeyBase64: String,
    val signedPreKeyId: Int,
    val signedPreKeyPublicBase64: String,
    val signedPreKeySignatureBase64: String,
    val kyberPreKeyId: Int,
    val kyberPreKeyPublicBase64: String,
    val kyberPreKeySignatureBase64: String,
    val oneTimePreKeys: List<PublicOneTimePreKey>
)

data class PublicOneTimePreKey(
    val keyId: Int,
    val publicKeyBase64: String
)

/**
 * Real End-to-End Encryption manager powered by `org.signal:libsignal-android`
 * (X3DH + PQXDH Kyber-1024 key agreement + Double Ratchet forward secrecy).
 */
class SignalProtocolManager(
    context: Context? = null,
    private val store: PersistentSignalProtocolStore = resolveStore(context),
    private val strictDowngradeProtection: Boolean = BuildConfig.E2E_STRICT_MODE,
    private val preKeyRotationIntervalMs: Long = DEFAULT_PREKEY_ROTATION_INTERVAL_MS,
    private val preKeyRetentionWindowMs: Long = DEFAULT_PREKEY_RETENTION_WINDOW_MS,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {

    fun generateIdentityKeyPair() {
        store.identityKeyPair
        store.localRegistrationId
    }

    @Synchronized
    fun generateOrLoadPublicPreKeyBundle(targetOneTimeCount: Int = DEFAULT_ONE_TIME_PREKEY_COUNT): LocalPublicPreKeyBundle {
        val identityPair = store.identityKeyPair
        val registrationId = store.localRegistrationId
        val now = clock()

        var signedId = store.getActiveSignedPreKeyId()
        val existingSigned = if (signedId > 0 && store.containsSignedPreKey(signedId)) {
            runCatching { store.loadSignedPreKey(signedId) }.getOrNull()
        } else {
            null
        }
        val signedRecord = if (existingSigned != null && (now - existingSigned.timestamp) < preKeyRotationIntervalMs) {
            existingSigned
        } else {
            val nextSignedId = (maxOf(signedId, existingSigned?.id ?: 0) + 1).coerceAtLeast(1)
            val ecPair = ECKeyPair.generate()
            val signature = identityPair.privateKey.calculateSignature(ecPair.publicKey.serialize())
            val generated = SignedPreKeyRecord(nextSignedId, now, ecPair, signature)
            store.storeSignedPreKey(nextSignedId, generated)
            store.setActiveSignedPreKeyId(nextSignedId)
            signedId = nextSignedId
            generated
        }
        pruneExpiredSignedPreKeys(activeSignedId = signedRecord.id, now = now)

        var kyberId = store.getActiveKyberPreKeyId()
        val existingKyber = if (kyberId > 0 && store.containsKyberPreKey(kyberId)) {
            runCatching { store.loadKyberPreKey(kyberId) }.getOrNull()
        } else {
            null
        }
        val kyberRecord = if (existingKyber != null && (now - existingKyber.timestamp) < preKeyRotationIntervalMs) {
            existingKyber
        } else {
            val nextKyberId = (maxOf(kyberId, existingKyber?.id ?: 0) + 1).coerceAtLeast(1)
            val kemPair = KEMKeyPair.generate(KEMKeyType.KYBER_1024)
            val signature = identityPair.privateKey.calculateSignature(kemPair.publicKey.serialize())
            val generated = KyberPreKeyRecord(nextKyberId, now, kemPair, signature)
            store.storeKyberPreKey(nextKyberId, generated)
            store.setActiveKyberPreKeyId(nextKyberId)
            kyberId = nextKyberId
            generated
        }
        pruneExpiredKyberPreKeys(activeKyberId = kyberRecord.id, now = now)

        val currentPreKeys = mutableListOf<PublicOneTimePreKey>()
        val existingCount = store.countStoredPreKeys()
        val missingCount = (targetOneTimeCount - existingCount).coerceAtLeast(0)
        if (missingCount > 0) {
            repeat(missingCount) {
                val id = store.allocateNextPreKeyId()
                val keyPair = ECKeyPair.generate()
                val record = PreKeyRecord(id, keyPair)
                store.storePreKey(id, record)
                currentPreKeys.add(
                    PublicOneTimePreKey(
                        keyId = id,
                        publicKeyBase64 = Base64.encodeToString(record.keyPair.publicKey.serialize(), Base64.NO_WRAP)
                    )
                )
            }
        }

        return LocalPublicPreKeyBundle(
            registrationId = registrationId,
            deviceId = DEFAULT_DEVICE_ID,
            identityKeyBase64 = Base64.encodeToString(identityPair.publicKey.serialize(), Base64.NO_WRAP),
            signedPreKeyId = signedRecord.id,
            signedPreKeyPublicBase64 = Base64.encodeToString(signedRecord.keyPair.publicKey.serialize(), Base64.NO_WRAP),
            signedPreKeySignatureBase64 = Base64.encodeToString(signedRecord.signature, Base64.NO_WRAP),
            kyberPreKeyId = kyberRecord.id,
            kyberPreKeyPublicBase64 = Base64.encodeToString(kyberRecord.keyPair.publicKey.serialize(), Base64.NO_WRAP),
            kyberPreKeySignatureBase64 = Base64.encodeToString(kyberRecord.signature, Base64.NO_WRAP),
            oneTimePreKeys = currentPreKeys
        )
    }

    @Synchronized
    fun generatePreKeys(count: Int = DEFAULT_ONE_TIME_PREKEY_COUNT): List<PublicOneTimePreKey> {
        val result = mutableListOf<PublicOneTimePreKey>()
        repeat(count.coerceIn(1, 50)) {
            val id = store.allocateNextPreKeyId()
            val record = PreKeyRecord(id, ECKeyPair.generate())
            store.storePreKey(id, record)
            result.add(
                PublicOneTimePreKey(
                    keyId = id,
                    publicKeyBase64 = Base64.encodeToString(record.keyPair.publicKey.serialize(), Base64.NO_WRAP)
                )
            )
        }
        return result
    }

    @Synchronized
    @Throws(GeneralSecurityException::class)
    fun establishX3DHSession(
        remoteUserId: String,
        remoteBundle: PreKeyBundle,
        deviceId: Int = DEFAULT_DEVICE_ID
    ) {
        val normalized = remoteUserId.trim()
        if (normalized.isEmpty()) {
            throw GeneralSecurityException("Remote user ID cannot be empty for X3DH")
        }
        val address = SignalProtocolAddress(normalized, deviceId)
        try {
            SessionBuilder(store, address).process(remoteBundle)
        } catch (e: InvalidKeyException) {
            throw GeneralSecurityException("Invalid remote PreKeyBundle signature or key", e)
        } catch (e: UntrustedIdentityException) {
            throw GeneralSecurityException("Remote identity key changed and requires verification", e)
        } catch (e: Exception) {
            throw GeneralSecurityException("Failed to establish X3DH session", e)
        }
    }

    fun hasSession(remoteUserId: String, deviceId: Int = DEFAULT_DEVICE_ID): Boolean {
        val normalized = remoteUserId.trim()
        if (normalized.isEmpty()) return false
        return store.containsSession(SignalProtocolAddress(normalized, deviceId))
    }

    fun hasIdentityChanged(remoteUserId: String, deviceId: Int = DEFAULT_DEVICE_ID): Boolean {
        val normalized = remoteUserId.trim()
        if (normalized.isEmpty()) return false
        return store.hasIdentityChanged(SignalProtocolAddress(normalized, deviceId))
    }

    @Synchronized
    fun trustUpdatedIdentity(remoteUserId: String, remoteBundle: PreKeyBundle, deviceId: Int = DEFAULT_DEVICE_ID) {
        val normalized = remoteUserId.trim()
        if (normalized.isEmpty()) return
        val address = SignalProtocolAddress(normalized, deviceId)
        store.trustUpdatedIdentity(address, remoteBundle.identityKey)
        store.deleteAllSessions(normalized)
        store.bumpCacheEpoch(normalized)
        SessionBuilder(store, address).process(remoteBundle)
    }

    fun getSafetyNumber(
        localUserId: String,
        remoteUserId: String,
        deviceId: Int = DEFAULT_DEVICE_ID
    ): String? {
        val remoteIdentity: IdentityKey = store.getIdentity(SignalProtocolAddress(remoteUserId.trim(), deviceId))
            ?: return null
        return try {
            val fingerprint = NumericFingerprintGenerator(5200).createFor(
                2,
                localUserId.toByteArray(Charsets.UTF_8),
                store.identityKeyPair.publicKey,
                remoteUserId.trim().toByteArray(Charsets.UTF_8),
                remoteIdentity
            )
            fingerprint.displayableFingerprint.displayText
        } catch (e: Exception) {
            Log.w(TAG, "Safety number generation failed (${e.javaClass.simpleName})")
            null
        }
    }

    @Synchronized
    @Throws(GeneralSecurityException::class)
    fun encryptForPeer(
        remoteUserId: String,
        messageText: String,
        deviceId: Int = DEFAULT_DEVICE_ID
    ): String {
        val normalized = remoteUserId.trim()
        if (normalized.isEmpty()) {
            throw GeneralSecurityException("Remote user ID cannot be empty")
        }
        val address = SignalProtocolAddress(normalized, deviceId)
        if (!store.containsSession(address)) {
            throw GeneralSecurityException("No established Signal X3DH session for peer")
        }
        return try {
            val cipher = SessionCipher(store, address)
            val encrypted: CiphertextMessage = cipher.encrypt(messageText.toByteArray(Charsets.UTF_8))
            val envelope = formatEnvelope(
                type = encrypted.type,
                senderId = null,
                sessionTag = null,
                payload = encrypted.serialize()
            )
            store.cacheDecryptedPlaintext(envelope, messageText, normalized)
            envelope
        } catch (e: UntrustedIdentityException) {
            throw GeneralSecurityException("Untrusted remote identity key", e)
        } catch (e: Exception) {
            Log.e(TAG, "Signal peer encryption failed (${e.javaClass.simpleName})")
            throw GeneralSecurityException("Signal peer encryption failed", e)
        }
    }

    @Synchronized
    fun decryptFromPeer(
        remoteUserId: String,
        wireEnvelope: String,
        deviceId: Int = DEFAULT_DEVICE_ID
    ): String {
        if (!wireEnvelope.startsWith(LEGACY_V1_PREFIX)) {
            return if (strictDowngradeProtection) {
                Log.w(TAG, "Rejected unencrypted wire payload in strict E2E mode")
                DOWNGRADE_REJECTED
            } else {
                wireEnvelope
            }
        }

        val parsed = parseSignalEnvelope(wireEnvelope) ?: return DECRYPTION_FAILED
        val effectivePeer = remoteUserId.trim().ifBlank { parsed.sessionTag?.let { decodeTag(it) } ?: return DECRYPTION_FAILED }
        store.getCachedPlaintext(wireEnvelope, effectivePeer)?.let { return it }
        val address = SignalProtocolAddress(effectivePeer, deviceId)

        return try {
            val cipher = SessionCipher(store, address)
            val plaintextBytes = when (parsed.messageType) {
                CiphertextMessage.PREKEY_TYPE -> cipher.decrypt(PreKeySignalMessage(parsed.payload))
                CiphertextMessage.WHISPER_TYPE -> cipher.decrypt(SignalMessage(parsed.payload))
                else -> throw InvalidMessageException("Unsupported Signal ciphertext type: ${parsed.messageType}")
            }
            val plaintext = String(plaintextBytes, Charsets.UTF_8)
            store.cacheDecryptedPlaintext(wireEnvelope, plaintext, effectivePeer)
            plaintext
        } catch (e: DuplicateMessageException) {
            Log.w(TAG, "Duplicate Signal message already consumed (${e.javaClass.simpleName})")
            store.getCachedPlaintext(wireEnvelope, effectivePeer) ?: DECRYPTION_FAILED
        } catch (e: UntrustedIdentityException) {
            Log.w(TAG, "Untrusted remote identity on decrypt (${e.javaClass.simpleName})")
            DECRYPTION_FAILED
        } catch (e: NoSessionException) {
            Log.w(TAG, "No Signal session on decrypt (${e.javaClass.simpleName})")
            DECRYPTION_FAILED
        } catch (e: InvalidMessageException) {
            Log.w(TAG, "Invalid Signal ciphertext (${e.javaClass.simpleName})")
            DECRYPTION_FAILED
        } catch (e: Exception) {
            Log.w(TAG, "Signal peer decryption failed (${e.javaClass.simpleName})")
            DECRYPTION_FAILED
        }
    }

    /**
     * Attempts to decrypt a peer envelope, returning `null` instead of the
     * [DECRYPTION_FAILED] / [DOWNGRADE_REJECTED] placeholders on any failure.
     *
     * Intended for non-text wire fields (attachment URLs, document payloads, location
     * payloads) where a placeholder would corrupt the semantics of the field.
     */
    fun tryDecryptFromPeer(
        remoteUserId: String,
        wireEnvelope: String,
        deviceId: Int = DEFAULT_DEVICE_ID
    ): String? {
        val result = decryptFromPeer(remoteUserId, wireEnvelope, deviceId)
        return if (result == DECRYPTION_FAILED || result == DOWNGRADE_REJECTED) null else result
    }

    @Synchronized
    fun initializeSession(remoteIdentifier: String): String {
        val sessionId = remoteIdentifier.trim().ifBlank { DEFAULT_SESSION_ID }
        ensureLocalLoopbackSession(sessionId)
        return sessionId
    }

    @Synchronized
    fun rotateSessionKey(sessionId: String = DEFAULT_SESSION_ID) {
        val normalized = sessionId.trim().ifBlank { DEFAULT_SESSION_ID }
        store.bumpCacheEpoch(normalized)
        store.deleteAllSessions(normalized)
        store.deleteSession(SignalProtocolAddress(localSenderName(normalized), LOCAL_SENDER_DEVICE_ID))
        store.deleteSession(SignalProtocolAddress(localReceiverName(normalized), LOCAL_RECEIVER_DEVICE_ID))
        ensureLocalLoopbackSession(normalized)
    }

    @Synchronized
    fun clearSession(sessionId: String) {
        val normalized = sessionId.trim()
        if (normalized.isEmpty()) return
        store.bumpCacheEpoch(normalized)
        store.deleteAllSessions(normalized)
        store.deleteAllSessions(localSenderName(normalized))
        store.deleteAllSessions(localReceiverName(normalized))
    }

    @Synchronized
    fun clearAllSessions() {
        store.clearAll()
    }

    @Synchronized
    @Throws(GeneralSecurityException::class)
    fun encryptMessage(messageText: String, sessionId: String = DEFAULT_SESSION_ID): String {
        val normalized = sessionId.trim().ifBlank { DEFAULT_SESSION_ID }
        if (store.containsSession(SignalProtocolAddress(normalized, DEFAULT_DEVICE_ID))) {
            return encryptForPeer(normalized, messageText, DEFAULT_DEVICE_ID)
        }
        return try {
            ensureLocalLoopbackSession(normalized)
            val senderSidePeer = SignalProtocolAddress(localReceiverName(normalized), LOCAL_RECEIVER_DEVICE_ID)
            val cipher = SessionCipher(store, senderSidePeer)
            val encrypted = cipher.encrypt(messageText.toByteArray(Charsets.UTF_8))
            val tag = encodeTag(normalized)
            formatEnvelope(
                type = encrypted.type,
                senderId = null,
                sessionTag = tag,
                payload = encrypted.serialize()
            )
        } catch (e: GeneralSecurityException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Signal message encryption failed (${e.javaClass.simpleName})")
            throw GeneralSecurityException("Signal message encryption failed", e)
        }
    }

    @Synchronized
    fun decryptMessage(ciphertext: String): String {
        if (!ciphertext.startsWith(LEGACY_V1_PREFIX)) {
            return ciphertext
        }

        val parsed = parseSignalEnvelope(ciphertext) ?: return DECRYPTION_FAILED
        val sessionId = parsed.sessionTag?.let { decodeTag(it) } ?: DEFAULT_SESSION_ID
        store.getCachedPlaintext(ciphertext, sessionId)?.let { return it }

        val externalAddress = SignalProtocolAddress(sessionId, DEFAULT_DEVICE_ID)
        val targetAddress = if (store.containsSession(externalAddress) || (parsed.messageType == CiphertextMessage.PREKEY_TYPE && parsed.sessionTag == null)) {
            externalAddress
        } else {
            SignalProtocolAddress(localSenderName(sessionId), LOCAL_SENDER_DEVICE_ID)
        }

        return try {
            val cipher = SessionCipher(store, targetAddress)
            val plaintextBytes = when (parsed.messageType) {
                CiphertextMessage.PREKEY_TYPE -> cipher.decrypt(PreKeySignalMessage(parsed.payload))
                CiphertextMessage.WHISPER_TYPE -> cipher.decrypt(SignalMessage(parsed.payload))
                else -> throw InvalidMessageException("Unsupported Signal ciphertext type: ${parsed.messageType}")
            }
            val plaintext = String(plaintextBytes, Charsets.UTF_8)
            store.cacheDecryptedPlaintext(ciphertext, plaintext, sessionId)
            plaintext
        } catch (e: Exception) {
            Log.w(TAG, "Signal message decryption failed (${e.javaClass.simpleName})")
            DECRYPTION_FAILED
        }
    }

    @Synchronized
    private fun ensureLocalLoopbackSession(sessionId: String) {
        val senderPeerAddress = SignalProtocolAddress(localReceiverName(sessionId), LOCAL_RECEIVER_DEVICE_ID)
        if (store.containsSession(senderPeerAddress)) {
            return
        }
        val bundle = generateOrLoadPublicPreKeyBundle(targetOneTimeCount = 4)
        val preKeyId = bundle.oneTimePreKeys.firstOrNull()?.keyId ?: store.allocateNextPreKeyId().also { id ->
            val rec = PreKeyRecord(id, ECKeyPair.generate())
            store.storePreKey(id, rec)
        }
        val preKeyRecord = store.loadPreKey(preKeyId)
        val signedRecord = store.loadSignedPreKey(bundle.signedPreKeyId)
        val kyberRecord = store.loadKyberPreKey(bundle.kyberPreKeyId)

        val remoteBundle = PreKeyBundle(
            bundle.registrationId,
            LOCAL_RECEIVER_DEVICE_ID,
            preKeyRecord.id,
            preKeyRecord.keyPair.publicKey,
            signedRecord.id,
            signedRecord.keyPair.publicKey,
            signedRecord.signature,
            store.identityKeyPair.publicKey,
            kyberRecord.id,
            kyberRecord.keyPair.publicKey,
            kyberRecord.signature
        )
        SessionBuilder(store, senderPeerAddress).process(remoteBundle)
    }

    private fun localSenderName(sessionId: String) = "local_tx_$sessionId"
    private fun localReceiverName(sessionId: String) = "local_rx_$sessionId"

    private data class ParsedSignalEnvelope(
        val messageType: Int,
        val sessionTag: String?,
        val payload: ByteArray
    )

    private fun formatEnvelope(
        type: Int,
        senderId: String?,
        sessionTag: String?,
        payload: ByteArray
    ): String {
        val b64 = Base64.encodeToString(payload, Base64.NO_WRAP)
        val tagPart = sessionTag ?: senderId?.let { encodeTag(it) } ?: ""
        return if (tagPart.isNotEmpty()) {
            "$SIGNAL_PREFIX$type:$tagPart:$b64"
        } else {
            "$SIGNAL_PREFIX$type:$b64"
        }
    }

    private fun parseSignalEnvelope(wireEnvelope: String): ParsedSignalEnvelope? {
        if (!wireEnvelope.startsWith(SIGNAL_PREFIX)) return null
        val rest = wireEnvelope.removePrefix(SIGNAL_PREFIX)
        val firstColon = rest.indexOf(':')
        if (firstColon <= 0) return null
        val msgType = rest.substring(0, firstColon).toIntOrNull() ?: return null
        val remainder = rest.substring(firstColon + 1)
        val secondColon = remainder.indexOf(':')
        return try {
            if (secondColon > 0) {
                val tag = remainder.substring(0, secondColon)
                val bytes = Base64.decode(remainder.substring(secondColon + 1), Base64.NO_WRAP)
                ParsedSignalEnvelope(msgType, tag, bytes)
            } else {
                val bytes = Base64.decode(remainder, Base64.NO_WRAP)
                ParsedSignalEnvelope(msgType, null, bytes)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun encodeTag(value: String): String =
        Base64.encodeToString(
            value.toByteArray(Charsets.UTF_8),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )

    private fun decodeTag(tag: String): String? = try {
        String(
            Base64.decode(tag, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING),
            Charsets.UTF_8
        )
    } catch (_: Exception) {
        null
    }

    private fun pruneExpiredSignedPreKeys(activeSignedId: Int, now: Long) {
        for (record in store.loadSignedPreKeys()) {
            if (record.id != activeSignedId && (now - record.timestamp) >= preKeyRetentionWindowMs) {
                store.removeSignedPreKey(record.id)
            }
        }
    }

    private fun pruneExpiredKyberPreKeys(activeKyberId: Int, now: Long) {
        for (record in store.loadKyberPreKeys()) {
            if (record.id != activeKyberId && (now - record.timestamp) >= preKeyRetentionWindowMs) {
                store.removeKyberPreKey(record.id)
            }
        }
    }

    companion object {
        private const val TAG = "SignalProtocolManager"
        private const val LEGACY_V1_PREFIX = "e2e:"
        private const val SIGNAL_PREFIX = "e2e:signal:"
        private const val DEFAULT_ONE_TIME_PREKEY_COUNT = 20
        const val DEFAULT_PREKEY_ROTATION_INTERVAL_MS = 7L * 24L * 60L * 60L * 1000L
        const val DEFAULT_PREKEY_RETENTION_WINDOW_MS = 21L * 24L * 60L * 60L * 1000L
        const val DEFAULT_DEVICE_ID = 1
        private const val LOCAL_SENDER_DEVICE_ID = 1
        private const val LOCAL_RECEIVER_DEVICE_ID = 2
        const val DEFAULT_SESSION_ID = "local_default"
        const val DECRYPTION_FAILED = "[Decryption Failed]"
        const val DOWNGRADE_REJECTED = "[Unencrypted Message Rejected]"

        @Volatile
        private var sharedStore: PersistentSignalProtocolStore? = null

        internal fun resolveStore(context: Context?): PersistentSignalProtocolStore {
            val resolvedContext = context?.applicationContext ?: run {
                try {
                    com.example.di.Injector.get().context.applicationContext
                } catch (_: Throwable) {
                    null
                }
            }
            if (resolvedContext != null) {
                return sharedStore ?: synchronized(this) {
                    sharedStore ?: PersistentSignalProtocolStore(resolvedContext).also { sharedStore = it }
                }
            }
            return PersistentSignalProtocolStore(null)
        }
    }
}
