package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.inspector.WindowInspector
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.ui.botapi.*
import com.example.ui.navigation.AppDestinations
import com.example.ui.stars.*
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w390dp-h844dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StarsWalletTest {
    @get:Rule val compose = createComposeRule()
    private val catalog get() = StarsCatalog.get(RuntimeEnvironment.getApplication())
    private val orderId = "b3".repeat(16)
    private val timestamp = 1797408000000L
    private val credit = StarsOperation("stars_$orderId", "Пополнение баланса", 500, timestamp, "ЮKassa", "849 ₽")
    private val debit = StarsOperation("purchase_123", "Покупка подарка", -150, timestamp - 43200000, "KuoteX")
    private val wallet = StarsWallet(balance = 350, history = listOf(credit, debit), ready = true)

    // Robolectric and the Compose 1.7 lazy prefetch scheduler have different clock origins.
    private val frameInterval = Class.forName("androidx.compose.foundation.lazy.layout.AndroidPrefetchScheduler")
        .getDeclaredField("frameIntervalNs").apply { isAccessible = true }
    private val previous = frameInterval.getLong(null)
    @Before fun setup() { frameInterval.setLong(null, Long.MAX_VALUE / 2) }
    @After fun restore() { frameInterval.setLong(null, previous) }

    private fun shot(name: String) {
        val target = System.getenv("KUOTEX_STARS_SCREENSHOT") ?: return
        val bitmap = compose.runOnIdle {
            val views = WindowInspector.getGlobalWindowViews().filter { it.width > 0 && it.height > 0 }
            val view = views.last()
            Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also {
                val canvas = Canvas(it)
                views.forEach { root -> root.draw(canvas) }
            }
        }
        File(File(target).parentFile, "stars-$name.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun walletAndChatAcceptOnlyWholeQuantities() {
        for (value in listOf("1 000", "1\u00a0000", "1\u202f000", "1000")) {
            assertEquals(1000, parseStarQuantity(value))
        }
        for (value in listOf("1 05", "-100", "abc 500", "11 000", "500.01", "500,5", "1 000 000", "")) {
            assertNull(parseStarQuantity(value))
        }
    }

    @Test fun unavailableServerNeverSpendsCachedStars(): Unit = kotlinx.coroutines.runBlocking {
        val user = "offline_stars_test"
        val context = RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences("kuotex_stars_balance_prefs", 0)
        prefs.edit().putLong("stars_balance_$user", 850L).commit()
        val manager = com.example.data.ecosystem.KuoteXEcosystemFirestoreManager
        manager.initLocalBalanceCache(context)
        manager.ensureUserStateLoaded(user)
        try {
            assertEquals(850L, manager.currentUserState.value?.balance)
            assertTrue(manager.processSuggestedPostEscrow(user, "channel", 100L, "test").isFailure)
            assertEquals(850L, manager.currentUserState.value?.balance)
            assertEquals(850L, prefs.getLong("stars_balance_$user", 0L))
        } finally {
            prefs.edit().remove("stars_balance_$user").commit()
            manager.watchVipProfile(null)
        }
    }

    @Test fun settingsAndBotAreRegistered() {
        val item = SettingsRegistry.items.single { it.id == "stars" }
        assertEquals("Звёзды", item.title)
        assertEquals(AppDestinations.BUY_STARS, item.routeAction)
        val bot = BotRegistry.getBot("@KUOTEX_STARS_BOT")
        assertTrue(bot is KuoteXStarsBot)
        assertTrue(BotRegistry.getBot("kuotex_vip_bot") is KuoteXVipBot)
        assertNotEquals(starsMessagePrefix("anna"), starsMessagePrefix("boris"))
        assertEquals(setOf("yookassa", "stripe", "kofi", "crypto"), vipProviders.keys)
    }

    @Test fun rublesAndCustomAmountsMatchTheServer() {
        assertEquals(12, catalog.packages.size)
        assertEquals("181,99 ₽", catalog.price(100))
        assertEquals("183,65 ₽", catalog.price(101))
        assertEquals("849 ₽", catalog.price(500))
        assertEquals("16\u00A0599 ₽", catalog.price(10000))
        assertThrows(IllegalArgumentException::class.java) { catalog.price(49) }
        assertThrows(IllegalArgumentException::class.java) { catalog.price(10001) }
        assertEquals("111 звёзд", starLabel(111))
        assertEquals("121 звезда", starLabel(121))
        assertEquals("122 звезды", starLabel(122))
    }

    @Test fun selectedPackageTravelsToBotWithoutCreditingBalance() {
        var request: StarsRequest? = null
        compose.setContent { MaterialTheme { StarsContent(wallet, catalog) { request = it } } }
        compose.onNodeWithText("Звёзды").assertIsDisplayed()
        compose.onNodeWithText("350").assertIsDisplayed()
        shot("wallet")
        compose.onNodeWithText("Купить звёзды").performClick()
        compose.onNodeWithTag("stars-pack-500").assertIsDisplayed()
        shot("packs")
        compose.onNodeWithText("Все варианты").performScrollTo().performClick()
        compose.onNodeWithTag("stars-pack-750").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("stars-pack-500").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(StarsRequest.Buy(500), request) }
        compose.onNodeWithText("350").assertIsDisplayed()
        compose.onNodeWithText("KuoteX Stars Bot").performClick()
        compose.runOnIdle { assertEquals(StarsRequest.Choose, request) }
    }

    @Test fun customAmountHasLimitsAndAQuote() {
        var request: StarsRequest? = null
        compose.setContent { MaterialTheme { StarsContent(wallet, catalog) { request = it } } }
        compose.onNodeWithText("Купить звёзды").performClick()
        compose.onNodeWithText("Своё количество").performScrollTo().performClick()
        compose.onNodeWithTag("stars-custom").performTextReplacement("49")
        compose.onNodeWithText("Введите количество").assertIsNotEnabled()
        compose.onNodeWithTag("stars-custom").performTextReplacement("10001")
        compose.onNodeWithText("Введите количество").assertIsNotEnabled()
        compose.onNodeWithTag("stars-custom").performTextReplacement("101")
        compose.onNodeWithText("Перейти в бот  ·  183,65 ₽").performClick()
        compose.runOnIdle { assertEquals(StarsRequest.Buy(101), request) }
    }

    @Test fun giftsKeepTheChosenRecipient() {
        var request: StarsRequest? = null
        compose.setContent { MaterialTheme {
            StarsContent(wallet, catalog, listOf(Contact("boris", "Борис", null))) { request = it }
        } }
        compose.onNodeWithText("Подарить звёзды").performClick()
        compose.onNodeWithText("Борис").performClick()
        compose.onNodeWithText("Получатель · Борис", substring = true).assertExists()
        compose.onNodeWithTag("stars-pack-250").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(StarsRequest.Buy(250, "boris"), request) }
    }

    @Test fun pendingInvoicesCanBeReopenedAfterACheckoutIsInterrupted() {
        var request: StarsRequest? = null
        val state = mutableStateOf(wallet.copy(invoices = listOf(StarInvoice(orderId, 100, "crypto", "181,99 ₽", null, timestamp))))
        compose.setContent { MaterialTheme { StarsContent(state.value, catalog) { request = it } } }
        compose.onNodeWithText("Проверить").performClick()
        compose.runOnIdle {
            assertEquals(StarsRequest.Check(orderId), request)
            state.value = wallet.copy(balance = 450)
        }
        compose.onNodeWithText("Проверить").assertDoesNotExist()
        compose.onNodeWithText("450").assertIsDisplayed()
    }

    @Test fun historyFiltersAndReceiptUseTheRealOperationId() {
        compose.setContent { MaterialTheme { StarsContent(wallet, catalog) { error("Unexpected checkout") } } }
        compose.onNodeWithText("Списания").performClick()
        compose.onNodeWithText("Пополнение баланса").assertDoesNotExist()
        compose.onNodeWithText("Покупка подарка").assertIsDisplayed()
        compose.onNodeWithText("Зачисления").performClick()
        compose.onNodeWithText("Покупка подарка").assertDoesNotExist()
        compose.onNodeWithText("Пополнение баланса").performClick()
        compose.onNodeWithText(credit.id).assertIsDisplayed()
        compose.onNodeWithText("849 ₽").assertIsDisplayed()
        shot("receipt")
        compose.onNodeWithContentDescription("Скопировать ID операции").performClick()
        compose.onNodeWithText("Готово").performClick()
        compose.onNodeWithText("Все операции").performClick()
        compose.onNodeWithText("Покупка подарка").assertIsDisplayed()
    }

    @Test fun ledgerIgnoresUnsupportedAndUnconfirmedRecords() {
        val entry = mapOf("amount" to 500L, "from_user_id" to "system_kuotex_stars", "to_user_id" to "alice",
            "created_at" to timestamp, "type" to "BALANCE_TOPUP", "status" to "COMMITTED",
            "metadata" to mapOf("order_id" to orderId, "provider" to "yookassa", "paid_minor" to 84900L, "currency" to "RUB"))
        assertEquals(credit, parseOperation(credit.id, entry, "alice"))
        assertNull(parseOperation("topup_fake", entry, "alice"))
        assertNull(parseOperation(credit.id, entry, "bob"))
        assertNull(parseOperation(credit.id, entry + ("status" to "PENDING"), "alice"))
        val hold = entry + mapOf("status" to "PENDING", "type" to "DIRECT_MESSAGE_STAR",
            "from_user_id" to "bob", "to_user_id" to "escrow_channel_chat")
        assertEquals(-500L, parseOperation("hold", hold, "bob")?.delta)
        assertNull(parseOperation("hold", hold, "alice"))
        assertNull(parseOperation("hold", hold + ("to_user_id" to "alice"), "bob"))
        val gift = entry + mapOf("type" to "GIFT_PURCHASE", "from_user_id" to "bob")
        assertNull(parseOperation("transaction", gift, "alice"))
        assertEquals(-500L, parseOperation("transaction", gift, "bob")?.delta)
        assertEquals(-500L, parseOperation("transaction", gift + ("to_user_id" to "bob"), "bob")?.delta)
    }

    @Test fun checkoutValidatesResponseAndNeverResubmitsAPaidOrder() {
        val response = JSONObject().put("id", orderId).put("provider", "kofi").put("amount", 849)
            .put("currency", "USD").put("stars", 500).put("status", "pending").put("createdAt", timestamp)
            .put("url", "https://ko-fi.com/test?amount=8.49")
        val state = mutableStateOf(StarsCheckout.decode(response))
        var taps = 0
        compose.setContent { MaterialTheme { WalletSheet("Покупка звёзд", {}) {
            PaymentSummary(state.value, false, false) { taps++ }
        } } }
        compose.onNodeWithText("KX-$orderId").assertExists()
        shot("checkout")
        compose.onNodeWithText("Оплатить 8,49 USD", substring = true).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, taps); state.value = StarsCheckout.decode(response.put("status", "paid")) }
        compose.onNodeWithText("Оплатить", substring = true).assertDoesNotExist()
        compose.onNodeWithText("KX-$orderId").assertDoesNotExist()
        assertThrows(IllegalStateException::class.java) { StarsCheckout.decode(response.put("url", "http://example.org")) }
    }

    @Test fun unloadedProfileCannotStartCheckout() {
        compose.setContent { MaterialTheme {
            StarsContent(StarsWallet(error = "Нет подключения"), catalog) { error("Unexpected checkout") }
        } }
        compose.onNodeWithText("Купить звёзды").assertIsNotEnabled()
        compose.onNodeWithText("Нет подключения").assertIsDisplayed()
        compose.onNodeWithText("—").assertIsDisplayed()
    }
}
