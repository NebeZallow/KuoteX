package com.example.crypto

import android.util.Base64
import com.example.data.repository.FirestoreChatRepositoryImpl
import com.example.ui.components.formatSafetyNumberGrid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class E2EKeyExchangeIntegrationTest {

    @Test
    fun `resolveOtherUserId extracts remote peer accurately including underscored UIDs`() {
        assertEquals(
            "uid_bob_2",
            FirestoreChatRepositoryImpl.resolveOtherUserId("direct_uid_alice_1_uid_bob_2", "uid_alice_1")
        )
        assertEquals(
            "uid_alice_1",
            FirestoreChatRepositoryImpl.resolveOtherUserId("direct_uid_alice_1_uid_bob_2", "uid_bob_2")
        )
        assertNull(FirestoreChatRepositoryImpl.resolveOtherUserId("group_123", "uid_alice_1"))
    }

    @Test
    fun `formatSafetyNumberGrid renders 60 digits into 3 readable rows`() {
        val raw = "12345 67890 11111 22222 33333 44444 55555 66666 77777 88888 99999 00000"
        val rows = formatSafetyNumberGrid(raw)
        assertEquals(3, rows.size)
        assertEquals("12345  67890  11111  22222", rows[0])
        assertEquals("33333  44444  55555  66666", rows[1])
        assertEquals("77777  88888  99999  00000", rows[2])
    }

    @Test
    fun `E2EKeyExchangeRepository exposes session state and Safety Number`() {
        val aliceMgr = SignalProtocolManager(store = PersistentSignalProtocolStore())
        val bobMgr = SignalProtocolManager(store = PersistentSignalProtocolStore())

        val aliceRepo = E2EKeyExchangeRepository(aliceMgr, firestoreProvider = { null })
        assertFalse(aliceRepo.hasSession("bob_uid"))
        assertFalse(aliceRepo.hasIdentityChanged("bob_uid"))

        val bobPublic = bobMgr.generateOrLoadPublicPreKeyBundle(2)
        val otp = bobPublic.oneTimePreKeys.first()
        val remoteBundle = PreKeyBundle(
            bobPublic.registrationId,
            bobPublic.deviceId,
            otp.keyId,
            ECPublicKey(Base64.decode(otp.publicKeyBase64, Base64.NO_WRAP)),
            bobPublic.signedPreKeyId,
            ECPublicKey(Base64.decode(bobPublic.signedPreKeyPublicBase64, Base64.NO_WRAP)),
            Base64.decode(bobPublic.signedPreKeySignatureBase64, Base64.NO_WRAP),
            IdentityKey(Base64.decode(bobPublic.identityKeyBase64, Base64.NO_WRAP)),
            bobPublic.kyberPreKeyId,
            KEMPublicKey(Base64.decode(bobPublic.kyberPreKeyPublicBase64, Base64.NO_WRAP)),
            Base64.decode(bobPublic.kyberPreKeySignatureBase64, Base64.NO_WRAP)
        )

        aliceMgr.establishX3DHSession("bob_uid", remoteBundle)
        assertTrue(aliceRepo.hasSession("bob_uid"))
        val safetyNumber = aliceRepo.getSafetyNumber("alice_uid", "bob_uid")
        assertNotNull(safetyNumber)
        assertEquals(60, safetyNumber!!.replace("\\s+".toRegex(), "").length)
    }
}
