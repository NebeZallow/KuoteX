package com.example.ui.editor

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.*
import android.media.MediaMetadataRetriever
import kotlinx.coroutines.runBlocking
import androidx.media3.common.util.UnstableApi
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EditorDialogDeviceTest {
    @get:Rule val compose = createComposeRule()

    @Test fun acceptCurvesCancelNextEditAndSendRenderedPhoto() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val input = File.createTempFile("editor", ".png", context.cacheDir)
        val bitmap = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.rgb(100, 100, 100))
        input.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val src = MediaSourceItem("test", Uri.fromFile(input), input.name, false)
        val drafts = mutableStateMapOf<String, MediaItemDraft>()
        val result = AtomicReference<EditedMediaAttachmentPayload>()
        compose.setContent {
            MediaPreviewAndEditorDialog(
                sources = listOf(src), initialIndex = 0, chatTitle = "Editor", selectedIds = listOf(src.id),
                caption = "hello", sendOptions = BatchSendOptions(), draftMap = drafts,
                onCaptionChanged = {}, onToggleSelectItem = {},
                onSendBatch = { files, _ -> result.set(files.single()) }, onDismiss = {}
            )
        }
        try {
            compose.onNodeWithTag("editor_tool_tune").assertIsDisplayed().performClick()
            compose.onNodeWithTag("tune_Экспозиция").performTouchInput {
                swipe(center, Offset(width * 0.72f, center.y))
            }
            compose.runOnIdle { assertTrue(drafts.getValue(src.id).snapshot.tune.exposure > 10f) }
            compose.onNodeWithContentDescription("Кривые").performClick()
            compose.onNodeWithText("Красный").performClick()
            compose.onNodeWithTag("curve_graph").assertIsDisplayed().performTouchInput {
                swipe(center, Offset(center.x, height * 0.08f))
            }
            compose.onNodeWithTag("tune_done_button").assertIsDisplayed().performClick()
            val saved = compose.runOnIdle { drafts.getValue(src.id).snapshot }
            assertTrue(saved.tune.curves.red[2] > 0.85f)
            compose.onNodeWithTag("editor_tool_tune").performClick()
            compose.onNodeWithTag("tune_Экспозиция").performTouchInput { click(centerLeft) }
            compose.onNodeWithTag("tune_cancel_button").performClick()
            compose.runOnIdle { assertEquals(saved, drafts.getValue(src.id).snapshot) }
            compose.onNodeWithTag("editor_send_fab").performClick()
            compose.waitUntil(timeoutMillis = 60000) { result.get() != null }
            val file = result.get()
            assertNotEquals(src.uri, file.renderedUri)
            assertEquals("hello", file.caption)
            assertTrue(file.hasVisualEdits)
            val pixel = BitmapFactory.decodeFile(file.renderedUri.path).getPixel(100, 100)
            assertTrue(Color.green(pixel) > 110)
            assertTrue(Color.red(pixel) > Color.green(pixel) + 30)
        } finally {
            result.get()?.renderedUri?.path?.let { if (it != input.path) File(it).delete() }
            input.delete()
        }
    }

    @Test
    @androidx.annotation.OptIn(UnstableApi::class)
    fun sendVideoWithVisibleAdjustments() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.cacheDir, "editor-ui-${System.nanoTime()}").apply { mkdirs() }
        val input = runBlocking { createTestMovie(context, directory) }
        val src = MediaSourceItem("video", Uri.fromFile(input), input.name, true)
        val drafts = mutableStateMapOf<String, MediaItemDraft>()
        val result = AtomicReference<EditedMediaAttachmentPayload>()
        compose.setContent {
            MediaPreviewAndEditorDialog(
                sources = listOf(src), initialIndex = 0, chatTitle = "Editor", selectedIds = listOf(src.id),
                caption = "", sendOptions = BatchSendOptions(), draftMap = drafts,
                onCaptionChanged = {}, onToggleSelectItem = {},
                onSendBatch = { files, _ -> result.set(files.single()) }, onDismiss = {}
            )
        }
        try {
            compose.onNodeWithTag("editor_tool_tune").assertIsDisplayed().performClick()
            compose.onNodeWithTag("tune_Экспозиция").performTouchInput {
                swipe(center, Offset(width * 0.72f, center.y))
            }
            compose.onNodeWithContentDescription("Кривые").performClick()
            compose.onNodeWithText("Зелёный").performClick()
            compose.onNodeWithTag("curve_graph").performTouchInput {
                swipe(center, Offset(center.x, height * 0.03f))
            }
            compose.onNodeWithTag("tune_done_button").performClick()
            compose.onNodeWithTag("editor_tool_quality").performClick()
            compose.onNodeWithTag("video_quality").performTouchInput {
                swipe(center, Offset(width * 0.2f, center.y))
            }
            compose.onNodeWithText("ГОТОВО").performClick()
            compose.onNodeWithTag("video_mute_toggle_button").performClick()
            compose.onNodeWithTag("video_trim").performTouchInput {
                swipe(Offset(width - 2f, center.y), Offset(width * 0.65f, center.y))
            }
            compose.runOnIdle {
                val draft = drafts.getValue(src.id)
                assertTrue(draft.videoState.isMuted)
                assertTrue(draft.videoState.qualitySelected)
                assertTrue(draft.videoState.qualityLevel < 0.4f)
                assertTrue(draft.videoState.isTrimmed)
                assertTrue(draft.snapshot.tune.exposure > 10f)
                assertTrue(draft.snapshot.tune.curves.green[2] > 0.85f)
            }
            compose.onNodeWithTag("editor_send_fab").performClick()
            compose.waitUntil(timeoutMillis = 120000) { result.get() != null }
            val file = result.get()
            assertNotEquals(src.uri, file.renderedUri)
            assertEquals(0L, file.trimEndMs)
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, file.renderedUri)
                val duration = requireNotNull(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)).toLong()
                assertTrue("duration $duration", duration in 1100..1500)
                val pixel = requireNotNull(retriever.getFrameAtTime(0)).getPixel(100,100)
                assertTrue("green ${Color.green(pixel)}", Color.green(pixel) > 200)
            } finally {
                retriever.release()
            }
        } finally {
            result.get()?.renderedUri?.path?.let { if (it != input.path) File(it).delete() }
            input.delete()
            directory.delete()
        }
    }
}
