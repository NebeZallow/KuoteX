package com.example.ui

import android.app.Application
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.runtime.mutableStateOf
import com.example.ui.vip.*
import com.example.ui.privacy.audienceDocument
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.ui.platform.LocalView
import java.io.File
import org.robolectric.annotation.GraphicsMode
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.data.ecosystem.KuoteXUserDoc
import com.example.ui.botapi.VipPlan
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w390dp-h844dp")
class VipScreenTest {
    @get:Rule val compose = createComposeRule()

    // Compose 1.7 compares the synthetic VSync timestamp to the host monotonic
    // clock. Give prefetch a budget in both time domains so Robolectric can idle.
    private val frameInterval = Class.forName("androidx.compose.foundation.lazy.layout.AndroidPrefetchScheduler")
        .getDeclaredField("frameIntervalNs").apply { isAccessible = true }
    private val previousInterval = frameInterval.getLong(null)

    @org.junit.Before fun setUpFrames() {
        frameInterval.setLong(null, Long.MAX_VALUE / 2)
    }

    @org.junit.After fun restoreFrames() {
        frameInterval.setLong(null, previousInterval)
    }

    private fun galleryScreenshot(name: String) {
        val target = System.getenv("KUOTEX_VIP_SCREENSHOT") ?: return
        val image = compose.runOnIdle {
            val root = android.view.inspector.WindowInspector.getGlobalWindowViews()
                .lastOrNull { it.width > 0 && it.height > 0 } ?: return@runOnIdle null
            Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888).also { root.draw(Canvas(it)) }
        } ?: return
        File(File(target).parentFile, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun planSelectionAndBenefitPreviewPreserveCheckout() {
        var plan: VipPlan? = null
        lateinit var root: View
        compose.setContent {
            root = LocalView.current
            MaterialTheme { VipContent("alice", null, {}) { plan = it } }
        }
        compose.onNodeWithText("Подключить за 200 ₽", substring = true).assertIsDisplayed()
        System.getenv("KUOTEX_VIP_SCREENSHOT")?.let { path ->
            val image = compose.runOnIdle {
                Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888).also {
                    root.draw(Canvas(it))
                }
            }
            File(path).outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        compose.onNodeWithText("Два года").performScrollTo().performClick()
        compose.onNodeWithText("Подключить за 4800 ₽", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Год").performScrollTo().performClick()
        compose.onNodeWithText("Вдвое больше закреплений").performScrollTo().performClick()
        compose.onNodeWithText("Держите до десяти", substring = true).assertExists()
        compose.onNodeWithText("Вернуться к тарифам").performClick()
        compose.onNodeWithText("Подключить за 2400 ₽", substring = true).performClick()
        compose.runOnIdle { assertEquals(12, plan?.months) }
    }

    @Test fun lifetimeCannotBeCharged() {
        val profile = KuoteXUserDoc(userId = "alice", vipStatus = true, vipExpiration = 0)
        compose.setContent {
            MaterialTheme { VipContent("alice", profile, {}) { error("Unexpected checkout") } }
        }
        compose.onNodeWithText("Бессрочный VIP").assertExists()
        compose.onNodeWithText("Продлить за", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Подключить за", substring = true).assertDoesNotExist()
    }

    @Test fun expiredVipDoesNotOfferRenewalAsActive() {
        val profile = KuoteXUserDoc(userId = "alice", vipStatus = true, vipExpiration = 1)
        compose.setContent {
            MaterialTheme { VipContent("alice", profile, {}) {} }
        }
        compose.onNodeWithText("Подключить за 200 ₽", substring = true).assertIsDisplayed()
    }

    @Test fun galleryFollowsSelectionAndSwipesWithoutPurchasing() {
        var plan: VipPlan? = null
        compose.setContent { MaterialTheme { VipContent("alice", null, {}) { plan = it } } }
        compose.onNodeWithText("Год").performScrollTo().performClick()
        compose.onNodeWithText("Облачное хранилище").performScrollTo().performClick()
        compose.onNodeWithTag("vip-demo-Files").assertIsDisplayed()
        galleryScreenshot("files")
        compose.onNodeWithTag("vip-pages").performTouchInput { swipeLeft() }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("3 из 29").assertExists()
        galleryScreenshot("limits")
        compose.onNodeWithTag("vip-pages").performTouchInput { swipeRight() }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("2 из 29").assertExists()
        compose.runOnIdle { assertNull(plan) }
        compose.onNodeWithTag("vip-action").assertTextContains("Подключить за 2400 ₽", substring = true).performClick()
        compose.runOnIdle { assertEquals(12, plan?.months) }
    }

    @Test fun vipActionsAndExpiryAreRecheckedInTheOpenGallery() {
        val user = mutableStateOf(KuoteXUserDoc(userId = "alice", vipStatus = true, vipExpiration = 0))
        var feature: VipFeature? = null
        compose.setContent {
            MaterialTheme {
                VipContent("alice", user.value, {}, onFeature = { feature = it }) { error("Unexpected charge") }
            }
        }
        compose.onNodeWithText("Списки задач").performScrollTo().performClick()
        galleryScreenshot("tasks")
        compose.onNodeWithText("Создать список").performClick()
        compose.runOnIdle { assertEquals(VipFeature.Tasks, feature) }
        compose.onNodeWithText("Списки задач").performScrollTo().performClick()
        compose.runOnIdle { user.value = user.value.copy(vipStatus = false) }
        compose.onNodeWithText("Создать список").assertDoesNotExist()
        compose.onNodeWithTag("vip-action").assertTextContains("Подключить за 200 ₽", substring = true)
    }

    @Test fun examplesAreInteractiveWithoutOpeningTheChat() {
        var feature: VipFeature? = null
        compose.setContent {
            MaterialTheme {
                VipGallery(VipFeature.Tasks, true, false, "200 ₽", false, {}, {}, { error("Unexpected checkout") }, { feature = it })
            }
        }
        compose.onNodeWithText("Собрать вещи", substring = true).performClick()
        compose.onNodeWithContentDescription("Повторить демонстрацию").assertIsDisplayed()
        compose.onNodeWithText("Собрать вещи", substring = true).performClick()
        compose.onNodeWithContentDescription("Повторить демонстрацию").performClick()
        compose.onNodeWithContentDescription("Предыдущая возможность").performClick()
        compose.onNodeWithTag("vip-demo-Format").assertIsDisplayed()
        compose.runOnIdle { assertNull(feature) }
        compose.onNodeWithText("Создать статью").performClick()
        compose.runOnIdle { assertEquals(VipFeature.Format, feature) }
    }

    @Test fun expandedExamplesAndStickerAnimation() {
        val story = mutableStateOf(true)
        compose.setContent {
            MaterialTheme {
                androidx.compose.runtime.key(story.value) {
                    VipGallery(if (story.value) VipFeature.Stories else VipFeature.Stickers, false, false, "200 ₽",
                        false, {}, {}, { error("Unexpected checkout") }, { error("Unexpected action") })
                }
            }
        }
        compose.onNodeWithText("Срок показа").performClick()
        compose.onNodeWithText("Сегодня, 14:00", substring = true).assertIsDisplayed()
        galleryScreenshot("stories")
        compose.runOnIdle { story.value = false }
        compose.onNodeWithTag("vip-demo-Stickers").assertIsDisplayed()
        galleryScreenshot("stickers")
    }

    @Test fun audienceSnapshotsHonorExceptions() {
        val contacts = com.example.ui.privacy.PrivacyRuleConfig(
            audience = com.example.ui.privacy.PrivacyAudience.CONTACTS,
            alwaysAllow = com.example.ui.privacy.PrivacyExceptionSet(userIds = setOf("extra")),
            alwaysDisallow = com.example.ui.privacy.PrivacyExceptionSet(userIds = setOf("blocked"))
        )
        val saved = contacts.audienceDocument(listOf("friend", "blocked", "friend"))
        assertEquals(false, saved["open"])
        assertEquals(setOf("friend", "extra"), (saved["allow"] as List<*>).toSet())
        assertEquals(listOf("blocked"), saved["deny"])
        assertEquals(true, saved["hideRead"])
        val nobody = contacts.copy(audience = com.example.ui.privacy.PrivacyAudience.NOBODY)
        assertEquals(listOf("extra"), nobody.audienceDocument(listOf("friend"))["allow"])
    }

    @Test fun toolPayloadsAndLimits() {
        assertEquals(29, VipFeature.entries.map { it.title }.distinct().size)
        assertTrue(VipFeature.entries.all { it.action.isNotBlank() && it.instructions.isNotBlank() })
        assertEquals(5, VipLimits.pins.value(false))
        assertEquals(10, VipLimits.pins.value(true))
        assertEquals(4_294_967_296L, VipLimits.files.value(true) * 1073741824L)
        assertEquals(listOf("Чай", "Кофе"), parseTasks(" Чай \n  \n Кофе "))
        assertEquals(20, parseTasks("Лист\n".repeat(30)).size)
        assertEquals("❤️ 🔥", toggleVipReaction("❤️", "🔥", true))
        assertEquals("🔥", toggleVipReaction("❤️", "🔥", false))
        assertNull(toggleVipReaction("❤️", "❤️", true))
        assertEquals("🔥 💎 💡", toggleVipReaction("❤️ 🔥 💎", "💡", true))
        assertTrue(validChatObject("chats/direct_1_2/audio/sample.mp3", "direct_1_2", "audio"))
        assertFalse(validChatObject("chats/direct_1_2/audio/sample.mp3", "direct_2_3", "audio"))
        assertFalse(validChatObject("chats/direct_1_2/audio/../other.mp3", "direct_1_2", "audio"))
        assertFalse(validChatObject("file:///data/data/app/private", "direct_1_2", "audio"))
    }
}
