package com.example.media

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ui.Message
import com.example.ui.components.LightboxMediaItem
import com.example.ui.components.VideoPipController
import com.example.ui.components.extractLightboxMediaItem
import com.example.ui.components.formatLightboxTimestamp
import com.example.ui.components.formatVideoClock
import com.example.ui.components.resolveBestMediaUri
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
class ChatVideoTransferAndPlayerTest {

    @After
    fun tearDown() {
        VideoPipController.close()
    }

    @Test
    fun resolveBestMediaUri_prefersRemoteUrlWhenSenderLocalFileMissingOnRecipient() {
        val remoteUrl = "https://firebasestorage.googleapis.com/v0/b/app/o/chats%2Fc1%2Fvideos%2Fdemo.mp4?alt=media"
        val docData = JSONObject().apply {
            put("localUri", "file:///data/user/0/sender.app/files/sent_videos/demo.mp4")
            put("uri", remoteUrl)
            put("storagePath", "chats/c1/videos/demo.mp4")
        }.toString()

        val resolvedRecipient = resolveBestMediaUri(
            mediaPath = remoteUrl,
            documentData = docData,
            localExistsCheck = { false }
        )
        assertEquals(remoteUrl, resolvedRecipient)

        val resolvedSender = resolveBestMediaUri(
            mediaPath = remoteUrl,
            documentData = docData,
            localExistsCheck = { path -> path.endsWith("sent_videos/demo.mp4") }
        )
        assertEquals("file:///data/user/0/sender.app/files/sent_videos/demo.mp4", resolvedSender)
    }

    @Test
    fun resolveBestMediaUri_ignoresSyntheticUnreachableHostAndUsesValidMediaPath() {
        val validUrl = "https://firebasestorage.googleapis.com/v0/b/real/o/video.mp4"
        val docData = JSONObject().apply {
            put("localUri", "/nonexistent/sender/video.mp4")
            put("uri", "https://neon-messenger.appspot.com/fake.mp4")
        }.toString()

        val resolved = resolveBestMediaUri(
            mediaPath = validUrl,
            documentData = docData,
            localExistsCheck = { false }
        )
        assertEquals(validUrl, resolved)
    }

    @Test
    fun extractLightboxMediaItem_parsesVideoMetadataDurationThumbAndStoragePath() {
        val remoteUrl = "https://firebasestorage.googleapis.com/v0/b/app/o/chats%2Fc1%2Fvideos%2Fclip.mp4"
        val docData = JSONObject().apply {
            put("uri", remoteUrl)
            put("localUri", "file:///sender_only/clip.mp4")
            put("storagePath", "chats/c1/videos/clip.mp4")
            put("name", "vacation.mp4")
            put("size", 12_500_000L)
            put("mimeType", "video/mp4")
            put("durationMs", 102_000L)
            put("duration", "1:42")
            put("thumbBase64", "AAAA")
            put("videoMuted", true)
            put("isSpoiler", true)
            put("groupId", "alb_42")
        }.toString()

        val msg = Message(
            id = "m_vid_1",
            chatId = "chat_1",
            senderId = "user_sender",
            text = "та норм вроди, вот чо я сделал",
            timestamp = 1_700_000_000_000L,
            mediaPath = remoteUrl,
            mediaType = "video",
            documentData = docData
        )

        val item = extractLightboxMediaItem(msg, senderDisplayName = "Maxim", isMe = false)
        assertNotNull(item)
        item!!
        assertTrue(item.isVideo)
        assertEquals("vacation.mp4", item.fileName)
        assertEquals(12_500_000L, item.sizeBytes)
        assertEquals(102_000L, item.durationMs)
        assertEquals("1:42", item.videoDuration)
        assertEquals("AAAA", item.thumbBase64)
        assertEquals("chats/c1/videos/clip.mp4", item.storagePath)
        assertTrue(item.initialMuted)
        assertTrue(item.isSpoiler)
        assertEquals("alb_42", item.groupId)
        assertEquals("Maxim", item.senderName)
        assertEquals("та норм вроди, вот чо я сделал", item.caption)
    }

    @Test
    fun extractLightboxMediaItem_derivesVideoDurationFromTrimRange() {
        val docData = JSONObject().apply {
            put("uri", "https://example.com/trimmed.mp4")
            put("mimeType", "video/mp4")
            put("trimStartMs", 10_000L)
            put("trimEndMs", 75_000L)
        }.toString()

        val msg = Message(
            id = "m_trim",
            chatId = "chat_1",
            senderId = "u1",
            text = "",
            mediaPath = "https://example.com/trimmed.mp4",
            mediaType = "video",
            documentData = docData
        )

        val item = extractLightboxMediaItem(msg)
        assertNotNull(item)
        assertEquals("1:05", item!!.videoDuration)
        assertEquals(65_000L, item.durationMs)
    }

