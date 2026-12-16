package com.example.ui

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.botapi.BotApiMoshi
import com.example.botapi.InlineKeyboardMarkup
import com.example.data.AppDatabase
import com.example.data.MessengerRepository
import com.example.data.WebSocketManager
import com.example.ui.botapi.KuoteXStarsBot
import com.example.ui.botapi.starsMessagePrefix
import com.example.ui.stars.StarsRequest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class StarsBotTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: MessengerRepository
    private val bot = KuoteXStarsBot()
    private val chat = Chat(bot.id, bot.name, isBot = true, isMuted = true, lastMessage = "")
    private val format = BotApiMoshi.moshi.adapter(InlineKeyboardMarkup::class.java)

    @Before fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = MessengerRepository(db.botDao(), db.userDao(), db.chatDao(), db.messageDao(), db.groupMemberDao(),
            db.draftDao(), db.contactDao(), db.paymentTransactionDao(), db.queuedMessageDao(),
            context.getSharedPreferences("stars_test", Context.MODE_PRIVATE), WebSocketManager(okhttp3.OkHttpClient()))
        runBlocking {
            repo.activateAccount(UserAccount("anna", "@anna", "Анна", ""))
            repo.insertChat(chat)
        }
    }

    @After fun close() = db.close()

    private suspend fun messages() = repo.getMessages(bot.id).first()
    private fun buttons(msg: Message) = format.fromJson(checkNotNull(msg.buttonsData))!!.inlineKeyboard.flatten()

    @Test fun selectsPackageInChatAndPreservesProviderRequestKeys(): Unit = runBlocking {
        bot.onMessageReceived("/start", chat, repo)
        val prompt = messages().single()
        assertTrue(prompt.id.startsWith(starsMessagePrefix("anna")))
        val callback = buttons(prompt).single { it.callbackData == "stars:pack:500" }
        assertTrue(callback.text.contains("849 ₽"))
        bot.onCallbackQuery(callback.callbackData!!, prompt.id, chat, repo)
        val offer = messages().single { it.id != prompt.id }
        assertTrue(offer.text.contains("500 звёзд"))
        val providers = buttons(offer).mapNotNull { it.callbackData }.filter { it.startsWith("stars:pay:") }
        assertEquals(setOf("stripe", "yookassa", "crypto", "kofi"), providers.map { it.split(':')[3] }.toSet())
        assertTrue(providers.all { it.matches(Regex("stars:pay:500:[a-z]+:[a-f0-9]{32}")) })
        assertEquals(4, providers.map { it.substringAfterLast(':') }.distinct().size)
        assertEquals(providers, buttons(repo.getDecryptedMessageById(offer.id)!!).mapNotNull { it.callbackData }
            .filter { it.startsWith("stars:pay:") })
        assertTrue(buttons(offer).all { it.url == null })
        assertEquals(bot.description, repo.getChatById(chat.id)?.lastMessage)
    }

    @Test fun aGiftDoesNotChangeRecipientWhenChangingPacks(): Unit = runBlocking {
        bot.open(repo, "anna", StarsRequest.Buy(100, "boris"))
        val first = messages().single()
        val choose = buttons(first).single { it.callbackData == "stars:all:boris" }
        bot.onCallbackQuery(choose.callbackData!!, first.id, chat, repo)
        val second = messages().single { it.id != first.id }
        val next = buttons(second).single { it.callbackData == "stars:pack:150:boris" }
        bot.onCallbackQuery(next.callbackData!!, second.id, chat, repo)
        val offer = messages().single { it.id != first.id && it.id != second.id }
        assertTrue(offer.text.contains("ID boris"))
        assertEquals(4, buttons(offer).count {
            it.callbackData?.startsWith("stars:pay:150:") == true && it.callbackData?.endsWith(":boris") == true
        })
        repo.activateAccount(UserAccount("max", "@max", "Макс", ""))
        bot.onCallbackQuery(choose.callbackData!!, first.id, chat, repo)
        assertEquals(3, messages().size)
    }

    @Test fun groupedNumbersAreNeverParsedAsJustTheirLastThreeDigits(): Unit = runBlocking {
        bot.onMessageReceived("2 500", chat, repo)
        val first = messages().single()
        assertEquals(4, buttons(first).count { it.callbackData?.startsWith("stars:pay:2500:") == true })
        bot.onMessageReceived("/buy 1\u00a0500", chat, repo)
        val second = messages().single { it.id != first.id }
        assertEquals(4, buttons(second).count { it.callbackData?.startsWith("stars:pay:1500:") == true })
        bot.onMessageReceived("50 500", chat, repo)
        val invalid = messages().single { it.id != first.id && it.id != second.id }
        assertFalse(buttons(invalid).any { it.callbackData?.startsWith("stars:pay:") == true })
    }

    @Test fun numericInputIsBoundedAndOtherChatsAreIgnored(): Unit = runBlocking {
        bot.onMessageReceived("101", chat.copy(id = "unrelated"), repo)
        assertTrue(messages().isEmpty())
        bot.onMessageReceived("101", chat, repo)
        val offer = messages().single()
        assertTrue(offer.text.contains("183,65 ₽"))
        bot.onMessageReceived("10001", chat, repo)
        val retry = messages().single { it.id != offer.id }
        assertFalse(buttons(retry).any { it.callbackData?.startsWith("stars:pay:") == true })
    }
}
