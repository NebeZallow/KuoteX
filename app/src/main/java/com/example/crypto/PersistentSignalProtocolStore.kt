package com.example.crypto

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.signal.libsignal.protocol.IdentityKey
import org.signal.libsignal.protocol.IdentityKeyPair
import org.signal.libsignal.protocol.InvalidKeyIdException
import org.signal.libsignal.protocol.SignalProtocolAddress
import org.signal.libsignal.protocol.ecc.ECPublicKey
import org.signal.libsignal.protocol.groups.state.SenderKeyRecord
import org.signal.libsignal.protocol.state.IdentityKeyStore
import org.signal.libsignal.protocol.state.KyberPreKeyRecord
import org.signal.libsignal.protocol.state.PreKeyRecord
import org.signal.libsignal.protocol.state.SessionRecord
import org.signal.libsignal.protocol.state.SignalProtocolStore
import org.signal.libsignal.protocol.state.SignedPreKeyRecord
import org.signal.libsignal.protocol.util.KeyHelper
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Encrypted local [SignalProtocolStore] backing X3DH / PQXDH (Kyber-1024) and Double Ratchet keys
 * via `org.signal:libsignal-android`.
 *
 * All private keys (IdentityKeyPair, PreKeys, SignedPreKeys, KyberPreKeys, SessionRecords) stay
 * exclusively on-device inside [EncryptedSharedPreferences] (Android Keystore AES256-GCM)
 * and are NEVER transmitted to any server.
 */
