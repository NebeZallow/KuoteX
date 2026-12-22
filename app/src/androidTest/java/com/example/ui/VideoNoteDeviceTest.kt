package com.example.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.example.ui.components.ChatInputMode
import com.example.ui.components.TelegramRecordActionButton
import com.example.media.VideoNoteMedia
import com.example.ui.components.FullScreenVideoPlayerDialog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 28)
class VideoNoteDeviceTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun tapsHoldsAndSwipesDispatchDifferentActions() {
        val calls = mutableListOf<String>()
        compose.setContent {
            MaterialTheme {
                TelegramRecordActionButton(
                    mode = ChatInputMode.VIDEO,
                    isRecording = false,
                    onToggleMode = { calls.add("toggle") },
                    onStartRecording = { calls.add("begin") },
                    onStopAndSend = { calls.add("send") },
                    onCancelRecording = { calls.add("cancel") },
                    onLockRecording = { calls.add("lock") },
                    modifier = Modifier.testTag("record")
                )
            }
        }

        val record = compose.onNodeWithTag("record")
        record.performTouchInput { click() }
        record.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(300)
        record.performTouchInput { up() }
        // Inject across separate calls to allow the hold to begin before the swipe.
        record.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(300)
        record.performTouchInput {
            moveBy(Offset(-width * 3f, 0f))
            up()
        }
        record.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(300)
        record.performTouchInput {
            moveBy(Offset(0f, -height * 3f))
            up()
        }
        compose.runOnIdle {
            assertEquals(listOf("toggle", "begin", "send", "begin", "cancel", "begin", "lock"), calls)
        }
    }

    @Test
    fun recorderProducesVideoAndAudioAndCanCancel() {
        val context = compose.activity.applicationContext
        assumeTrue(context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY))
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        automation.grantRuntimePermission(context.packageName, Manifest.permission.CAMERA)
        automation.grantRuntimePermission(context.packageName, Manifest.permission.RECORD_AUDIO)
        val controller = AtomicReference<RoundCameraController>()
        val output = AtomicReference<File>()
        val playbackMessage = mutableStateOf<Message?>(null)
        compose.setContent {
            val (recorder, _) = rememberRoundCamera("device-test", "sender") { file, _ -> output.set(file) }
            SideEffect { controller.set(recorder) }
            MaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    TelegramRecordActionButton(
                        mode = ChatInputMode.VIDEO,
                        isRecording = recorder.state == RoundCameraState.RECORDING && !recorder.locked,
                        onToggleMode = {},
                        onStartRecording = { recorder.begin(lockImmediately = false) },
                        onStopAndSend = { if (!recorder.locked) recorder.finish() },
                        onCancelRecording = recorder::cancel,
                        onLockRecording = recorder::lock,
                        modifier = Modifier.align(Alignment.BottomEnd).testTag("record_in_chat")
                    )
                    RoundCameraOverlay(recorder)
                    playbackMessage.value?.let { message ->
                        var open by remember(message.id) { mutableStateOf(false) }
                        MessageBubble(
                            message = message,
                            isMe = message.senderId == "me",
                            onClick = {},
                            onLongClick3s = {},
                            onOpenVideoNote = { open = true }
                        )
                        if (open) {
                            val note = VideoNoteMedia.from(message)
                            FullScreenVideoPlayerDialog(
                                videoUri = note.source,
                                storagePath = note.storagePath,
                                isCircular = true,
                                onDismiss = { open = false }
                            )
                        }
                    }
                }
            }
        }

        val record = compose.onNodeWithTag("record_in_chat")
        record.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(300)
        compose.waitUntil(25_000) { controller.get().state == RoundCameraState.RECORDING }
        record.performTouchInput {
            moveBy(Offset(0f, -height * 3f))
            up()
        }
        compose.waitUntil(5_000) { controller.get().locked }
        compose.waitUntil(15_000) { controller.get().seconds >= 2 }
        if (controller.get().canSwitch) {
            compose.onNodeWithTag("video_note_switch_camera").performClick()
            compose.waitUntil(15_000) { controller.get().seconds >= 4 }
        }
        compose.onNodeWithTag("video_note_send").performClick()
        compose.waitUntil(15_000) { output.get() != null }
        val file = output.get()
        try {
            assertTracks(context, file)
            val sent = Message(
                id = "sent-note", senderId = "me", text = "", mediaType = "video_note",
                mediaPath = android.net.Uri.fromFile(file).toString()
            )
            compose.runOnIdle { playbackMessage.value = sent }
            openAndPlay("Вы: Видеокружок")

            serveVideo(file.readBytes()) { url, requests ->
                assertTrue(file.delete())
                val received = sent.copy(id = "received-note", senderId = "peer", mediaPath = url)
                compose.runOnIdle { playbackMessage.value = received }
                openAndPlay("Собеседник: Видеокружок")
                assertTrue("The recipient fetched the MP4", requests.get() > 0)
            }
        } finally {
            compose.runOnIdle { playbackMessage.value = null }
            file.delete()
        }

        output.set(null)
        compose.runOnIdle { controller.get().begin(lockImmediately = true) }
        compose.waitUntil(25_000) { controller.get().state == RoundCameraState.RECORDING }
        compose.onNodeWithTag("video_note_cancel").performClick()
        compose.runOnIdle { assertEquals(RoundCameraState.IDLE, controller.get().state) }
        assertTrue(output.get() == null)
    }

    @Test
    fun voiceModeRecordsPlayableAac() {
        val context = compose.activity.applicationContext
        assumeTrue(context.packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE))
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        automation.grantRuntimePermission(context.packageName, Manifest.permission.RECORD_AUDIO)
        val recorder = VoiceRecorder(context) { error("Microphone permission was granted") }
        try {
            compose.runOnIdle { assertTrue(recorder.begin()) }
            Thread.sleep(1_500)
            val file = checkNotNull(compose.runOnIdle { recorder.finish() })
            try {
                assertTrue(file.length() > 0)
                val extractor = MediaExtractor()
                try {
                    extractor.setDataSource(file.absolutePath)
                    assertEquals(1, extractor.trackCount)
                    assertEquals("audio/mp4a-latm", extractor.getTrackFormat(0).getString(MediaFormat.KEY_MIME))
                } finally {
                    extractor.release()
                }
            } finally {
                file.delete()
            }
        } finally {
            compose.runOnIdle { recorder.cancel() }
        }
    }

    private fun openAndPlay(label: String) {
        compose.onNodeWithContentDescription(label, substring = true).performClick()
        compose.waitUntil(20_000) { compose.onAllNodesWithText("00:01").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Назад").performClick()
    }

    private fun serveVideo(bytes: ByteArray, block: (String, AtomicInteger) -> Unit) {
        val requests = AtomicInteger()
        ServerSocket(0, 8, InetAddress.getByName("127.0.0.1")).use { server ->
            val worker = thread(name = "test-video-http", isDaemon = true) {
                try {
                    while (!server.isClosed) {
                        server.accept().use socketUse@{ socket ->
                            socket.soTimeout = 5_000
                            val input = socket.getInputStream().bufferedReader(Charsets.US_ASCII)
                            val request = input.readLine() ?: return@socketUse
                            var range: String? = null
                            while (true) {
                                val header = input.readLine().orEmpty()
                                if (header.isEmpty()) break
                                if (header.startsWith("Range: bytes=", ignoreCase = true)) range = header.substringAfter('=')
                            }
                            val start = range?.substringBefore('-')?.toIntOrNull()?.coerceIn(0, bytes.lastIndex) ?: 0
                            val end = range?.substringAfter('-')?.toIntOrNull()?.coerceIn(start, bytes.lastIndex) ?: bytes.lastIndex
                            val length = end - start + 1
                            val out = socket.getOutputStream()
                            val status = if (range == null) "200 OK" else "206 Partial Content"
                            val contentRange = if (range == null) "" else "Content-Range: bytes $start-$end/${bytes.size}\r\n"
                            out.write(
                                ("HTTP/1.1 $status\r\nContent-Type: video/mp4\r\nContent-Length: $length\r\n" +
                                    "Accept-Ranges: bytes\r\n${contentRange}Connection: close\r\n\r\n").toByteArray(Charsets.US_ASCII)
                            )
                            if (!request.startsWith("HEAD ")) {
                                out.write(bytes, start, length)
                                requests.incrementAndGet()
                            }
                            out.flush()
                        }
                    }
                } catch (error: SocketException) {
                    if (!server.isClosed) throw error
                }
            }
            try {
                block("http://127.0.0.1:${server.localPort}/note.mp4", requests)
            } finally {
                server.close()
                worker.join(6_000)
            }
        }
    }

    private fun assertTracks(context: Context, file: File) {
        assertTrue(file.length() > 0)
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, android.net.Uri.fromFile(file), null)
            val tracks = (0 until extractor.trackCount).map(extractor::getTrackFormat)
            val video = tracks.find { it.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
            val audio = tracks.find { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
            assertNotNull(video)
            assertNotNull(audio)
            assertTrue(checkNotNull(video).getLong(MediaFormat.KEY_DURATION) >= 500_000)
        } finally {
            extractor.release()
        }
    }
}
