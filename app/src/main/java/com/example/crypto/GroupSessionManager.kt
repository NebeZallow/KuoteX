package com.example.crypto

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import android.util.Log
import com.example.data.FirestoreClientProvider
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.signal.libsignal.protocol.DuplicateMessageException
import org.signal.libsignal.protocol.SignalProtocolAddress
import org.signal.libsignal.protocol.groups.GroupCipher
import org.signal.libsignal.protocol.groups.GroupSessionBuilder
import org.signal.libsignal.protocol.message.SenderKeyDistributionMessage
import java.security.GeneralSecurityException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Signal Protocol Sender Keys (group messaging) manager.
 *
 * Implements the "sender keys" part of the E2E protocol for group chats:
 * every member owns one sending session per (group, member) pair. The session is
 * bootstrapped with a [SenderKeyDistributionMessage] that is published once to Firestore
 * (`chats/{chatId}/sender_keys/{userId}`) and consumed by every other member.
 * Subsequent messages are encrypted with [GroupCipher] (AES-CBC + HMAC-SHA2 chains,
 * forward secrecy through key ratcheting) and transported in the wire envelope:
 *
 * ```
 * e2e:gsk:<distributionId>:<base64 SenderKeyMessage>
 * ```
 *
 * Security notes:
 * - Private sender-key state never leaves the device; only the *public* distribution
 *   message (signed sender key + chain public keys) is published.
 * - The distributionId is embedded in every [org.signal.libsignal.protocol.message.SenderKeyMessage],
 *   so receivers always know which distribution document to fetch before decrypting.
 * - Re-install / sender state loss generates a NEW distributionId and re-publishes,
 *   which invalidates stale receiver state for this member only.
 *
 * The Firestore transport is injectable via [distributionPublisher] / [distributionFetcher]
 * so unit tests can exercise the full publish -> fetch -> process -> decrypt pipeline
 * without Firebase.
 *
 * @param store the local [PersistentSignalProtocolStore]; also acts as the libsignal
 *              [org.signal.libsignal.protocol.groups.state.SenderKeyStore].
 * @param context optional application context for durable group-session preferences.
 *                When absent, session bookkeeping lives in memory only (unit tests).
 */
