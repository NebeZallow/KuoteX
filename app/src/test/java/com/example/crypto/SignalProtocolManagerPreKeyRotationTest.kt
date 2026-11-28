package com.example.crypto

import android.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.signal.libsignal.protocol.IdentityKey
import org.signal.libsignal.protocol.ecc.ECPublicKey
import org.signal.libsignal.protocol.kem.KEMPublicKey
import org.signal.libsignal.protocol.state.PreKeyBundle

/**
 * Covers the audit fixes on the pairwise Signal layer:
 * 1. SignedPreKey / KyberPreKey scheduled rotation via the injectable [SignalProtocolManager.clock].
 * 2. Retention-window pruning of rotated-out PreKey records.
 * 3. [SignalProtocolManager.tryDecryptFromPeer] null-on-failure semantics for attachment fields.
 * 4. Attachment reference round trip through a pairwise X3DH + Double Ratchet session.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SignalProtocolManagerPreKeyRotationTest {

    @Test
    fun `prekeys rotate after the rotation interval`() {
        val store = PersistentSignalProtocolStore()
        val manager = SignalProtocolManager(store = store)
        val first = manager.generateOrLoadPublicPreKeyBundle(targetOneTimeCount = 2)

        val rotationMoment = System.currentTimeMillis() +
            SignalProtocolManager.DEFAULT_PREKEY_ROTATION_INTERVAL_MS + 60_000L
        val rotatedManager = SignalProtocolManager(store = store, clock = { rotationMoment })
        val second = rotatedManager.generateOrLoadPublicPreKeyBundle(targetOneTimeCount = 2)

        assertNotEquals(first.signedPreKeyId, second.signedPreKeyId)
        assertNotEquals(first.kyberPreKeyId, second.kyberPreKeyId)
        // Rotated-out records stay within the retention window
        assertTrue(store.containsSignedPreKey(first.signedPreKeyId))
        assertTrue(store.containsKyberPreKey(first.kyberPreKeyId))
    }

    @Test
    fun `prekeys are reused before the rotation interval elapses`() {
        val store = PersistentSignalProtocolStore()
        val manager = SignalProtocolManager(store = store)
        val first = manager.generateOrLoadPublicPreKeyBundle(targetOneTimeCount = 2)

        val shortlyAfter = System.currentTimeMillis() + 60_000L
        val sameEpochManager = SignalProtocolManager(store = store, clock = { shortlyAfter })
        val second = sameEpochManager.generateOrLoadPublicPreKeyBundle(targetOneTimeCount = 2)

        assertEquals(first.signedPreKeyId, second.signedPreKeyId)
        assertEquals(first.kyberPreKeyId, second.kyberPreKeyId)
    }

    @Test
    fun `rotated-out prekeys are pruned after the retention window`() {
        val store = PersistentSignalProtocolStore()
        val manager = SignalProtocolManager(store = store)
        val first = manager.generateOrLoadPublicPreKeyBundle(targetOneTimeCount = 2)

        val longAfter = System.currentTimeMillis() +
            SignalProtocolManager.DEFAULT_PREKEY_ROTATION_INTERVAL_MS +
            SignalProtocolManager.DEFAULT_PREKEY_RETENTION_WINDOW_MS + 60_000L
        val pruningManager = SignalProtocolManager(store = store, clock = { longAfter })
        pruningManager.generateOrLoadPublicPreKeyBundle(targetOneTimeCount = 2)

        assertFalse(store.containsSignedPreKey(first.signedPreKeyId))
        assertFalse(store.containsKyberPreKey(first.kyberPreKeyId))
    }

    @Test
    fun `tryDecryptFromPeer returns null on undecryptable envelopes`() {
        val manager = SignalProtocolManager(
            store = PersistentSignalProtocolStore(),
            strictDowngradeProtection = true
        )

        // Corrupted base64 payload inside a valid envelope prefix
        assertNull(manager.tryDecryptFromPeer("peer_uid", "e2e:signal:2:not-base64!!!"))
        // Plaintext payload under strict mode is rejected as a downgrade
        assertNull(manager.tryDecryptFromPeer("peer_uid", "plain text not encrypted"))
    }

    @Test
    fun `attachment reference round trips through the pairwise session`() {
        val aliceStore = PersistentSignalProtocolStore()
        val bobStore = PersistentSignalProtocolStore()
        val alice = SignalProtocolManager(store = aliceStore)
        val bob = SignalProtocolManager(store = bobStore)

        val bobBundle = toRemotePreKeyBundle(bob.generateOrLoadPublicPreKeyBundle(targetOneTimeCount = 2))
        alice.establishX3DHSession("bob_uid", bobBundle)
        assertTrue(alice.hasSession("bob_uid"))

        val mediaUrl = "https://firebasestorage.googleapis.com/v0/b/app.appspot.com/o/voice%2Faac1.ogg?alt=media&token=t"
        val wire = alice.encryptForPeer("bob_uid", mediaUrl)
        assertTrue(wire.startsWith("e2e:signal:"))
        assertFalse(wire.contains(mediaUrl))

        assertEquals(mediaUrl, bob.decryptFromPeer("alice_uid", wire))
        assertEquals(mediaUrl, alice.tryDecryptFromPeer("bob_uid", wire))
    }

    private fun toRemotePreKeyBundle(publicBundle: LocalPublicPreKeyBundle): PreKeyBundle {
        val otp = publicBundle.oneTimePreKeys.first()
        return PreKeyBundle(
            publicBundle.registrationId,
            publicBundle.deviceId,
            otp.keyId,
            ECPublicKey(Base64.decode(otp.publicKeyBase64, Base64.NO_WRAP)),
            publicBundle.signedPreKeyId,
            ECPublicKey(Base64.decode(publicBundle.signedPreKeyPublicBase64, Base64.NO_WRAP)),
            Base64.decode(publicBundle.signedPreKeySignatureBase64, Base64.NO_WRAP),
            IdentityKey(Base64.decode(publicBundle.identityKeyBase64, Base64.NO_WRAP)),
            publicBundle.kyberPreKeyId,
            KEMPublicKey(Base64.decode(publicBundle.kyberPreKeyPublicBase64, Base64.NO_WRAP)),
            Base64.decode(publicBundle.kyberPreKeySignatureBase64, Base64.NO_WRAP)
        )
    }
}