    @Test
    fun videoUploadResult_toDocumentJson_dropsOversizedThumbToStayWithinFirestoreLimit() {
        val oversizedThumb = "A".repeat(4200)
        val result = VideoUploadResult(
            downloadUrl = "https://firebasestorage.googleapis.com/v0/b/app/o/video.mp4",
            localUri = "file:///local/video.mp4",
            storagePath = "chats/c1/videos/video.mp4",
            fileName = "video.mp4",
            metadata = VideoMetadataInfo(
                durationMs = 45_000L,
                durationText = "0:45",
                width = 1080,
                height = 1920,
                sizeBytes = 5_242_880L,
                mimeType = "video/mp4",
                thumbBase64 = oversizedThumb
            ),
            isUploadedToCloud = true
        )

        val jsonStr = result.toDocumentJson(isHd = true, videoMuted = true)
        assertTrue("Document JSON must fit under 3800 chars, was ${jsonStr.length}", jsonStr.length <= 3800)
        val parsed = JSONObject(jsonStr)
        assertFalse("Oversized thumbBase64 should be dropped", parsed.has("thumbBase64"))
        assertEquals("chats/c1/videos/video.mp4", parsed.getString("storagePath"))
        assertEquals(45_000L, parsed.getLong("durationMs"))
    }

    @Test
    fun videoTransferManager_formatsDurationsAndFileSizes() {
        assertEquals("", ChatVideoTransferManager.formatDurationMs(0L))
        assertEquals("0:01", ChatVideoTransferManager.formatDurationMs(500L))
        assertEquals("1:42", ChatVideoTransferManager.formatDurationMs(102_000L))
        assertEquals("1:01:05", ChatVideoTransferManager.formatDurationMs(3_665_000L))

        assertEquals("512 Б", ChatVideoTransferManager.formatFileSize(512L))
        assertEquals("10 КБ", ChatVideoTransferManager.formatFileSize(10_240L))
        assertTrue(ChatVideoTransferManager.formatFileSize(12L * 1024L * 1024L).contains("МБ"))
        assertTrue(ChatVideoTransferManager.formatFileSize(2L * 1024L * 1024L * 1024L).contains("ГБ"))
    }

    @Test
    fun videoTransferManager_findsExistingCachedVideoFileByStoragePath() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val storagePath = "chats/c_test/videos/cached_clip.mp4"
        val cachedFile = ChatVideoTransferManager.getVideoCacheFile(context, storagePath)
        cachedFile.parentFile?.mkdirs()
        cachedFile.writeBytes(byteArrayOf(1, 2, 3, 4))

        try {
            val found = ChatVideoTransferManager.findExistingLocalOrCachedFile(
                context = context,
                videoUrl = "https://example.com/different-url.mp4",
                storagePath = storagePath
            )
            assertNotNull(found)
            assertEquals(cachedFile.absolutePath, found!!.absolutePath)
        } finally {
            cachedFile.delete()
        }
    }

    @Test
    fun videoPipController_managesMinimizePlaybackExpandAndCloseLifecycle() {
        val item = LightboxMediaItem(
            messageId = "vid_pip_1",
            imageUrl = "https://example.com/clip.mp4",
            senderName = "Maxim",
            isVideo = true,
            videoDuration = "1:42",
            durationMs = 102_000L
        )

        assertNull(VideoPipController.session.value)

        VideoPipController.minimizeFromViewer(
            item = item,
            allItems = listOf(item),
            itemIndex = 0,
            chatTitle = "Maxim Igorevich",
            chats = emptyList(),
            savedMessagesChatId = "saved",
            channelShareLink = "",
            positionMs = 15_000L,
            durationMs = 102_000L,
            isMuted = false,
            playbackSpeed = 1.5f,
            onReply = null,
            onShowInChat = null,
            onDelete = null,
            onForwardItems = null
        )

        val minimized = VideoPipController.session.value!!
        assertEquals("vid_pip_1", minimized.item.messageId)
        assertEquals(15_000L, minimized.positionMs)
        assertEquals(1.5f, minimized.playbackSpeed)
        assertTrue(minimized.isPlaying)
        assertFalse(minimized.isMuted)
        assertFalse(minimized.isExpandedFromPip)

        VideoPipController.updatePlaybackPosition(positionMs = 24_500L, durationMs = 102_000L)
        VideoPipController.toggleMuted()
        VideoPipController.togglePlaying()

        val updated = VideoPipController.session.value!!
        assertEquals(24_500L, updated.positionMs)
        assertTrue(updated.isMuted)
        assertFalse(updated.isPlaying)

        VideoPipController.expandToFullscreen()
        assertTrue(VideoPipController.session.value!!.isExpandedFromPip)

        VideoPipController.close()
        assertNull(VideoPipController.session.value)
    }

    @Test
    fun videoClockAndTimestampFormatters_renderExpectedStrings() {
        assertEquals("00:00", formatVideoClock(0L))
        assertEquals("01:42", formatVideoClock(102_000L))
        assertEquals("1:01:05", formatVideoClock(3_665_000L))

        assertEquals("сегодня", formatLightboxTimestamp(0L))
        val todayText = formatLightboxTimestamp(System.currentTimeMillis())
        assertTrue("Expected today timestamp prefix, got: $todayText", todayText.startsWith("сегодня в "))
    }
}
