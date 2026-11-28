package com.example.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlinx.coroutines.test.runTest
import java.util.concurrent.ConcurrentHashMap

/**
 * Round-trip tests for the Sender Keys group encryption layer ([GroupSessionManager]).
 *
 * The distribution transport is replaced by an in-memory fake "server" so the tests exercise
 * the full publish -> fetch -> process -> decrypt pipeline without Firebase. Each manager gets
 * its own [PersistentSignalProtocolStore] (in-memory) to emulate separate devices.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GroupSessionManagerTest {

    /** Emulates the Firestore `chats/{chatId}/sender_keys/{userId}` distribution collection. */
    private class FakeDistributionServer {
        val published = ConcurrentHashMap<String, String>()
    }

    private fun newManager(server: FakeDistributionServer): GroupSessionManager =
        GroupSessionManager(
            store = PersistentSignalProtocolStore(),
            context = null, // in-memory session bookkeeping per manager instance
            firestoreProvider = { null },
            distributionPublisher = { groupId, senderId, distributionId, distributionB64 ->
                server.published["$groupId|$senderId|$distributionId"] = distributionB64
            },
            distributionFetcher = { groupId, senderId, distributionId ->
                server.published["$groupId|$senderId|$distributionId"]
            }
        )

    @Test
    fun `group messages round trip between two members with distribution exchange`() = runTest {
        val server = FakeDistributionServer()
        val alice = newManager(server)
        val bob = newManager(server)

        val wire = alice.encryptGroupMessage("group_1", "alice_uid", "Привет из защищённой группы")
        assertTrue(wire.startsWith(GroupSessionManager.WIRE_PREFIX))
        assertTrue(!wire.contains("Привет"))

        val plain = bob.decryptGroupMessage("group_1", "alice_uid", wire)
        assertEquals("Привет из защищённой группы", plain)
    }

    @Test
    fun `members reply inside their own sender key sessions`() = runTest {
        val server = FakeDistributionServer()
        val alice = newManager(server)
        val bob = newManager(server)

        val aliceWire = alice.encryptGroupMessage("group_1", "alice_uid", "первое")
        assertEquals("первое", bob.decryptGroupMessage("group_1", "alice_uid", aliceWire))

        val bobWire = bob.encryptGroupMessage("group_1", "bob_uid", "второе")
        assertEquals("второе", alice.decryptGroupMessage("group_1", "bob_uid", bobWire))
    }

    @Test
    fun `sender distribution is republished only once per session`() = runTest {
        val server = FakeDistributionServer()
        val alice = newManager(server)

        alice.encryptGroupMessage("group_1", "alice_uid", "msg1")
        alice.encryptGroupMessage("group_1", "alice_uid", "msg2")
        alice.encryptGroupMessage("group_1", "alice_uid", "msg3")

        assertEquals(1, server.published.size)
    }

    @Test
    fun `attachment reference strings round trip through the group session`() = runTest {
        val server = FakeDistributionServer()
        val alice = newManager(server)
        val bob = newManager(server)

        val mediaUrl = "https://firebasestorage.googleapis.com/v0/b/app.appspot.com/o/media%2Fphoto.jpg?alt=media&token=abc123"
        val wire = alice.encryptGroupMessage("group_1", "alice_uid", mediaUrl)

        assertEquals(mediaUrl, bob.decryptGroupMessage("group_1", "alice_uid", wire))
    }

    @Test
    fun `receiver with unavailable distribution fails closed`() = runTest {
        val server = FakeDistributionServer()
        val alice = newManager(server)
        val bob = GroupSessionManager(
            store = PersistentSignalProtocolStore(),
            context = null,
            firestoreProvider = { null },
            distributionPublisher = null,
            distributionFetcher = { _, _, _ -> null } // distribution document unavailable
        )

        val wire = alice.encryptGroupMessage("group_1", "alice_uid", "secret")
        assertEquals(
            SignalProtocolManager.DECRYPTION_FAILED,
            bob.decryptGroupMessage("group_1", "alice_uid", wire)
        )
    }

    @Test
    fun `sender decrypts own envelope after own state is present`() = runTest {
        val server = FakeDistributionServer()
        val alice = newManager(server)

        val wire = alice.encryptGroupMessage("group_1", "alice_uid", "echo me")
        // Own messages resolve through the local sending state (no fetch required).
        assertEquals("echo me", alice.decryptGroupMessage("group_1", "alice_uid", wire))
    }

    @Test
    fun `sender state loss rotates distribution id`() = runTest {
        val server = FakeDistributionServer()
        val aliceFirstDevice = newManager(server)
        val bob = newManager(server)

        val firstWire = aliceFirstDevice.encryptGroupMessage("group_1", "alice_uid", "before reinstall")
        assertEquals("before reinstall", bob.decryptGroupMessage("group_1", "alice_uid", firstWire))

        // Simulates reinstall: fresh local state, same server.
        val aliceAfterReinstall = newManager(server)
        val secondWire = aliceAfterReinstall.encryptGroupMessage("group_1", "alice_uid", "after reinstall")
        val firstDistId = firstWire.removePrefix(GroupSessionManager.WIRE_PREFIX).substringBefore(':')
        val secondDistId = secondWire.removePrefix(GroupSessionManager.WIRE_PREFIX).substringBefore(':')
        assertNotEquals(firstDistId, secondDistId)

        // The old distribution document is replaced server-side, but the receiver already
        // processed the previous distribution and can still decrypt the fresh message.
        assertEquals("after reinstall", bob.decryptGroupMessage("group_1", "alice_uid", secondWire))
    }
}