class PersistentSignalProtocolStore(
    context: Context? = null,
    val decryptedCacheManager: DecryptedMessageCacheManager = DecryptedMessageCacheManager(MAX_DECRYPT_CACHE_ENTRIES)
) : SignalProtocolStore {

    private val appContext = context?.applicationContext
    private val inMemoryCache = ConcurrentHashMap<String, String>()
    private val identityChangeAlerts = ConcurrentHashMap<String, Boolean>()
    @Volatile
    private var legacyDiskCachePurged = false

    private val encryptedPrefs: SharedPreferences? by lazy {
        val ctx = appContext ?: return@lazy null
        try {
            val masterKey = MasterKey.Builder(ctx)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                ctx,
                PREFS_FILE_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            ).also { prefs ->
                purgeLegacyDiskCache(prefs)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "EncryptedSharedPreferences unavailable (${t.javaClass.simpleName}); using ephemeral memory Signal store")
            null
        }
    }

    private fun purgeLegacyDiskCache(prefs: SharedPreferences) {
        if (legacyDiskCachePurged) return
        legacyDiskCachePurged = true
        decryptedCacheManager.purgeLegacySharedPreferences(prefs)
        appContext?.let { decryptedCacheManager.purgeLegacySharedPreferences(it) }
    }

    private fun readString(key: String): String? {
        inMemoryCache[key]?.let { return it }
        val persisted = encryptedPrefs?.getString(key, null) ?: return null
        inMemoryCache[key] = persisted
        return persisted
    }

    private fun writeString(key: String, value: String) {
        inMemoryCache[key] = value
        encryptedPrefs?.edit()?.putString(key, value)?.apply()
    }

    private fun removeKey(key: String) {
        inMemoryCache.remove(key)
        encryptedPrefs?.edit()?.remove(key)?.apply()
    }

    private fun allKeys(): Set<String> {
        val keys = HashSet<String>(inMemoryCache.keys)
        encryptedPrefs?.all?.keys?.let { keys.addAll(it) }
        return keys
    }

    // --- IdentityKeyStore ---

    @Synchronized
    override fun getIdentityKeyPair(): IdentityKeyPair {
        val encoded = readString(KEY_IDENTITY_KEY_PAIR)
        if (!encoded.isNullOrBlank()) {
            try {
                return IdentityKeyPair(Base64.decode(encoded, Base64.NO_WRAP))
            } catch (e: Exception) {
                Log.w(TAG, "Failed to deserialize IdentityKeyPair, regenerating", e)
            }
        }
        val generated = IdentityKeyPair.generate()
        writeString(KEY_IDENTITY_KEY_PAIR, Base64.encodeToString(generated.serialize(), Base64.NO_WRAP))
        return generated
    }

    @Synchronized
    override fun getLocalRegistrationId(): Int {
        val existing = readString(KEY_REGISTRATION_ID)?.toIntOrNull()
        if (existing != null && existing > 0) {
            return existing
        }
        val generated = KeyHelper.generateRegistrationId(false)
        writeString(KEY_REGISTRATION_ID, generated.toString())
        return generated
    }

    @Synchronized
    override fun saveIdentity(
        address: SignalProtocolAddress,
        identityKey: IdentityKey
    ): IdentityKeyStore.IdentityChange {
        val storageKey = remoteIdentityKey(address)
        val newEncoded = Base64.encodeToString(identityKey.serialize(), Base64.NO_WRAP)
        val previousEncoded = readString(storageKey)
        if (previousEncoded == newEncoded) {
            return IdentityKeyStore.IdentityChange.NEW_OR_UNCHANGED
        }
        writeString(storageKey, newEncoded)
        return if (previousEncoded != null) {
            identityChangeAlerts[addressKey(address)] = true
            IdentityKeyStore.IdentityChange.REPLACED_EXISTING
        } else {
            IdentityKeyStore.IdentityChange.NEW_OR_UNCHANGED
        }
    }

    @Synchronized
    override fun isTrustedIdentity(
        address: SignalProtocolAddress,
        identityKey: IdentityKey,
        direction: IdentityKeyStore.Direction
    ): Boolean {
        val existing = getIdentity(address) ?: return true
        return existing == identityKey
    }

    @Synchronized
    override fun getIdentity(address: SignalProtocolAddress): IdentityKey? {
        val encoded = readString(remoteIdentityKey(address)) ?: return null
        return try {
            IdentityKey(Base64.decode(encoded, Base64.NO_WRAP), 0)
        } catch (_: Exception) {
            null
        }
    }

    @Synchronized
    fun trustUpdatedIdentity(address: SignalProtocolAddress, identityKey: IdentityKey) {
        writeString(
            remoteIdentityKey(address),
            Base64.encodeToString(identityKey.serialize(), Base64.NO_WRAP)
        )
        identityChangeAlerts.remove(addressKey(address))
    }

    fun hasIdentityChanged(address: SignalProtocolAddress): Boolean =
        identityChangeAlerts[addressKey(address)] == true

    // --- PreKeyStore ---

    @Synchronized
    override fun loadPreKey(preKeyId: Int): PreKeyRecord {
        val encoded = readString(preKeyKey(preKeyId))
            ?: throw InvalidKeyIdException("No PreKeyRecord for id=$preKeyId")
        return PreKeyRecord(Base64.decode(encoded, Base64.NO_WRAP))
    }

    @Synchronized
    override fun storePreKey(preKeyId: Int, record: PreKeyRecord) {
        writeString(preKeyKey(preKeyId), Base64.encodeToString(record.serialize(), Base64.NO_WRAP))
    }

    @Synchronized
    override fun containsPreKey(preKeyId: Int): Boolean =
        readString(preKeyKey(preKeyId)) != null

    @Synchronized
    override fun removePreKey(preKeyId: Int) {
        removeKey(preKeyKey(preKeyId))
    }

    @Synchronized
    fun allocateNextPreKeyId(): Int {
        val next = (readString(KEY_NEXT_PREKEY_ID)?.toIntOrNull() ?: 1).coerceAtLeast(1)
        writeString(KEY_NEXT_PREKEY_ID, (next + 1).toString())
        return next
    }

    @Synchronized
    fun countStoredPreKeys(): Int =
        allKeys().count { it.startsWith(PREFIX_PREKEY) }

    // --- SignedPreKeyStore ---

    @Synchronized
    override fun loadSignedPreKey(signedPreKeyId: Int): SignedPreKeyRecord {
        val encoded = readString(signedPreKeyKey(signedPreKeyId))
            ?: throw InvalidKeyIdException("No SignedPreKeyRecord for id=$signedPreKeyId")
        return SignedPreKeyRecord(Base64.decode(encoded, Base64.NO_WRAP))
    }

    @Synchronized
    override fun loadSignedPreKeys(): MutableList<SignedPreKeyRecord> {
        return allKeys()
            .filter { it.startsWith(PREFIX_SIGNED_PREKEY) }
            .mapNotNull { key ->
                val encoded = readString(key) ?: return@mapNotNull null
                try {
                    SignedPreKeyRecord(Base64.decode(encoded, Base64.NO_WRAP))
                } catch (_: Exception) {
                    null
                }
            }
            .toMutableList()
    }

    @Synchronized
    override fun storeSignedPreKey(signedPreKeyId: Int, record: SignedPreKeyRecord) {
        writeString(signedPreKeyKey(signedPreKeyId), Base64.encodeToString(record.serialize(), Base64.NO_WRAP))
    }

    @Synchronized
    override fun containsSignedPreKey(signedPreKeyId: Int): Boolean =
        readString(signedPreKeyKey(signedPreKeyId)) != null

    @Synchronized
    override fun removeSignedPreKey(signedPreKeyId: Int) {
        removeKey(signedPreKeyKey(signedPreKeyId))
    }

    @Synchronized
    fun getActiveSignedPreKeyId(): Int =
        readString(KEY_ACTIVE_SIGNED_PREKEY_ID)?.toIntOrNull() ?: 0

    @Synchronized
    fun setActiveSignedPreKeyId(id: Int) {
        writeString(KEY_ACTIVE_SIGNED_PREKEY_ID, id.toString())
    }

    // --- KyberPreKeyStore (PQXDH) ---

    @Synchronized
    override fun loadKyberPreKey(kyberPreKeyId: Int): KyberPreKeyRecord {
        val encoded = readString(kyberPreKeyKey(kyberPreKeyId))
            ?: throw InvalidKeyIdException("No KyberPreKeyRecord for id=$kyberPreKeyId")
        return KyberPreKeyRecord(Base64.decode(encoded, Base64.NO_WRAP))
    }

    @Synchronized
    override fun loadKyberPreKeys(): MutableList<KyberPreKeyRecord> {
        return allKeys()
            .filter { it.startsWith(PREFIX_KYBER_PREKEY) }
            .mapNotNull { key ->
                val encoded = readString(key) ?: return@mapNotNull null
                try {
                    KyberPreKeyRecord(Base64.decode(encoded, Base64.NO_WRAP))
                } catch (_: Exception) {
                    null
                }
            }
            .toMutableList()
    }

    @Synchronized
    override fun storeKyberPreKey(kyberPreKeyId: Int, record: KyberPreKeyRecord) {
        writeString(kyberPreKeyKey(kyberPreKeyId), Base64.encodeToString(record.serialize(), Base64.NO_WRAP))
    }

    @Synchronized
    override fun containsKyberPreKey(kyberPreKeyId: Int): Boolean =
        readString(kyberPreKeyKey(kyberPreKeyId)) != null

    @Synchronized
    override fun markKyberPreKeyUsed(kyberPreKeyId: Int, signedPreKeyId: Int, baseKey: ECPublicKey) {
        // Last-resort Kyber PreKey remains reusable across sessions until scheduled 7-day rotation
        Log.d(TAG, "KyberPreKey id=$kyberPreKeyId used with signedPreKeyId=$signedPreKeyId")
    }

    @Synchronized
    fun removeKyberPreKey(kyberPreKeyId: Int) {
        removeKey(kyberPreKeyKey(kyberPreKeyId))
    }

    @Synchronized
    fun getActiveKyberPreKeyId(): Int =
        readString(KEY_ACTIVE_KYBER_PREKEY_ID)?.toIntOrNull() ?: 0

    @Synchronized
    fun setActiveKyberPreKeyId(id: Int) {
        writeString(KEY_ACTIVE_KYBER_PREKEY_ID, id.toString())
    }

    // --- SessionStore ---

    @Synchronized
    override fun loadSession(address: SignalProtocolAddress): SessionRecord {
        val encoded = readString(sessionKey(address))
        if (!encoded.isNullOrBlank()) {
            try {
                return SessionRecord(Base64.decode(encoded, Base64.NO_WRAP))
            } catch (e: Exception) {
                Log.w(TAG, "Corrupted SessionRecord for ${address.name}, starting fresh", e)
            }
        }
        return SessionRecord()
    }

    @Synchronized
    override fun loadExistingSessions(addresses: MutableList<SignalProtocolAddress>): MutableList<SessionRecord> {
        return addresses.map { loadSession(it) }.toMutableList()
    }

    @Synchronized
    override fun getSubDeviceSessions(name: String): MutableList<Int> {
        val prefix = "${PREFIX_SESSION}${name}:"
        return allKeys()
            .filter { it.startsWith(prefix) }
            .mapNotNull { it.removePrefix(prefix).toIntOrNull() }
            .filter { it != 1 }
            .toMutableList()
    }

    @Synchronized
    override fun storeSession(address: SignalProtocolAddress, record: SessionRecord) {
        writeString(sessionKey(address), Base64.encodeToString(record.serialize(), Base64.NO_WRAP))
    }

    @Synchronized
    override fun containsSession(address: SignalProtocolAddress): Boolean {
        val encoded = readString(sessionKey(address)) ?: return false
        return try {
            val record = SessionRecord(Base64.decode(encoded, Base64.NO_WRAP))
            record.hasSenderChain()
        } catch (_: Exception) {
            false
        }
    }

    @Synchronized
    override fun deleteSession(address: SignalProtocolAddress) {
        removeKey(sessionKey(address))
    }

    @Synchronized
    override fun deleteAllSessions(name: String) {
        val prefix = "${PREFIX_SESSION}${name}:"
        allKeys().filter { it.startsWith(prefix) }.forEach { removeKey(it) }
    }

    // --- SenderKeyStore (delegated interface requirement for SignalProtocolStore) ---

    @Synchronized
    override fun storeSenderKey(sender: SignalProtocolAddress, distributionId: UUID, record: SenderKeyRecord) {
        writeString(senderKeyKey(sender, distributionId), Base64.encodeToString(record.serialize(), Base64.NO_WRAP))
    }

    @Synchronized
    override fun loadSenderKey(sender: SignalProtocolAddress, distributionId: UUID): SenderKeyRecord? {
        val encoded = readString(senderKeyKey(sender, distributionId)) ?: return null
        return try {
            SenderKeyRecord(Base64.decode(encoded, Base64.NO_WRAP))
        } catch (_: Exception) {
            null
        }
    }

    // --- Bounded Memory-Only LRU Plaintext Cache (never persisted to disk) ---

    @Synchronized
    fun cacheDecryptedPlaintext(wireEnvelope: String, plaintext: String, sessionScope: String = GLOBAL_CACHE_SCOPE) {
        // Trigger lazy legacy cleanup if EncryptedSharedPreferences exists
        if (!legacyDiskCachePurged) {
            encryptedPrefs
        }
        decryptedCacheManager.put(wireEnvelope, plaintext, sessionScope)
    }

    @Synchronized
    fun getCachedPlaintext(wireEnvelope: String, sessionScope: String = GLOBAL_CACHE_SCOPE): String? {
        if (!legacyDiskCachePurged) {
            encryptedPrefs
        }
        return decryptedCacheManager.get(wireEnvelope, sessionScope)
    }

    @Synchronized
    fun decryptedCacheSize(): Int = decryptedCacheManager.size()

    @Synchronized
    fun bumpCacheEpoch(sessionScope: String) {
        decryptedCacheManager.invalidateScope(sessionScope)
    }

    @Synchronized
    fun clearAll() {
        inMemoryCache.clear()
        identityChangeAlerts.clear()
        decryptedCacheManager.clear()
        encryptedPrefs?.edit()?.clear()?.apply()
    }

    private fun addressKey(address: SignalProtocolAddress): String = "${address.name}:${address.deviceId}"
    private fun remoteIdentityKey(address: SignalProtocolAddress): String = "$PREFIX_REMOTE_IDENTITY${addressKey(address)}"
    private fun preKeyKey(preKeyId: Int): String = "$PREFIX_PREKEY$preKeyId"
    private fun signedPreKeyKey(signedPreKeyId: Int): String = "$PREFIX_SIGNED_PREKEY$signedPreKeyId"
    private fun kyberPreKeyKey(kyberPreKeyId: Int): String = "$PREFIX_KYBER_PREKEY$kyberPreKeyId"
    private fun sessionKey(address: SignalProtocolAddress): String = "$PREFIX_SESSION${addressKey(address)}"
    private fun senderKeyKey(address: SignalProtocolAddress, distributionId: UUID): String =
        "$PREFIX_SENDER_KEY${addressKey(address)}:$distributionId"

    companion object {
        private const val TAG = "PersistentSignalStore"
        private const val PREFS_FILE_NAME = "signal_protocol_e2ee_store_v2"
        internal const val MAX_DECRYPT_CACHE_ENTRIES = DecryptedMessageCacheManager.DEFAULT_MAX_CAPACITY
        private const val KEY_IDENTITY_KEY_PAIR = "identity_key_pair"
        private const val KEY_REGISTRATION_ID = "local_registration_id"
        private const val KEY_NEXT_PREKEY_ID = "next_prekey_id"
        private const val KEY_ACTIVE_SIGNED_PREKEY_ID = "active_signed_prekey_id"
        private const val KEY_ACTIVE_KYBER_PREKEY_ID = "active_kyber_prekey_id"
        private const val PREFIX_REMOTE_IDENTITY = "remote_id_"
        private const val PREFIX_PREKEY = "prekey_"
        private const val PREFIX_SIGNED_PREKEY = "signed_prekey_"
        private const val PREFIX_KYBER_PREKEY = "kyber_prekey_"
        private const val PREFIX_SESSION = "session_"
        private const val PREFIX_SENDER_KEY = "sender_key_"
        internal const val PREFIX_DECRYPTED_CACHE = DecryptedMessageCacheManager.LEGACY_CACHE_KEY_PREFIX
        internal const val PREFIX_CACHE_EPOCH = DecryptedMessageCacheManager.LEGACY_EPOCH_KEY_PREFIX
        private const val GLOBAL_CACHE_SCOPE = DecryptedMessageCacheManager.DEFAULT_SCOPE
    }
}
