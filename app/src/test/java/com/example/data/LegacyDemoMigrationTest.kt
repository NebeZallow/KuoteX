package com.example.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.ui.Chat
import com.example.ui.Contact
import com.example.ui.Draft
import com.example.ui.GroupMember
import com.example.ui.Message
import com.example.ui.UserAccount
import com.example.ui.botapi.CustomBot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class LegacyDemoMigrationTest {
    private lateinit var database: AppDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun cleanRemovesDemoDataAndLeavesRealConversationsIntactOnEveryRun() = runBlocking {
        val owner = UserAccount("owner", "@owner", "Owner", "", isActive = true)
        val friend = Contact("friend", "Friend", "+15550104242")
        database.userDao().insertAccount(owner)
        database.contactDao().insertContact(friend)
        database.userDao().insertAccount(
            UserAccount("123456789", "@neo_hacker", "Neo", "https://i.pravatar.cc/150?img=11",
                is2FAEnabled = true, phoneNumber = "+7 (922) 669-26-82")
        )
        database.userDao().insertAccount(
            UserAccount("u11", "@alice_dev", "Alice Hacker", "https://i.pravatar.cc/150?img=47",
                phoneNumber = "+1 (555) 011-22-33")
        )
        database.contactDao().insertContact(Contact("u11", "Alice Hacker", "+15550112233"))

        val demos = listOf(
            Chat("c1", "KuoteX Coders", isGroup = true, lastMessage = "Let's build in Compose! 🔥"),
            Chat("g1", "OpenAI Developers", isGroup = true, lastMessage = "Discussing LLM integration and prompt tuning"),
            Chat("c2", "Cyberpunk Daily", isChannel = true, lastMessage = "Cyberpunk news, tech aesthetics & lifestyle"),
            Chat("echo_bot", "Echo Bot", isBot = true, lastMessage = "Test message delivery and latency"),
            Chat("b4", "EchoBot", isBot = true, lastMessage = "Hello"),
            Chat("shop_bot", "Shop Bot", isBot = true, lastMessage = "Digital goods, stickers and Stars payment"),
            Chat("shopbot", "Shop Bot", isBot = true, lastMessage = "Welcome to the shop!")
        )
        val real = listOf(
            Chat("team", "KuoteX Coders", isGroup = true, lastMessage = "Release today"),
            Chat("friend", "Friend", lastMessage = "See you soon", isPinned = true),
            Chat("custom_bot", "Shop Bot", isBot = true, lastMessage = "Order confirmed")
        )
        (demos + real).forEach { insertConversation(it) }
        database.groupMemberDao().insertGroupMember(GroupMember("c2", "u11", "Alice Hacker"))
        database.groupMemberDao().insertGroupMember(GroupMember("c2", "shop_bot", "Shop Bot", role = "bot"))

        repeat(2) {
            SecureDatabaseHelper.MIGRATION_32_33.migrate(database.openHelper.writableDatabase)

            assertEquals(listOf(owner), database.userDao().getAllAccounts().first())
            assertEquals(owner, database.userDao().getActiveAccount().first())
            assertEquals(listOf(friend), database.contactDao().getAllContacts().first())
            assertOnlyConversations(real)
        }
    }

    @Test
    fun cleanPreservesRealAccountsContactsAndConversationsReusingDemoIds() = runBlocking {
        val owner = UserAccount("123456789", "@other_owner", "Owner", "", isActive = true)
        val colleague = UserAccount("u11", "@other_colleague", "Colleague", "")
        val contact = Contact("u11", "Colleague", "+15550102468")
        database.userDao().insertAccount(owner)
        database.userDao().insertAccount(colleague)
        database.contactDao().insertContact(contact)
        val real = listOf(
            Chat("c1", "Family", isGroup = true, lastMessage = "Dinner"),
            Chat("g1", "Team", isGroup = true, lastMessage = "Standup"),
            Chat("c2", "Community news", isChannel = true, lastMessage = "Event"),
            Chat("shop_bot", "Local bakery", isBot = true, lastMessage = "Ready"),
            Chat("echo_bot", "Voice notes", isBot = true, lastMessage = "Saved")
        )
        real.forEach { insertConversation(it) }

        LegacyDemoData.clean(database.openHelper.writableDatabase)

        assertEquals(setOf(owner, colleague), database.userDao().getAllAccounts().first().toSet())
        assertEquals(listOf(contact), database.contactDao().getAllContacts().first())
        assertOnlyConversations(real)
    }

    @Test
    fun cleanKeepsRegisteredCustomBotAndUsedServiceBotButRemovesEmptyPlaceholder() = runBlocking {
        val shop = CustomBot("shopbot", "Shop Bot", "", "Custom", "")
        database.botDao().insertCustomBot(CustomBotEntity.fromCustomBot(shop))
        val real = listOf(
            Chat(shop.id, shop.name, isBot = true, lastMessage = "Custom order"),
            Chat("botfather", "BotFather", isBot = true, lastMessage = "Bot created")
        )
        real.forEach { insertConversation(it) }
        database.chatDao().insertChat(
            Chat("weather_bot", "Weather Bot", isBot = true, lastMessage = "Weather forecast")
        )

        LegacyDemoData.clean(database.openHelper.writableDatabase)

        assertEquals(shop.name, database.botDao().getCustomBotById(shop.id)?.name)
        assertOnlyConversations(real)
    }

    private suspend fun insertConversation(chat: Chat) {
        database.chatDao().insertChat(chat)
        database.messageDao().insertMessage(message(chat))
        database.queuedMessageDao().insertQueuedMessage(pending(chat))
        database.draftDao().insertDraft(draft(chat))
        if (chat.isGroup || chat.isChannel) {
            database.groupMemberDao().insertGroupMember(member(chat))
        }
    }

    private suspend fun assertOnlyConversations(expected: List<Chat>) {
        assertEquals(expected.toSet(), database.chatDao().getAllChats().first().toSet())
        assertEquals(expected.size, database.messageDao().getTotalCachedMessageCount())
        expected.forEach { chat ->
            val message = message(chat)
            assertEquals(message, database.messageDao().getMessageById(message.id))
        }
        assertEquals(expected.map(::pending).toSet(), database.queuedMessageDao().getPendingQueueList().toSet())
        assertEquals(expected.map(::draft).toSet(), database.draftDao().getAllDrafts().first().toSet())
        val members = expected.filter { it.isGroup || it.isChannel }.map(::member)
        assertEquals(members.toSet(), database.groupMemberDao().getAllGroupMembers().first().toSet())
    }

    private fun message(chat: Chat) =
        Message("msg-${chat.id}", chat.id, "friend", chat.lastMessage, timestamp = 1L)

    private fun pending(chat: Chat) =
        QueuedMessage("pending-${chat.id}", chat.id, "owner", "Unsent reply", createdAt = 2L)

    private fun draft(chat: Chat) = Draft(chat.id, "Draft in ${chat.title}")

    private fun member(chat: Chat) = GroupMember(chat.id, "friend", "Friend", joinedAt = 3L)
}