class GroupSessionManager(
    private val store: PersistentSignalProtocolStore,
    context: Context? = null,
    private val firestoreProvider: () -> FirebaseFirestore? = { FirestoreClientProvider.getFirestoreOrNull() },
    private val distributionPublisher: (suspend (groupId: String, senderUserId: String, distributionId: UUID, distributionB64: String) -> Unit)? = null,
    private val distributionFetcher: (suspend (groupId: String, senderUserId: String, distributionId: UUID) -> String?)? = null
) {

    companion object {
        private const val TAG = "GroupSessionManager"

        /** Wire prefix for Sender Keys group envelopes. */
        const val WIRE_PREFIX = "e2e:gsk:"

        private const val CHATS_COLLECTION = "chats"
        private const val SENDER_KEYS_SUBCOLLECTION = "sender_keys"
        private const val FIELD_DISTRIBUTION_ID = "distributionId"
        private const val FIELD_DISTRIBUTION = "distribution"
        private const val FIELD_UPDATED_AT = "updatedAt"
        private const val PREFS_FILE_NAME = "kuotex_group_session_prefs"
        private const val DEFAULT_DEVICE_ID = SignalProtocolManager.DEFAULT_DEVICE_ID

        private fun distIdKey(groupId: String, senderUserId: String): String = "dist_${groupId}_${senderUserId}"
        private fun distMsgKey(groupId: String, senderUserId: String): String = "distmsg_${groupId}_${senderUserId}"
        private fun publishedKey(groupId: String, senderUserId: String, distributionId: UUID): String =
            "published_${groupId}_${senderUserId}_$distributionId"
        private fun processedKey(groupId: String, senderUserId: String, distributionId: UUID): String =
            "proc_${groupId}_${senderUserId}_$distributionId"
        private fun groupCacheScope(groupId: String, senderUserId: String): String =
            "group:${groupId}_$senderUserId"
    }

    private val inMemoryPrefs = ConcurrentHashMap<String, String>()

    @Volatile
    private var prefs: SharedPreferences? = null

    init {
        val appContext = context?.applicationContext
        if (appContext != null) {
            prefs = appContext.getSharedPreferences(PREFS_FILE_NAME, Context.MODE_PRIVATE)
        }
    }

    private fun prefValue(key: String): String? =
        prefs?.getString(key, null) ?: inMemoryPrefs[key]

    private fun putPrefValue(key: String, value: String) {
        inMemoryPrefs[key] = value
        prefs?.edit()?.putString(key, value)?.apply()
    }

    /** Quick check whether a wire payload is a Sender Keys group envelope. */
    fun isGroupEnvelope(wireEnvelope: String): Boolean = wireEnvelope.startsWith(WIRE_PREFIX)

    /**
     * Encrypts [messageText] for the group chat [groupId] as member [selfUserId].
     *
     * Lazily bootstraps the member's sending session on first use (new random
     * distributionId + distribution message) and publishes it before the first
     * encrypted message. Fail-closed: throws [GeneralSecurityException] when the
     * distribution cannot be published, so callers can queue the message instead of
     * sending an unreadable one.
     */
    suspend fun encryptGroupMessage(
        groupId: String,
        selfUserId: String,
        messageText: String
    ): String = withContext(Dispatchers.IO) {
        val gid = groupId.trim()
        val uid = selfUserId.trim()
        if (gid.isEmpty() || uid.isEmpty()) {
            throw GeneralSecurityException("Group ID and sender user ID are required for group encryption")
        }
        if (messageText.isEmpty()) {
            throw GeneralSecurityException("Group message payload cannot be empty")
        }

        val distributionId = synchronized(this) {
            val existing = prefValue(distIdKey(gid, uid))?.let { parsed ->
                runCatching { UUID.fromString(parsed) }.getOrNull()
            }
            if (existing != null) {
                existing
            } else {
                val fresh = UUID.randomUUID()
                putPrefValue(distIdKey(gid, uid), fresh.toString())
                putPrefValue(distMsgKey(gid, uid), "") // invalidate any stale distribution
                Log.i(TAG, "Created new Sender Keys distribution $fresh for group=$gid member=$uid")
                fresh
            }
        }

        val distributionB64 = synchronized(this) {
            val cached = prefValue(distMsgKey(gid, uid))
            if (!cached.isNullOrBlank()) {
                cached
            } else {
                val skdm = GroupSessionBuilder(store)
                    .create(SignalProtocolAddress(uid, DEFAULT_DEVICE_ID), distributionId)
                val serialized = Base64.encodeToString(skdm.serialize(), Base64.NO_WRAP)
                putPrefValue(distMsgKey(gid, uid), serialized)
                serialized
            }
        }

        if (prefValue(publishedKey(gid, uid, distributionId)) != "1") {
            publishDistribution(gid, uid, distributionId, distributionB64)
            putPrefValue(publishedKey(gid, uid, distributionId), "1")
        }

        val cipherPayload = synchronized(this) {
            GroupCipher(store, SignalProtocolAddress(uid, DEFAULT_DEVICE_ID))
                .encrypt(distributionId, messageText.toByteArray(Charsets.UTF_8))
                .serialize()
        }
        "$WIRE_PREFIX$distributionId:" + Base64.encodeToString(cipherPayload, Base64.NO_WRAP)
    }

    /**
     * Decrypts a group envelope sent to [groupId] by member [senderUserId].
     *
     * Fetches (once per distributionId) and processes the sender's distribution message
     * before running [GroupCipher.decrypt]. Returns [SignalProtocolManager.DECRYPTION_FAILED]
     * on any failure (fail-closed), never returns plaintext-lookalike garbage.
     */
    suspend fun decryptGroupMessage(
        groupId: String,
        senderUserId: String,
        wireEnvelope: String
    ): String = withContext(Dispatchers.IO) {
        val gid = groupId.trim()
        val senderUid = senderUserId.trim()
        val parsed = parseGroupEnvelope(wireEnvelope)
        if (gid.isEmpty() || senderUid.isEmpty() || parsed == null) {
            return@withContext SignalProtocolManager.DECRYPTION_FAILED
        }

        val cacheScope = groupCacheScope(gid, senderUid)
        store.getCachedPlaintext(wireEnvelope, cacheScope)?.let { return@withContext it }

        try {
            ensureDistributionProcessed(gid, senderUid, parsed.distributionId)
            val plaintextBytes = synchronized(this) {
                GroupCipher(store, SignalProtocolAddress(senderUid, DEFAULT_DEVICE_ID))
                    .decrypt(parsed.payload)
            }
            val plaintext = String(plaintextBytes, Charsets.UTF_8)
            store.cacheDecryptedPlaintext(wireEnvelope, plaintext, cacheScope)
            plaintext
        } catch (e: DuplicateMessageException) {
            Log.w(TAG, "Duplicate group message ignored (sender=$senderUid)")
            store.getCachedPlaintext(wireEnvelope, cacheScope) ?: SignalProtocolManager.DECRYPTION_FAILED
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Group decrypt failed (sender=$senderUid, ${e.javaClass.simpleName}): ${e.message}")
            SignalProtocolManager.DECRYPTION_FAILED
        }
    }

    /**
     * Removes all local Sender Keys bookkeeping for a group (e.g. when the user leaves
     * the group or wants a hard session reset). The next send re-bootstraps the session.
     */
    @Synchronized
    fun resetGroupSession(groupId: String, selfUserId: String) {
        val gid = groupId.trim()
        val uid = selfUserId.trim()
        if (gid.isEmpty() || uid.isEmpty()) return
        store.bumpCacheEpoch(groupCacheScope(gid, uid))
        val distId = prefValue(distIdKey(gid, uid)) ?: return
        runCatching { UUID.fromString(distId) }.getOrNull()?.let { id ->
            removePrefValue(publishedKey(gid, uid, id))
        }
        removePrefValue(distIdKey(gid, uid))
        removePrefValue(distMsgKey(gid, uid))
    }

    // --- Distribution transport (Firestore by default) ---

    private suspend fun publishDistribution(
        groupId: String,
        selfUserId: String,
        distributionId: UUID,
        distributionB64: String
    ) {
        val custom = distributionPublisher
        if (custom != null) {
            custom(groupId, selfUserId, distributionId, distributionB64)
            return
        }
        val db = getFirestore()
            ?: throw GeneralSecurityException("Firestore unavailable for sender key distribution")
        db.collection(CHATS_COLLECTION)
            .document(groupId)
            .collection(SENDER_KEYS_SUBCOLLECTION)
            .document(selfUserId)
            .set(
                mapOf(
                    FIELD_DISTRIBUTION_ID to distributionId.toString(),
                    FIELD_DISTRIBUTION to distributionB64,
                    FIELD_UPDATED_AT to FieldValue.serverTimestamp()
                )
            )
            .await()
    }

    private suspend fun defaultFetchDistribution(
        groupId: String,
        senderUserId: String,
        distributionId: UUID
    ): String? {
        val db = getFirestore() ?: return null
        val snapshot = db.collection(CHATS_COLLECTION)
            .document(groupId)
            .collection(SENDER_KEYS_SUBCOLLECTION)
            .document(senderUserId)
            .get()
            .await()
        if (!snapshot.exists()) return null
        if (snapshot.getString(FIELD_DISTRIBUTION_ID) != distributionId.toString()) return null
        return snapshot.getString(FIELD_DISTRIBUTION)
    }

    private suspend fun ensureDistributionProcessed(
        groupId: String,
        senderUserId: String,
        distributionId: UUID
    ) {
        val procKey = processedKey(groupId, senderUserId, distributionId)
        if (prefValue(procKey) == "1") return

        // Our own sending session is already present in the local SenderKeyStore,
        // so own messages decrypt without any network fetch.
        if (prefValue(distIdKey(groupId, senderUserId)) == distributionId.toString()) {
            putPrefValue(procKey, "1")
            return
        }

        val distributionB64 = if (distributionFetcher != null) {
            distributionFetcher.invoke(groupId, senderUserId, distributionId)
        } else {
            defaultFetchDistribution(groupId, senderUserId, distributionId)
        }
        if (distributionB64.isNullOrBlank()) {
            throw GeneralSecurityException(
                "Sender key distribution unavailable for sender=$senderUserId distribution=$distributionId"
            )
        }

        synchronized(this) {
            val skdm = SenderKeyDistributionMessage(Base64.decode(distributionB64, Base64.NO_WRAP))
            GroupSessionBuilder(store).process(SignalProtocolAddress(senderUserId, DEFAULT_DEVICE_ID), skdm)
        }
        putPrefValue(procKey, "1")
    }

    private fun getFirestore(): FirebaseFirestore? = try {
        firestoreProvider()
    } catch (e: Exception) {
        Log.w(TAG, "Firestore unavailable for group session manager: ${e.message}")
        null
    }

    // --- Wire format helpers ---

    private data class ParsedGroupEnvelope(
        val distributionId: UUID,
        val payload: ByteArray
    )

    private fun parseGroupEnvelope(envelope: String): ParsedGroupEnvelope? {
        if (!envelope.startsWith(WIRE_PREFIX)) return null
        val rest = envelope.removePrefix(WIRE_PREFIX)
        val firstColon = rest.indexOf(':')
        if (firstColon <= 0) return null
        val distributionId = runCatching { UUID.fromString(rest.substring(0, firstColon)) }.getOrNull()
            ?: return null
        val payload = try {
            Base64.decode(rest.substring(firstColon + 1), Base64.NO_WRAP)
        } catch (_: Exception) {
            return null
        }
        if (payload.isEmpty()) return null
        return ParsedGroupEnvelope(distributionId, payload)
    }

    private fun removePrefValue(key: String) {
        inMemoryPrefs.remove(key)
        prefs?.edit()?.remove(key)?.apply()
    }
}
