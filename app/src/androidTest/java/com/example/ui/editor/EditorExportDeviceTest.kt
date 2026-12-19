package com.example.ui.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.opengl.GLES20
import androidx.media3.common.util.GlUtil
import java.nio.ByteBuffer
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlin.random.Random
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@androidx.annotation.OptIn(UnstableApi::class)
class EditorExportDeviceTest {
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun comparePackedCurvesAgainstKotlin() {
        if (InstrumentationRegistry.getArguments().getString("rustCurves") == "true") {
            System.loadLibrary("kuotex_curves")
        }
        repeat(256) { seed ->
            val random = Random(seed)
            fun channel() = List(5) { random.nextFloat() }
            val curves = CurveChannelsState(channel(), channel(), channel(), channel())
            val expected = EditorCurves.kotlinTable(curves)
            val actual = EditorCurves.table(curves)
            assertArrayEquals("seed $seed", expected, actual)
        }
    }

    @Test fun liveShaderUpdatesWithoutRecreatingPlayer() {
        val display = GlUtil.getDefaultEglDisplay()
        val glContext = GlUtil.createEglContext(display)
        val surface = GlUtil.createFocusedPlaceholderEglSurface(glContext, display)
        try {
            val source = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
            source.eraseColor(Color.rgb(72, 112, 145))
            val input = GlUtil.createTexture(source)
            val output = GlUtil.createTexture(32, 32, false)
            val framebuffer = GlUtil.createFboForTexture(output)
            val effect = EditorVideoEffect(MediaTuneState(), BlurRegionState())
            val program = effect.toGlShaderProgram(context, false)
            try {
                program.configure(32, 32)
                val buffer = ByteBuffer.allocateDirect(4)
                fun sample(tune: MediaTuneState): List<Int> {
                    effect.update(tune, BlurRegionState())
                    GlUtil.focusFramebufferUsingCurrentContext(framebuffer, 32, 32)
                    program.drawFrame(input, 0L)
                    buffer.clear()
                    GLES20.glReadPixels(16, 16, 1, 1, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buffer)
                    GlUtil.checkGlError()
                    return List(3) { buffer.get(it).toInt() and 255 }
                }
                val neutral = MediaTuneState()
                val raised = neutral.copy(curves = CurveChannelsState(red = List(5) { 1f }))
                val original = listOf(72, 112, 145)
                assertEquals(original, sample(neutral))
                assertEquals(listOf(255, 112, 145), sample(raised))
                val brighter = sample(raised.copy(exposure = 20f))
                assertEquals(255, brighter[0])
                assertEquals(133f, brighter[1].toFloat(), 1f)
                assertEquals(170f, brighter[2].toFloat(), 1f)
                assertEquals(original, sample(neutral))
            } finally {
                program.release()
                GlUtil.deleteFbo(framebuffer)
                GlUtil.deleteTexture(input)
                GlUtil.deleteTexture(output)
            }
        } finally {
            GlUtil.destroyEglSurface(display, surface)
            GlUtil.destroyEglContext(display, glContext)
        }
    }

    @Test fun videoHasBakedColorAndTrim() = runBlocking {
        withTimeout(180000) {
            val directory = File(context.cacheDir, "editor-test-${System.nanoTime()}").apply { mkdirs() }
            val movie = createTestMovie(context, directory)
            // Decode the encoded source as well. Media3 converts still sRGB to video BT.709.
            val reference = MediaMetadataRetriever()
            val before = try {
                reference.setDataSource(movie.absolutePath)
                requireNotNull(reference.getFrameAtTime(0)).getPixel(160, 120)
            } finally {
                reference.release()
            }
            val source = MediaSourceItem("video", Uri.fromFile(movie), "test.mp4", true)
            val snapshot = MediaEditSnapshot(
                tune = MediaTuneState(curves = CurveChannelsState(red = List(5) { 1f }), exposure = 20f),
                crop = MediaCropState(left = 0.1f, right = 0.9f)
            )
            val draft = MediaItemDraft(source, snapshot, videoState = VideoEditState(
                durationMs = 2000, trimStartMs = 400, trimEndMs = 1400, isMuted = true))
            val uri = exportVideo(context, draft, false)
            assertNotEquals(source.uri, uri)
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val duration = requireNotNull(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)).toInt()
                assertTrue("duration $duration", duration in 850..1150)
                val frame = requireNotNull(retriever.getFrameAtTime(0))
                assertEquals(256,frame.width)
                val pixel = frame.getPixel(frame.width / 2, frame.height / 2)
                assertTrue("red ${Color.red(pixel)}", Color.red(pixel) > 225)
                // Allow for two rounds of YUV quantization. Exposure +20 gives 1.13x + 6.
                val info = "before=${Integer.toHexString(before)}, after=${Integer.toHexString(pixel)}"
                for (shift in listOf(0, 8)) {
                    val from = (before ushr shift) and 255
                    val to = (pixel ushr shift) and 255
                    assertTrue(info, to > from)
                    assertEquals(info, from * 1.13f + 6f, to.toFloat(), 10f)
                }
            } finally {
                retriever.release()
                File(requireNotNull(uri.path)).delete()
                movie.delete()
                directory.delete()
            }
            Unit
        }
    }
}


@androidx.annotation.OptIn(UnstableApi::class)
internal suspend fun createTestMovie(context: Context, directory: File): File {
    val image = File(directory, "still.png")
    val movie = File(directory, "input.mp4")
    val bitmap = Bitmap.createBitmap(320, 240, Bitmap.Config.ARGB_8888)
    bitmap.eraseColor(Color.rgb(72, 112, 145))
    image.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    val still = MediaItem.Builder().setUri(Uri.fromFile(image)).setImageDurationMs(2000).build()
    withContext(Dispatchers.Main) {
        val done = CompletableDeferred<Unit>()
        val encoder = Transformer.Builder(context).addListener(object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                done.complete(Unit)
            }
            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                done.completeExceptionally(exportException)
            }
        }).build()
        try {
            encoder.start(EditedMediaItem.Builder(still).setFrameRate(15).build(), movie.absolutePath)
            done.await()
        } finally {
            if (!done.isCompleted) encoder.cancel()
        }
    }
    image.delete()
    return movie
}
