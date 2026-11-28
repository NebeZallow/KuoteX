package com.example.crypto

import android.content.Context
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.signal.libsignal.protocol.DuplicateMessageException
import org.signal.libsignal.protocol.IdentityKey
import org.signal.libsignal.protocol.SessionCipher
import org.signal.libsignal.protocol.SignalProtocolAddress
import org.signal.libsignal.protocol.ecc.ECPublicKey
import org.signal.libsignal.protocol.kem.KEMPublicKey
import org.signal.libsignal.protocol.message.CiphertextMessage
import org.signal.libsignal.protocol.message.SignalMessage
import org.signal.libsignal.protocol.state.PreKeyBundle
import java.security.GeneralSecurityException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SignalProtocolManagerTest {

    private fun toRemotePreKeyBundle(publicBundle: LocalPublicPreKeyBundle): PreKeyBundle {
        val identityKey = IdentityKey(Base64.decode(publicBundle.identityKeyBase64, Base64.NO_WRAP))
        val signedPreKey = ECPublicKey(Base64.decode(publicBundle.signedPreKeyPublicBase64, Base64.NO_WRAP))
        val signature = Base64.decode(publicBundle.signedPreKeySignatureBase64, Base64.NO_WRAP)
        val otp = publicBundle.oneTimePreKeys.firstOrNull()
        val otpPublic = otp?.let { ECPublicKey(Base64.decode(it.publicKeyBase64, Base64.NO_WRAP)) }
        val kyberPreKey = KEMPublicKey(Base64.decode(publicBundle.kyberPreKeyPublicBase64, Base64.NO_WRAP))
        val kyberSignature = Base64.decode(publicBundle.kyberPreKeySignatureBase64, Base64.NO_WRAP)
        return PreKeyBundle(
            publicBundle.registrationId,
            publicBundle.deviceId,
            otp?.keyId ?: PreKeyBundle.NULL_PRE_KEY_ID,
            otpPublic,
            publicBundle.signedPreKeyId,
            signedPreKey,
            signature,
            identityKey,
            publicBundle.kyberPreKeyId,
            kyberPreKey,
            kyberSignature
        )
    }

    @Test
    fun `two-party X3DH and Double Ratchet exchange encrypts end-to-end without shared server secret`() {
        val aliceStore = PersistentSignalProtocolStore()
        val bobStore = PersistentSignalProtocolStore()
        val serverStore = PersistentSignalProtocolStore()

        val alice = SignalProtocolManager(store = aliceStore)
        val bob = SignalProtocolManager(store = bobStore)
        val eavesdropper = SignalProtocolManager(store = serverStore)

        val bobPublicBundle = bob.generateOrLoadPublicPreKeyBundle(targetOneTimeCount = 5)
        alice.generateIdentityKeyPair()

        val claimedPreKeyId = bobPublicBundle.oneTimePreKeys.first().keyId
        assertTrue(bobStore.containsPreKey(claimedPreKeyId))
        alice.establishX3DHSession("bob_uid", toRemotePreKeyBundle(bobPublicBundle))
        assertTrue(alice.hasSession("bob_uid"))

        val msg1 = "Привет, Боб! Это настоящее E2E."
        val wire1 = alice.encryptForPeer("bob_uid", msg1)
        assertTrue(wire1.startsWith("e2e:signal:"))
        assertFalse(wire1.contains(msg1))

        assertEquals(SignalProtocolManager.DECRYPTION_FAILED, eavesdropper.decryptFromPeer("alice_uid", wire1))

        assertEquals(msg1, bob.decryptFromPeer("alice_uid", wire1))
        assertFalse("Used X3DH One-Time PreKey must be deleted after consumption", bobStore.containsPreKey(claimedPreKeyId))
        assertTrue(bob.hasSession("alice_uid"))

        assertEquals(msg1, bob.decryptFromPeer("alice_uid", wire1))

        val msg2 = "Привет, Алиса! Ратчет сработал."
        val wire2 = bob.encryptForPeer("alice_uid", msg2)
        assertTrue(wire2.startsWith("e2e:signal:${CiphertextMessage.WHISPER_TYPE}:"))
        assertFalse(wire2.contains(msg2))
        assertEquals(msg2, alice.decryptFromPeer("bob_uid", wire2))

        val wire3a = alice.encryptForPeer("bob_uid", "repeat me")
        val wire3b = alice.encryptForPeer("bob_uid", "repeat me")
        assertNotEquals(wire3a, wire3b)
        assertEquals("repeat me", bob.decryptFromPeer("alice_uid", wire3a))
        assertEquals("repeat me", bob.decryptFromPeer("alice_uid", wire3b))
    }

    @Test
    fun `raw Signal Double Ratchet rejects duplicate message replay with DuplicateMessageException`() {
        val aliceStore = PersistentSignalProtocolStore()
        val bobStore = PersistentSignalProtocolStore()
        val alice = SignalProtocolManager(store = aliceStore)
        val bob = SignalProtocolManager(store = bobStore)

        val bobBundle = toRemotePreKeyBundle(bob.generateOrLoadPublicPreKeyBundle(3))
        alice.establishX3DHSession("bob_replay", bobBundle)

        val wire1 = alice.encryptForPeer("bob_replay", "First")
        assertEquals("First", bob.decryptFromPeer("alice_replay", wire1))

        val wire2 = alice.encryptForPeer("bob_replay", "One-time key message")
        val payloadB64 = wire2.substringAfterLast(':')
        val cipherBytes = Base64.decode(payloadB64, Base64.NO_WRAP)

        val bobCipher = SessionCipher(bobStore, SignalProtocolAddress("alice_replay", 1))
        val firstDecrypt = String(bobCipher.decrypt(SignalMessage(cipherBytes)), Charsets.UTF_8)
        assertEquals("One-time key message", firstDecrypt)

        try {
            bobCipher.decrypt(SignalMessage(cipherBytes))
            fail("Expected DuplicateMessageException after ephemeral message key was erased")
        } catch (_: DuplicateMessageException) {
            // Expected Double Ratchet forward-secrecy behavior
        }
    }

    @Test
    fun `Safety Number matches symmetrically between Alice and Bob and changes on key change`() {
        val aliceStore = PersistentSignalProtocolStore()
        val bobStore = PersistentSignalProtocolStore()
        val alice = SignalProtocolManager(store = aliceStore)
        val bob = SignalProtocolManager(store = bobStore)

        val bobBundle = toRemotePreKeyBundle(bob.generateOrLoadPublicPreKeyBundle(2))
        alice.establishX3DHSession("bob_safe", bobBundle)
        val wire = alice.encryptForPeer("bob_safe", "handshake")
        assertEquals("handshake", bob.decryptFromPeer("alice_safe", wire))

        val aliceSafety = alice.getSafetyNumber("alice_safe", "bob_safe")
        val bobSafety = bob.getSafetyNumber("bob_safe", "alice_safe")
        assertNotNull(aliceSafety)
        assertEquals(60, aliceSafety!!.replace("\\s+".toRegex(), "").length)
        assertEquals(aliceSafety, bobSafety)

        val malloryBob = SignalProtocolManager(store = PersistentSignalProtocolStore())
        val malloryBundle = toRemotePreKeyBundle(malloryBob.generateOrLoadPublicPreKeyBundle(2))
        try {
            alice.establishX3DHSession("bob_safe", malloryBundle)
            fail("Expected GeneralSecurityException when remote identity key changes (TOFU)")
        } catch (expected: GeneralSecurityException) {
            assertTrue((expected.message ?: "").contains("identity", ignoreCase = true))
        }
    }

    @Test
    fun `encryptForPeer and encryptMessage fail closed without leaking plaintext`() {
        val manager = SignalProtocolManager(store = PersistentSignalProtocolStore())

        try {
            manager.encryptForPeer("unknown_peer", "Sensitive secret")
            fail("Expected GeneralSecurityException when no X3DH session exists")
        } catch (expected: GeneralSecurityException) {
            assertFalse((expected.message ?: "").contains("Sensitive secret"))
        }

        val encrypted = manager.encryptMessage("Alpha payload", sessionId = "peer_alpha")
        assertTrue(encrypted.startsWith("e2e:signal:"))
        assertEquals("Alpha payload", manager.decryptMessage(encrypted))

        manager.rotateSessionKey("peer_alpha")
        assertEquals(SignalProtocolManager.DECRYPTION_FAILED, manager.decryptMessage(encrypted))
    }

    @Test
    fun `decryptMessage does not strip legacy ciphertext bracket prefix`() {
        val manager = SignalProtocolManager(store = PersistentSignalProtocolStore())
        val raw = "ciphertext:[leaked]"
        assertEquals(raw, manager.decryptMessage(raw))
        assertNotEquals("leaked]", manager.decryptMessage(raw))
    }

    @Test
    fun `cryptoSession fails closed on malformed ciphertext`() {
        CryptoSession("test_sess").use { session ->
            val enc = session.encryptPayload("Private payload")
            assertTrue(enc.startsWith("e2e_sess:test_sess:"))
            assertFalse(enc.contains("Private payload"))
            assertEquals("Private payload", session.decryptPayload(enc))

            try {
                session.decryptPayload("e2e_sess:test_sess:AAAA")
                fail("Expected GeneralSecurityException for tampered ciphertext")
            } catch (_: GeneralSecurityException) {
                // Expected fail-closed behavior
            }
        }
    }

    @Test
    fun `context-backed PersistentSignalProtocolStore works cleanly in Android test runtime`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = SignalProtocolManager(context)
        val encrypted = manager.encryptMessage("Context encrypted", sessionId = "room_42")
        assertTrue(encrypted.startsWith("e2e:signal:"))
        assertEquals("Context encrypted", manager.decryptMessage(encrypted))
    }

    @Test
    fun `memory-only LRU decrypt cache caps at 200 entries and clears on bumpCacheEpoch`() {
        val store = PersistentSignalProtocolStore()
        for (i in 1..250) {
            store.cacheDecryptedPlaintext("e2e:signal:3:msg_$i", "plain_$i", sessionScope = "peer_lru")
        }
        assertEquals(PersistentSignalProtocolStore.MAX_DECRYPT_CACHE_ENTRIES, store.decryptedCacheSize())
        assertEquals(null, store.getCachedPlaintext("e2e:signal:3:msg_1", sessionScope = "peer_lru"))
        assertEquals("plain_250", store.getCachedPlaintext("e2e:signal:3:msg_250", sessionScope = "peer_lru"))

        store.cacheDecryptedPlaintext("e2e:signal:3:other", "other_plain", sessionScope = "peer_other")
        store.bumpCacheEpoch("peer_lru")
        assertEquals(null, store.getCachedPlaintext("e2e:signal:3:msg_250", sessionScope = "peer_lru"))
        assertEquals("other_plain", store.getCachedPlaintext("e2e:signal:3:other", sessionScope = "peer_other"))
    }

    @Test
    fun `strictDowngradeProtection rejects unencrypted wire payloads while non-strict allows migration`() {
        val strictMgr = SignalProtocolManager(
            store = PersistentSignalProtocolStore(),
            strictDowngradeProtection = true
        )
        assertEquals(
            SignalProtocolManager.DOWNGRADE_REJECTED,
            strictMgr.decryptFromPeer("peer_downgrade", "plaintext injection without e2e prefix")
        )

        val permissiveMgr = SignalProtocolManager(
            store = PersistentSignalProtocolStore(),
            strictDowngradeProtection = false
        )
        assertEquals(
            "legacy plaintext message",
            permissiveMgr.decryptFromPeer("peer_downgrade", "legacy plaintext message")
        )
    }

    @Test
    fun `signed and kyber prekeys rotate after 7 days while retaining old keys for delayed messages`() {
        var nowMs = 1_700_000_000_000L
        val bobStore = PersistentSignalProtocolStore()
        val bob = SignalProtocolManager(
            store = bobStore,
            strictDowngradeProtection = true,
            clock = { nowMs }
        )
        val alice = SignalProtocolManager(
            store = PersistentSignalProtocolStore(),
            strictDowngradeProtection = true,
            clock = { nowMs }
        )

        val bundleV1 = bob.generateOrLoadPublicPreKeyBundle(targetOneTimeCount = 3)
        // Before 7 days, active IDs must remain unchanged
        nowMs += 3L * 24L * 60L * 60L * 1000L
        val bundleBeforeRotation = bob.generateOrLoadPublicPreKeyBundle(targetOneTimeCount = 3)
        assertEquals(bundleV1.signedPreKeyId, bundleBeforeRotation.signedPreKeyId)
        assertEquals(bundleV1.kyberPreKeyId, bundleBeforeRotation.kyberPreKeyId)

        // Alice establishes session against v1 bundle, encrypts a delayed message before Bob rotates
        alice.establishX3DHSession("bob_rot", toRemotePreKeyBundle(bundleV1))
        val delayedWire = alice.encryptForPeer("bob_rot", "Delayed pre-rotation hello")

        // Advance past 7 days -> SignedPreKey and KyberPreKey must rotate to new IDs
        nowMs += 5L * 24L * 60L * 60L * 1000L
        val bundleV2 = bob.generateOrLoadPublicPreKeyBundle(targetOneTimeCount = 3)
        assertNotEquals(bundleV1.signedPreKeyId, bundleV2.signedPreKeyId)
        assertNotEquals(bundleV1.kyberPreKeyId, bundleV2.kyberPreKeyId)
        assertTrue(bobStore.containsSignedPreKey(bundleV1.signedPreKeyId))
        assertTrue(bobStore.containsKyberPreKey(bundleV1.kyberPreKeyId))

        // Bob must still decrypt the delayed PreKeySignalMessage built with v1 keys
        assertEquals("Delayed pre-rotation hello", bob.decryptFromPeer("alice_rot", delayedWire))

        // Advance past 21-day total retention window -> old v1 keys are pruned while v2 stays active
        nowMs += 15L * 24L * 60L * 60L * 1000L
        val bundleV3 = bob.generateOrLoadPublicPreKeyBundle(targetOneTimeCount = 3)
        assertFalse(bobStore.containsSignedPreKey(bundleV1.signedPreKeyId))
        assertFalse(bobStore.containsKyberPreKey(bundleV1.kyberPreKeyId))
        assertTrue(bobStore.containsSignedPreKey(bundleV3.signedPreKeyId))
        assertTrue(bobStore.containsKyberPreKey(bundleV3.kyberPreKeyId))
    }
}
