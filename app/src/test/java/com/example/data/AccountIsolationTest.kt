package com.example.data

import com.example.data.repository.chatsForAccount
import com.example.ui.Chat
import org.junit.Assert.assertEquals
import org.junit.Test

class AccountIsolationTest {
    private fun chat(id: String) = Chat(id = id, title = id, lastMessage = "")
    private val rows = listOf(
        chat("direct_alice_c"), chat("direct_c_bob"), chat("room").copy(isGroup = true),
        chat("news").copy(isChannel = true), chat("group_remote").copy(isGroup = true),
        chat("saved_messages")
    )

    @Test
    fun eachAccountSeesItsOwnConversations() {
        val alice = chatsForAccount(rows, "alice", setOf("room"), setOf("news"))
        val bob = chatsForAccount(rows, "bob", emptySet(), setOf("group_remote"))
        assertEquals(listOf("direct_alice_c", "room", "news", "saved_messages"), alice.map { it.id })
        assertEquals(listOf("direct_c_bob", "group_remote", "saved_messages"), bob.map { it.id })
    }

    @Test
    fun staleRemoteMembershipDoesNotGrantAccess() {
        val remaining = chatsForAccount(rows, "bob", setOf("group_remote"), emptySet())
        assertEquals(listOf("direct_c_bob", "saved_messages"), remaining.map { it.id })
    }
}
