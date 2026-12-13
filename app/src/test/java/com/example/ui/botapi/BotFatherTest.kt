package com.example.ui.botapi

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.data.AppDatabase
import com.example.data.BotConverters
import com.example.data.CustomBotEntity
import com.example.data.MessengerRepository
import com.example.data.MiniAppLink
import com.example.data.NetworkModule
import com.example.data.WebSocketManager
import com.example.miniapp.MiniAppInitDataBuilder
import com.example.ui.Chat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class BotFatherTest {

    private lateinit var database: AppDatabase
    private lateinit var repository: MessengerRepository
    private lateinit var botFather: BotFather
    private lateinit var botFatherChat: Chat
    private val createdBotIds = mutableListOf<String>()

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        val sharedPrefs = context.getSharedPreferences("botfather_test_prefs", Context.MODE_PRIVATE)
        val okHttpClient = okhttp3.OkHttpClient()
        val webSocketManager = WebSocketManager(okHttpClient)

        repository = MessengerRepository(
            botDao = database.botDao(),
            userDao = database.userDao(),
            chatDao = database.chatDao(),
            messageDao = database.messageDao(),
            groupMemberDao = database.groupMemberDao(),
            draftDao = database.draftDao(),
            contactDao = database.contactDao(),
            paymentTransactionDao = database.paymentTransactionDao(),
            queuedMessageDao = database.queuedMessageDao(),
            sharedPrefs = sharedPrefs,
            webSocketManager = webSocketManager
        )

        botFather = BotFather()
        botFatherChat = Chat(id = "botfather", title = "BotFather", isBot = true, lastMessage = "")
        runBlocking {
            repository.insertChat(botFatherChat)
        }
    }

    @After
    fun tearDown() {
        createdBotIds.forEach { BotRegistry.unregisterCustomBot(it) }
        createdBotIds.clear()
        database.close()
    }

    private suspend fun createSampleBot(
        name: String = "KuoteX Helper",
        username: String = "kuotex_unit_test_bot"
    ): CustomBot {
        createdBotIds.add(username)
        botFather.onMessageReceived("/newbot", botFatherChat, repository)
        botFather.onMessageReceived(name, botFatherChat, repository)
        botFather.onMessageReceived(username, botFatherChat, repository)
        return BotRegistry.getBot(username) as CustomBot
    }

    @Test
    fun newBot_validatesUsernameAndIssuesTelegramToken(): Unit = runBlocking {
        botFather.onMessageReceived("/newbot", botFatherChat, repository)
        botFather.onMessageReceived("Weather Assistant", botFatherChat, repository)
        // Invalid username (does not end with 'bot')
        botFather.onMessageReceived("invalid_username", botFatherChat, repository)
        assertNull(BotRegistry.getBot("invalid_username"))

        val validUsername = "kuotex_weather_test_bot"
        createdBotIds.add(validUsername)
        botFather.onMessageReceived("@$validUsername", botFatherChat, repository)

        val created = BotRegistry.getBot(validUsername) as? CustomBot
        assertNotNull(created)
        assertEquals("Weather Assistant", created!!.name)
        assertTrue(created.numericId > 0L)
        assertNotNull(created.oauthToken)
        assertTrue(
            "Token should follow <numericId>:<35_char> format",
            created.oauthToken!!.matches(Regex("^${created.numericId}:[A-Za-z0-9_-]{20,}$"))
        )
        assertNotNull(BotRegistry.getBot(validUsername.uppercase()))

        // Duplicate username rejected
        botFather.onMessageReceived("/newbot", botFatherChat, repository)
        botFather.onMessageReceived("Duplicate Bot", botFatherChat, repository)
        botFather.onMessageReceived(validUsername, botFatherChat, repository)
        val msgs = repository.getMessages("botfather").first()
        assertTrue(msgs.any { it.text.contains("already taken", ignoreCase = true) })
        botFather.onMessageReceived("/cancel", botFatherChat, repository)
    }

    @Test
    fun cancel_resetsPendingDialogState(): Unit = runBlocking {
        botFather.onMessageReceived("/newbot", botFatherChat, repository)
        botFather.onMessageReceived("Temp Name", botFatherChat, repository)
        botFather.onMessageReceived("/cancel", botFatherChat, repository)

        botFather.onMessageReceived("never_created_cancel_bot", botFatherChat, repository)
        assertNull(BotRegistry.getBot("never_created_cancel_bot"))

        val msgs = repository.getMessages("botfather").first()
        assertTrue(msgs.any { it.text.contains("cancelled", ignoreCase = true) })
    }

    @Test
    fun empty_clearsAboutDescriptionCommandsAndPrivacyPolicy(): Unit = runBlocking {
        val bot = createSampleBot(username = "kuotex_empty_test_bot")

        botFather.onCallbackQuery("bf:edit_about:${bot.id}", "m1", botFatherChat, repository)
        botFather.onMessageReceived("Short about text", botFatherChat, repository)
        assertEquals("Short about text", bot.about)

        botFather.onCallbackQuery("bf:edit_about:${bot.id}", "m1", botFatherChat, repository)
        botFather.onMessageReceived("/empty", botFatherChat, repository)
        assertEquals("", bot.about)

        botFather.onCallbackQuery("bf:edit_desc:${bot.id}", "m1", botFatherChat, repository)
        botFather.onMessageReceived("Full bot description", botFatherChat, repository)
        assertEquals("Full bot description", bot.description)

        botFather.onCallbackQuery("bf:edit_desc:${bot.id}", "m1", botFatherChat, repository)
        botFather.onMessageReceived("/empty", botFatherChat, repository)
        assertEquals("", bot.description)

        botFather.onCallbackQuery("bf:edit_cmds:${bot.id}", "m1", botFatherChat, repository)
        botFather.onMessageReceived("start - Start bot\nhelp - Show help", botFatherChat, repository)
        assertEquals(2, bot.customCommands.size)

        botFather.onCallbackQuery("bf:edit_cmds:${bot.id}", "m1", botFatherChat, repository)
        botFather.onMessageReceived("/empty", botFatherChat, repository)
        assertTrue(bot.customCommands.isEmpty())

        botFather.onCallbackQuery("bf:edit_privacy_policy:${bot.id}", "m1", botFatherChat, repository)
        botFather.onMessageReceived("https://kuotex.example/privacy", botFatherChat, repository)
        assertEquals("https://kuotex.example/privacy", bot.privacyPolicyUrl)

        botFather.onCallbackQuery("bf:edit_privacy_policy:${bot.id}", "m1", botFatherChat, repository)
        botFather.onMessageReceived("/empty", botFatherChat, repository)
        assertNull(bot.privacyPolicyUrl)
    }

    @Test
    fun botSettings_inlineGroupsPrivacyDomainAndMenuButtonWork(): Unit = runBlocking {
        val bot = createSampleBot(username = "kuotex_settings_test_bot")

        assertFalse(bot.isInlineEnabled)
        botFather.onCallbackQuery("bf:toggle_inline:${bot.id}", "m1", botFatherChat, repository)
        assertTrue(bot.isInlineEnabled)

        botFather.onCallbackQuery("bf:edit_inline_ph:${bot.id}", "m1", botFatherChat, repository)
        botFather.onMessageReceived("Search GIFs...", botFatherChat, repository)
        assertEquals("Search GIFs...", bot.inlinePlaceholder)

        assertTrue(bot.allowGroups)
        botFather.onCallbackQuery("bf:toggle_groups:${bot.id}", "m1", botFatherChat, repository)
        assertFalse(bot.allowGroups)

        assertTrue(bot.privacyModeEnabled)
        botFather.onCallbackQuery("bf:toggle_privacy:${bot.id}", "m1", botFatherChat, repository)
        assertFalse(bot.privacyModeEnabled)

        botFather.onCallbackQuery("bf:set_domain:${bot.id}", "m1", botFatherChat, repository)
        botFather.onMessageReceived("https://app.kuotex.io/login", botFatherChat, repository)
        assertEquals("app.kuotex.io", bot.domain)

        botFather.onCallbackQuery("bf:set_menu:${bot.id}", "m1", botFatherChat, repository)
        botFather.onMessageReceived("https://app.kuotex.io/webapp", botFatherChat, repository)
        botFather.onMessageReceived("Open Studio", botFatherChat, repository)
        assertEquals("https://app.kuotex.io/webapp", bot.menuButtonUrl)
        assertEquals("Open Studio", bot.menuButtonText)

        botFather.onCallbackQuery("bf:menu_reset:${bot.id}", "m1", botFatherChat, repository)
        assertNull(bot.menuButtonUrl)
        assertNull(bot.menuButtonText)
    }

    @Test
    fun webAppsAndGames_flowsCreateAndDeleteProperly(): Unit = runBlocking {
        val bot = createSampleBot(username = "kuotex_apps_games_bot")

        // /newapp
        botFather.onMessageReceived("/newapp", botFatherChat, repository)
        botFather.onCallbackQuery("bf:cmd:/newapp:${bot.id}", "m1", botFatherChat, repository)
        botFather.onMessageReceived("https://kuotex.io/shop", botFatherChat, repository)
        botFather.onMessageReceived("KuoteX Shop", botFatherChat, repository)
        botFather.onMessageReceived("Mini app store inside chat", botFatherChat, repository)
        botFather.onMessageReceived("/empty", botFatherChat, repository)
        botFather.onMessageReceived("shop_app", botFatherChat, repository)

        assertEquals(1, bot.webApps.size)
        assertEquals("shop_app", bot.webApps.first().shortName)
        assertEquals("https://kuotex.io/shop", bot.miniAppUrl)

        botFather.onCallbackQuery("bf:app_del:${bot.id}:shop_app", "m1", botFatherChat, repository)
        assertTrue(bot.webApps.isEmpty())

        // /newgame
        botFather.onMessageReceived("/newgame", botFatherChat, repository)
        botFather.onCallbackQuery("bf:cmd:/newgame:${bot.id}", "m1", botFatherChat, repository)
        botFather.onMessageReceived("Space Dash", botFatherChat, repository)
        botFather.onMessageReceived("Fast arcade HTML5 game", botFatherChat, repository)
        botFather.onMessageReceived("/empty", botFatherChat, repository)
        botFather.onMessageReceived("space_dash", botFatherChat, repository)

        assertEquals(1, bot.games.size)
        assertEquals("space_dash", bot.games.first().shortName)

        botFather.onCallbackQuery("bf:game_del:${bot.id}:space_dash", "m1", botFatherChat, repository)
        assertTrue(bot.games.isEmpty())
    }

    @Test
    fun miniAppMenuButton_normalizesVkUrlAndResolvesStartLink(): Unit = runBlocking {
        val bot = createSampleBot(username = "kuotex_vk_test_bot")

        botFather.onCallbackQuery("bf:set_menu:${bot.id}", "m1", botFatherChat, repository)
        botFather.onMessageReceived("m.vk.com/login", botFatherChat, repository)
        botFather.onMessageReceived("Открыть ВК", botFatherChat, repository)

        val savedUrl = "https://m.vk.com/login"
        assertEquals(savedUrl, bot.miniAppMenuButtonForChat()?.url)
        assertEquals(savedUrl, bot.primaryMiniAppForProfile())
        assertTrue(bot.readMiniAppConfig().sameOriginRestriction)

        val link = MiniAppLink.parse("https://kuotex.me/${bot.id}?startapp=continue%2Bbrowser")
        val target = requireNotNull(link?.resolve(bot))
        assertEquals("$savedUrl?startapp=continue%2Bbrowser", target.url)
        assertEquals("continue+browser", MiniAppInitDataBuilder.extractStartParam(target.url))
        assertNull(target.directLinkId)
    }

    @Test
    fun newMiniApp_preservesAiStudioQueryAndHashRouteInDirectLink(): Unit = runBlocking {
        val bot = createSampleBot(username = "kuotex_ai_studio_test_bot")
        val page = "https://aistudio.google.com/apps/drive/app-demo"
        val query = "showAssistant=true&name=Demo%20App"
        val fragment = "/workspace%2Fdemo?tab=build%26preview"
        val appUrl = "$page?$query#$fragment"

        botFather.onMessageReceived("/newapp", botFatherChat, repository)
        botFather.onCallbackQuery("bf:cmd:/newapp:${bot.id}", "m1", botFatherChat, repository)
        botFather.onMessageReceived(appUrl, botFatherChat, repository)
        botFather.onMessageReceived("AI Studio", botFatherChat, repository)
        botFather.onMessageReceived("/empty", botFatherChat, repository)
        botFather.onMessageReceived("/empty", botFatherChat, repository)
        botFather.onMessageReceived("ai_studio", botFatherChat, repository)

        assertEquals(appUrl, bot.webApps.single().url)
        val directLink = bot.readMiniAppConfig().directLinks.single()
        val link = MiniAppLink.parse("${directLink.shareUrl(bot.id)}?startapp=draft%2Fone%2Btwo")
        val target = requireNotNull(link?.resolve(bot))
        assertEquals(directLink.id, target.directLinkId)
        assertEquals("$page?$query&startapp=draft%2Fone%2Btwo#$fragment", target.url)
        assertEquals("draft/one+two", MiniAppInitDataBuilder.extractStartParam(target.url))
    }

    @Test
    fun transferAndDelete_requireConfirmationAndUpdateRegistry(): Unit = runBlocking {
        val bot = createSampleBot(username = "kuotex_lifecycle_bot")

        botFather.onCallbackQuery("bf:transfer:${bot.id}", "m1", botFatherChat, repository)
        botFather.onMessageReceived("@new_owner_dev", botFatherChat, repository)
        assertNull(bot.ownerUsername)
        botFather.onCallbackQuery("bf:transfer_confirm:${bot.id}:new_owner_dev", "m1", botFatherChat, repository)
        assertEquals("@new_owner_dev", bot.ownerUsername)

        botFather.onCallbackQuery("bf:delete:${bot.id}", "m1", botFatherChat, repository)
        assertNotNull(BotRegistry.getBot(bot.id))
        botFather.onCallbackQuery("bf:delete_confirm:${bot.id}", "m1", botFatherChat, repository)
        assertNull(BotRegistry.getBot(bot.id))
        createdBotIds.remove(bot.id)
        Unit
    }

    @Test
    fun customBotEntity_roundTripPreservesAllExtendedFields() {
        val original = CustomBot(
            id = "kuotex_roundtrip_bot",
            name = "RoundTrip Bot",
            description = "Desc",
            category = "Custom",
            longDescription = "Long Desc",
            oauthToken = "1234567890:AAF1234567890abcdefghijklmnopqrstuv",
            numericId = 1234567890L,
            privacyPolicyUrl = "https://kuotex.io/privacy",
            isInlineEnabled = true,
            inlinePlaceholder = "Type query...",
            isInlineGeoEnabled = true,
            inlineFeedbackPercent = 10,
            allowGroups = false,
            privacyModeEnabled = false,
            businessModeEnabled = true,
            menuButtonText = "Open App",
            menuButtonUrl = "https://kuotex.io/app",
            ownerUsername = "@alice_dev",
            monthlyActiveUsers = 420
        ).apply {
            webApps.add(BotWebApp("dash", "Dashboard", "Analytics", "https://kuotex.io/dash"))
            games.add(BotGameItem(
                shortName = "tetris",
                title = "Tetris",
                description = "Classic puzzle",
                coverMediaUri = "https://kuotex.io/tetris.gif",
                gameUrl = "https://kuotex.io/tetris",
                createdAt = 123L
            ))
        }

        val restored = CustomBotEntity.fromCustomBot(original).toCustomBot()

        assertEquals(original.id, restored.id)
        assertEquals(original.numericId, restored.numericId)
        assertEquals(original.privacyPolicyUrl, restored.privacyPolicyUrl)
        assertEquals(original.isInlineEnabled, restored.isInlineEnabled)
        assertEquals(original.inlinePlaceholder, restored.inlinePlaceholder)
        assertEquals(original.isInlineGeoEnabled, restored.isInlineGeoEnabled)
        assertEquals(original.inlineFeedbackPercent, restored.inlineFeedbackPercent)
        assertEquals(original.allowGroups, restored.allowGroups)
        assertEquals(original.privacyModeEnabled, restored.privacyModeEnabled)
        assertEquals(original.businessModeEnabled, restored.businessModeEnabled)
        assertEquals(original.menuButtonText, restored.menuButtonText)
        assertEquals(original.menuButtonUrl, restored.menuButtonUrl)
        assertEquals(original.ownerUsername, restored.ownerUsername)
        assertEquals(original.monthlyActiveUsers, restored.monthlyActiveUsers)
        assertEquals(1, restored.webApps.size)
        assertEquals("dash", restored.webApps.first().shortName)
        assertEquals(1, restored.games.size)
        assertEquals(original.games.single(), restored.games.single())
    }

    @Test
    fun botGameConverter_readsLegacyPhotoUrlAndPreservesGameUrl() {
        val converter = BotConverters()
        val legacy = converter.toBotGameList(
            """[{"shortName":"space_dash","title":"Space Dash","photoUrl":"https://kuotex.io/cover.gif","createdAt":123}]"""
        ).single()

        assertEquals("https://kuotex.io/cover.gif", legacy.coverMediaUri)
        assertEquals("", legacy.gameUrl)
        assertEquals(123L, legacy.createdAt)

        val configured = legacy.copy(gameUrl = "https://kuotex.io/space-dash")
        val serialized = converter.fromBotGameList(mutableListOf(configured))
        assertEquals(configured, converter.toBotGameList(serialized).single())
    }
}
