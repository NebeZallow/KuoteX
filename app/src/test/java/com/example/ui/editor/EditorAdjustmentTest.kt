package com.example.ui.editor

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w390dp-h820dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EditorAdjustmentTest {
    @get:Rule val compose = createComposeRule()

    @Test fun identityIsExactAndEditingRedDoesNotChangeOtherChannels() {
        val neutral = CurveChannelsState()
        val raised = neutral.copy(red = neutral.red.toMutableList().apply { set(2, 0.75f) })
        val rgb = EditorCurves.table(raised)
        for (i in 0..255) {
            assertEquals(i * 0x101, rgb[i] and 0xffff)
            assertEquals(i / 255f, MediaEditorMath.evaluateCurve(neutral.all, i / 255f), 0.000001f)
        }
        assertTrue(Color.red(rgb[128]) > 185)
        assertTrue(neutral.copy(blue = listOf(0f, 0.25f, 0.506f, 0.75f, 1f)).isModified)
    }

    @Test fun curveDragStaysOnTheSameAnchorAcrossRecompositions() {
        var state by mutableStateOf(CurveChannelsState())
        compose.setContent {
            Box(Modifier.size(320.dp)) {
                InteractiveCurvesCanvasOverlay(state, CurveChannel.BLUE, { state = it })
            }
        }
        val graph = compose.onNodeWithTag("curve_graph")
        graph.performTouchInput { down(center); moveTo(Offset(center.x, height * 0.35f)) }
        compose.runOnIdle { assertEquals(0.65f, state.blue[2], 0.01f) }
        graph.performTouchInput { moveTo(Offset(width * 0.9f, height * 0.1f)); up() }
        compose.runOnIdle {
            assertEquals(0.9f, state.blue[2], 0.01f)
            assertEquals(1f, state.blue.last(), 0f)
            assertEquals(CurveChannelsState().red, state.red)
        }
    }

    @Test fun sliderEditsAccumulateAndUndoTogether() {
        var tune by mutableStateOf(MediaTuneState())
        compose.setContent {
            TuneToolBottomBar(TuneSubTab.SLIDERS, {}, tune, { tune = it }, CurveChannel.ALL, {},
                BlurRegionState(), {}, {}, {})
        }
        compose.onNodeWithTag("tune_Экспозиция").performSemanticsAction(SemanticsActions.SetProgress) { it(-31f) }
        compose.onNodeWithTag("tune_Контраст").performSemanticsAction(SemanticsActions.SetProgress) { it(45f) }
        compose.runOnIdle {
            assertEquals(-31f, tune.exposure, 0f)
            assertEquals(45f, tune.contrast, 0f)
            val draft = MediaItemDraft(MediaSourceItem("id", Uri.EMPTY, "sample", false))
            assertEquals(draft, draft.pushSnapshot(MediaEditSnapshot(tune = tune)).undo())
        }
    }

    @Test fun trimHandlesKeepTheirIdentityWhenDraggedPastMidpoint() {
        var video by mutableStateOf(VideoEditState(durationMs = 10000, trimEndMs = 10000))
        compose.setContent {
            VideoTrimAndMuteControls(video, 0L, emptyList(), {}, { l, r ->
                video = video.copy(trimStartMs = l, trimEndMs = r)
            })
        }
        val timeline = compose.onNodeWithTag("video_trim")
        timeline.performTouchInput { down(Offset(1f,center.y)); moveTo(Offset(width * 0.25f, center.y)) }
        compose.waitForIdle()
        timeline.performTouchInput { moveTo(Offset(width * 0.8f, center.y)); up() }
        compose.runOnIdle {
            assertTrue(video.trimStartMs in 7950..8050)
            assertEquals(10000L,video.trimEndMs)
            assertTrue(video.copy(trimStartMs = 50).isTrimmed)
        }
    }

    @Test
    fun tuningChangesPixelsWithoutModifyingInputAndSurvivesJpegExport() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val bitmap = Bitmap.createBitmap(96,96,Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.rgb(90,120,145))
        bitmap.setPixel(40,40,Color.rgb(115,130,160))
        val original = bitmap.getPixel(40,40)
        val neutral = MediaTuneState()
        val red = neutral.copy(curves = CurveChannelsState(red = List(5) { 1f }))
        val cases = mapOf(
            "curves" to red, "exposure" to neutral.copy(exposure = 60f),
            "saturation" to neutral.copy(saturation = -100f), "enhance" to neutral.copy(enhance = 100f),
            "warmth" to neutral.copy(warmth = 100f), "contrast" to neutral.copy(contrast = 60f),
            "fade" to neutral.copy(fade = 75f), "shadows" to neutral.copy(shadows = 100f),
            "highlights" to neutral.copy(highlights = -90f), "sharpen" to neutral.copy(sharpen = 100f),
            "grain" to neutral.copy(grain = 100f), "vignette" to neutral.copy(vignette = 100f),
            "tint" to neutral.copy(shadowsTintColor = Color.RED, highlightsTintColor = Color.CYAN)
        )
        for ((name, tune) in cases) {
            val preview = MediaBitmapRenderer.renderAdjustments(bitmap, tune, BlurRegionState())
            assertFalse(name, bitmap.sameAs(preview))
            assertEquals(original, bitmap.getPixel(40,40))
        }
        val input = File.createTempFile("tone", ".png", context.cacheDir)
        input.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
        val uri = requireNotNull(MediaBitmapRenderer.renderEditedBitmapToFile(
            context, Uri.fromFile(input), MediaEditSnapshot(tune = red)))
        val pixel = BitmapFactory.decodeFile(uri.path).getPixel(10,10)
        assertTrue(Color.red(pixel) > 245)
        assertEquals(120f, Color.green(pixel).toFloat(), 4f)
        assertEquals(145f, Color.blue(pixel).toFloat(), 4f)
    }

    @Test fun failedEditNeverDispatchesOriginalOrPartialBatch() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val src = MediaSourceItem("a", Uri.fromFile(File(context.cacheDir, "missing.jpg")), "missing.jpg", false)
        val first = MediaItemDraft(src)
        val broken = MediaItemDraft(src.copy(id = "b"), MediaEditSnapshot(tune = MediaTuneState(exposure = 45f)))
        var sent = false
        exportAndSendMedia(context, listOf(first, broken), "", BatchSendOptions(), false) { _, _ -> sent = true }
        assertFalse(sent)
    }

    @Test fun videoQualityIsContinuousAndOnlyExplicitSelectionRequestsTranscoding() {
        val src = MediaSourceItem("v", Uri.EMPTY, "clip.mp4", true)
        val original = MediaItemDraft(src)
        assertFalse(original.hasAnyChanges)
        val selected = original.videoState.copy(qualitySelected = true)
        assertTrue(original.copy(videoState = selected).hasAnyChanges)
        assertEquals(480, selected.copy(qualityLevel = 0f).targetShortSide)
        assertEquals(780, selected.copy(qualityLevel = 0.5f).targetShortSide)
        assertEquals(1080, selected.copy(qualityLevel = 1f).targetShortSide)
    }
}
