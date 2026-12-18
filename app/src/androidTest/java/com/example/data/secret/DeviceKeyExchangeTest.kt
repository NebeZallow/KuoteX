package com.example.data.secret

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/** A real Android Keystore is needed for this test. No Firebase connection or signed-in user. */
@RunWith(AndroidJUnit4::class)
class DeviceKeyExchangeTest {
    @Test fun deviceWrappedKeysSurviveReopeningAndProduceCanonicalFirestoreRecords() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val session = UUID.randomUUID().toString().replace("-", "").take(20)
        val keys = SecretChatKeys(context)
        val first = keys.create("first", session)
        val second = keys.create("second", session)
        val spki = Regex("MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE[A-Za-z0-9+/]{85}[AQgw]==")
        assertTrue(spki.matches(first) && spki.matches(second))
        val sending = keys.open("first", session, "first", "second", first, second)
        val receiving = SecretChatKeys(context).open("second", session, "first", "second", first, second)
        assertArrayEquals(sending.fingerprint, receiving.fingerprint)
        val ciphertext = sending.encrypt("keytest", "first", "Привет")
        assertEquals("Привет", receiving.decrypt("keytest", "first", ciphertext))
        val reopened = SecretChatKeys(context).open("first", session, "first", "second", first, second)
        assertEquals("Привет", reopened.decrypt("keytest", "first", ciphertext))
    }
}
