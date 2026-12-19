package com.example.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.data.story.StoryRecord
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StoryDeviceTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun frame(id: String, uid: String) = StoryRecord(
        id = id, owner = uid, ownerType = "profile", ownerName = uid, ownerAvatar = "",
        mediaUrl = "", mediaType = "text", caption = "Кадр $id", privacy = "everyone", durationHours = 24,
        expiresAt = System.currentTimeMillis() + 600000, archiveAt = System.currentTimeMillis() + 600000,
        createdAt = System.currentTimeMillis(), editedAt = 0, allowScreenshots = true,
        reactionsCount = 0, reactionEmoji = null, viewersCount = 0
    )
    private fun settings() = StorySettings(storyPrefs(context, "fixture"), emptySet(), emptySet(), emptySet())

    private fun screenshot(name: String) {
        compose.waitForIdle()
        android.os.SystemClock.sleep(650)
        val image = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return
        java.io.File(context.cacheDir, "story-$name.png").outputStream().use {
            image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        image.recycle()
    }

    @Test fun oneRowEvenWithOwnStoriesAndLiveStream() {
        var creates = 0
        val media = listOf(frame("1", "me"), frame("2", "me"), frame("3", "other"), frame("4", "other"))
        val live = LiveStreamSession(id = "me", hostUserId = "me", hostDisplayName = "Me", hostUsername = "test", isLive = true)
        compose.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                androidx.compose.material3.Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF202331)) {
                    Column {
                        StoryStrip(media, "me", null, mapOf("me" to live), settings(), { creates++ }, {}, {})
                    }
                }
            }
        }
        compose.waitUntil(10000) { compose.onNodeWithText("Моя история").isDisplayed() }
        screenshot("strip")
        compose.onAllNodesWithTag("story_profile:me").assertCountEquals(1)
        compose.onAllNodesWithTag("story_profile:other").assertCountEquals(1)
        compose.onAllNodesWithText("Моя история").assertCountEquals(1)
        compose.onNodeWithContentDescription("Добавить историю", useUnmergedTree = true).performClick()
        compose.runOnIdle { assertEquals(1, creates) }
    }

    @Test fun cameraModesAndGalleryAreReachable() {
        org.junit.Assume.assumeTrue(context.checkSelfPermission(android.Manifest.permission.CAMERA) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED && context.packageManager.hasSystemFeature(
                android.content.pm.PackageManager.FEATURE_CAMERA_ANY))
        val output = java.util.concurrent.atomic.AtomicReference<android.net.Uri>()
        var gallery = false
        var live = false
        var text = false
        compose.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Column(Modifier.fillMaxSize().background(Color.Black)) {
                    StoryCamera({ uri, _ -> output.set(uri) }, { gallery = true }, { text = true }, {}, { live = true }, {})
                }
            }
        }
        compose.onNodeWithText("Фото").assertIsDisplayed()
        compose.onNodeWithContentDescription("Галерея").performClick()
        compose.runOnIdle { assertTrue(gallery) }
        compose.onNodeWithContentDescription("Текстовая история").performClick()
        compose.runOnIdle { assertTrue(text) }
        val shutter = compose.onNodeWithContentDescription("Сделать фото")
        compose.waitUntil(45000) { runCatching { shutter.assertIsEnabled() }.isSuccess }
        screenshot("camera")
        shutter.performClick()
        compose.waitUntil(45000) { output.get() != null }
        val info = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(output.get().path, info)
        assertTrue(info.outWidth > 0 && info.outHeight > 0)
        compose.onNodeWithText("Трансляция").performClick()
        compose.onNodeWithText("К трансляции").performClick()
        compose.runOnIdle { assertTrue(live) }
    }

    @Test fun collageMergesSelectedImages() {
        val files = listOf(android.graphics.Color.RED, android.graphics.Color.BLUE).map { color ->
            val bitmap = android.graphics.Bitmap.createBitmap(120, 180, android.graphics.Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(color)
            val file = java.io.File.createTempFile("photo", ".png", context.cacheDir)
            file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            android.net.Uri.fromFile(file)
        }
        val result = kotlinx.coroutines.runBlocking { storyCollage(context, files) }
        val image = android.graphics.BitmapFactory.decodeFile(result.path)
        assertTrue(android.graphics.Color.red(image.getPixel(540, 300)) > 245)
        assertTrue(android.graphics.Color.blue(image.getPixel(540, 1600)) > 245)
        image.recycle()
    }

    @Test fun tapNextReplyAndDismissByDraggingDown() {
        var reply = ""
        var closed = false
        val frames = listOf(frame("1", "author"), frame("2", "author"))
        compose.setContent {
            MaterialTheme {
                StoryViewerScreen(frames, onDismiss = { closed = true }, onReply = { _, text -> reply = text })
            }
        }
        compose.waitUntil(10000) { compose.onNodeWithTag("story_viewer").isDisplayed() }
        screenshot("viewer")
        compose.onNodeWithText("Кадр 1").assertIsDisplayed()
        compose.onNodeWithTag("story_viewer").performTouchInput { click(Offset(width * .8f, center.y)) }
        compose.waitUntil(5000) { compose.onNodeWithText("Кадр 2").isDisplayed() }
        compose.onNodeWithText("Кадр 2").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextInput("Ответ")
        compose.onNodeWithContentDescription("Отправить").performClick()
        compose.runOnIdle { assertEquals("Ответ", reply) }
        compose.onNodeWithTag("story_viewer").performTouchInput { swipe(Offset(center.x, height * .28f), Offset(center.x, height * .88f), 300) }
        compose.runOnIdle { assertTrue(closed) }
    }
}
