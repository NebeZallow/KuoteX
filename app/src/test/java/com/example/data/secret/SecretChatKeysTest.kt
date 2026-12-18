package com.example.data.secret

import com.google.crypto.tink.subtle.Base64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.FileNotFoundException
import java.security.GeneralSecurityException
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import javax.crypto.KeyGenerator

class SecretChatKeysTest {
    @get:Rule val folder = TemporaryFolder()
    private val deviceKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val keys get() = SecretChatKeys(folder.root) { deviceKey }
    private val alice by lazy { keys.create("alice", "session") }
    private val bob by lazy { keys.create("bob", "session") }

    private fun open(owner: String) = keys.open(owner, "session", "alice", "bob", alice, bob)

    @Test fun participantsCanReopenAndReadBothDirections() {
        val a = open("alice")
        val b = open("bob")
        assertNotEquals(alice, bob)
        assertEquals(alice, keys.create("alice", "session"))
        assertEquals(32, a.fingerprint.size)
        assertArrayEquals(a.fingerprint, b.fingerprint)
        val message = "Привет 👋\n秘密"
        val encrypted = a.encrypt("1", "alice", message)
        assertFalse(encrypted.contains('\n'))
        assertEquals(message.toByteArray().size + 12 + 16, Base64.decode(encrypted).size)
        assertNotEquals(encrypted, a.encrypt("1", "alice", message))
        assertEquals(message, b.decrypt("1", "alice", encrypted))
        assertEquals(message, open("alice").decrypt("1", "alice", encrypted))
        assertEquals("Ответ", a.decrypt("2", "bob", b.encrypt("2", "bob", "Ответ")))
    }

    @Test fun messageMetadataAndBodyAreAuthenticated() {
        val a = open("alice")
        val b = open("bob")
        val encrypted = a.encrypt("1", "alice", "Hello")
        assertThrows(IllegalArgumentException::class.java) { a.encrypt("1", "bob", "fake") }
        assertThrows(IllegalArgumentException::class.java) { b.decrypt("1", "unknown", encrypted) }
        assertThrows(GeneralSecurityException::class.java) { b.decrypt("2", "alice", encrypted) }
        assertThrows(GeneralSecurityException::class.java) { b.decrypt("1", "bob", encrypted) }
        val changed = Base64.decode(encrypted)
        changed[12] = (changed[12].toInt() xor 1).toByte()
        assertThrows(GeneralSecurityException::class.java) { b.decrypt("1", "alice", Base64.encode(changed)) }
        assertThrows(IllegalArgumentException::class.java) { b.decrypt("1", "alice", encrypted + "\n") }
    }

    @Test fun wrongLocalKeyOrChangedPeerNeverOverwritesTheSession() {
        val replacement = keys.create("other", "session")
        assertNotEquals(alice, replacement)
        assertThrows(IllegalStateException::class.java) {
            keys.open("alice", "session", "alice", "bob", replacement, bob)
        }
        val original = open("alice")
        assertThrows(IllegalStateException::class.java) {
            keys.open("alice", "session", "alice", "bob", alice, replacement)
        }
        assertThrows(IllegalStateException::class.java) {
            keys.open("alice", "session", "alice", "other", alice, bob)
        }
        assertArrayEquals(original.fingerprint, open("alice").fingerprint)
    }

    @Test fun invalidFirstExchangeDoesNotPin() {
        val wrongCurve = KeyPairGenerator.getInstance("EC").run {
            initialize(ECGenParameterSpec("secp384r1"))
            Base64.encode(generateKeyPair().public.encoded)
        }
        assertThrows(GeneralSecurityException::class.java) {
            keys.open("alice", "session", "alice", "bob", alice, wrongCurve)
        }
        assertThrows(IllegalArgumentException::class.java) {
            keys.open("alice", "session", "alice", "bob", alice, alice)
        }
        assertArrayEquals(open("alice").fingerprint, open("bob").fingerprint)
    }

    @Test fun missingPrivateKeyIsNeverRegeneratedOnOpen() {
        val a = alice
        val b = bob
        assertThrows(FileNotFoundException::class.java) {
            SecretChatKeys(folder.newFolder()) { error("Must not generate a key") }
                .open("alice", "session", "alice", "bob", a, b)
        }
        val otherDevice = SecretChatKeys(folder.root) { KeyGenerator.getInstance("AES").generateKey() }
        assertThrows(GeneralSecurityException::class.java) {
            otherDevice.open("alice", "session", "alice", "bob", a, b)
        }
        assertEquals(a, keys.create("alice", "session"))
    }

    @Test fun newSessionHasIndependentKeysAndCannotReadPreviousMessages() {
        val a = open("alice")
        val nextAlice = keys.create("alice", "next")
        val nextBob = keys.create("bob", "next")
        assertNotEquals(alice, nextAlice)
        assertNotEquals(bob, nextBob)
        val next = keys.open("bob", "next", "alice", "bob", nextAlice, nextBob)
        assertFalse(a.fingerprint.contentEquals(next.fingerprint))
        val message = a.encrypt("1", "alice", "Hello")
        assertThrows(GeneralSecurityException::class.java) { next.decrypt("1", "alice", message) }
    }
}
