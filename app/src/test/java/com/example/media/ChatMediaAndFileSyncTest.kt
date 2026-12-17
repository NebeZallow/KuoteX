package com.example.media

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.data.FirebaseStorageUploadResult
import com.example.data.repository.FirestoreChatRepositoryImpl
import com.example.ui.Message
import com.example.ui.attachments.SoundAttachmentPayload
import com.example.ui.attachments.parseFileDocumentData
import com.example.ui.components.resolveBestMediaUri
import com.example.utils.ImageCompressionPreset
import com.example.utils.ImageCompressionResult
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
class ChatMediaAndFileSyncTest {

    @Test
    fun fileTransferManager_infersMimeTypesAndClassifiesMediaFiles() {
        assertEquals("application/pdf", ChatFileTransferManager.inferMimeType("contract.pdf", ""))
        assertEquals("audio/mpeg", ChatFileTransferManager.inferMimeType("track.mp3", "application/octet-stream"))
        assertEquals("image/png", ChatFileTransferManager.inferMimeType("photo.png", null))
        assertEquals("video/mp4", ChatFileTransferManager.inferMimeType("clip.mp4", ""))

        assertTrue(ChatFileTransferManager.isImageMimeOrName("image/jpeg", "raw.bin"))
        assertTrue(ChatFileTransferManager.isImageMimeOrName("application/octet-stream", "IMG_001.webp"))
        assertFalse(ChatFileTransferManager.isImageMimeOrName("application/pdf", "doc.pdf"))

        assertTrue(ChatFileTransferManager.isVideoMimeOrName("video/mp4", "raw"))
        assertTrue(ChatFileTransferManager.isVideoMimeOrName("", "movie.mov"))
        assertFalse(ChatFileTransferManager.isVideoMimeOrName("audio/mpeg", "song.mp3"))

        assertTrue(ChatFileTransferManager.isAudioMimeOrName("audio/flac", "song"))
        assertTrue(ChatFileTransferManager.isAudioMimeOrName("application/octet-stream", "voice_mix.m4a"))
        assertFalse(ChatFileTransferManager.isAudioMimeOrName("application/zip", "archive.zip"))
    }

    @Test
    fun fileUploadResult_toDocumentJson_capsSizeWithinFirestoreLimit() {
        val oversizedThumb = "B".repeat(4200)
        val result = FileUploadResult(
            downloadUrl = "https://firebasestorage.googleapis.com/v0/b/app/o/chats%2Fc1%2Ffiles%2Fraw.png?alt=media",
            localUri = "file:///sender/sent_files/raw.png",
            storagePath = "chats/c1/files/raw.png",
            fileName = "raw.png",
            sizeBytes = 2_450_000L,
            mimeType = "image/png",
            width = 1920,
            height = 1080,
            thumbBase64 = oversizedThumb,
            isUploadedToCloud = true
        )

        val jsonStr = result.toDocumentJson(isSpoiler = true)
        assertTrue("Document JSON must fit <= 3800 chars, was ${jsonStr.length}", jsonStr.length <= 3800)
        val parsed = JSONObject(jsonStr)
        assertFalse(parsed.has("thumbBase64"))
        assertEquals("chats/c1/files/raw.png", parsed.getString("storagePath"))
        assertEquals("image/png", parsed.getString("mimeType"))
        assertTrue(parsed.getBoolean("isSpoiler"))
    }

    @Test
    fun firebaseStorageUploadResult_toDocumentJson_preservesCompactThumbAndCapsOversizedPayload() {
        val fakeFile = File("/tmp/photo.jpg")
        val compression = ImageCompressionResult(
            originalUri = null,
            originalFileName = "holiday.jpg",
            originalSizeBytes = 1_500_000L,
            originalWidth = 2000,
            originalHeight = 1500,
            compressedFile = fakeFile,
            compressedUri = Uri.fromFile(fakeFile),
            compressedSizeBytes = 320_000L,
            compressedWidth = 1280,
            compressedHeight = 960,
            compressionRatioPercent = 78.6f,
            durationMs = 110L,
            presetUsed = ImageCompressionPreset.BALANCED_AUTO
        )

        val compact = FirebaseStorageUploadResult(
            downloadUrl = "https://firebasestorage.googleapis.com/v0/b/app/o/photo.jpg?alt=media",
            storagePath = "chats/c1/photos/photo.jpg",
            compressionResult = compression,
            uploadDurationMs = 250L,
            totalDurationMs = 360L,
            isCachedLocally = true,
            isUploadedToCloud = true,
            thumbBase64 = "SMALL_THUMB"
        )
        val compactJson = JSONObject(compact.toDocumentJson())
        assertEquals("SMALL_THUMB", compactJson.getString("thumbBase64"))
        assertEquals("chats/c1/photos/photo.jpg", compactJson.getString("storagePath"))

        val oversized = compact.copy(thumbBase64 = "X".repeat(4200))
        val boundedStr = oversized.toDocumentJson()
        assertTrue(boundedStr.length <= 3800)
        assertFalse(JSONObject(boundedStr).has("thumbBase64"))
    }

    @Test
    fun fileTransferManager_findsExistingCachedFileWhenSenderLocalUriMissing() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val storagePath = "chats/direct_a_b/files/123_spec.pdf"
        val target = ChatFileTransferManager.getFileCacheTarget(context, storagePath, "spec.pdf")
        target.parentFile?.mkdirs()
        target.writeBytes(byteArrayOf(10, 20, 30, 40))

        try {
            val found = ChatFileTransferManager.findExistingLocalOrCachedFile(
                context = context,
                fileUrl = "https://firebasestorage.googleapis.com/v0/b/app/o/spec.pdf",
                localUri = "file:///sender/only/spec.pdf",
                storagePath = storagePath,
                fileName = "spec.pdf"
            )
            assertNotNull(found)
            assertEquals(target.absolutePath, found!!.absolutePath)
        } finally {
            target.delete()
        }
    }

    @Test
    fun soundAttachmentPayload_roundTripsExtendedAndLegacyJson() {
        val extended = SoundAttachmentPayload(
            id = "track_9",
            title = "Midnight City",
            artist = "M83",
            durationSec = 243,
            uri = "https://firebasestorage.googleapis.com/v0/b/app/o/midnight.mp3?alt=media",
            isSoundEffect = false,
            viaInlineSounds = false,
            storagePath = "chats/direct_a_b/audio/midnight.mp3",
            localUri = "file:///sender/sent_audio/midnight.mp3",
            fileName = "midnight.mp3",
            sizeBytes = 4_120_000L,
            mimeType = "audio/mpeg"
        )

        val decoded = SoundAttachmentPayload.fromDocumentJson(extended.toDocumentJson())
        assertNotNull(decoded)
        decoded!!
        assertEquals("chats/direct_a_b/audio/midnight.mp3", decoded.storagePath)
        assertEquals("file:///sender/sent_audio/midnight.mp3", decoded.localUri)
        assertEquals("midnight.mp3", decoded.fileName)
        assertEquals(4_120_000L, decoded.sizeBytes)
        assertEquals("audio/mpeg", decoded.mimeType)

        val legacyJson = JSONObject().apply {
            put("type", "telegram_sound")
            put("trackId", "legacy_1")
            put("title", "Beep")
            put("artist", "SFX")
            put("durationSec", 2)
            put("uri", "file:///sound.wav")
            put("isSoundEffect", true)
            put("viaInlineSounds", false)
        }.toString()
        val legacyDecoded = SoundAttachmentPayload.fromDocumentJson(legacyJson)
        assertNotNull(legacyDecoded)
        assertEquals("", legacyDecoded!!.storagePath)
        assertEquals("audio/mpeg", legacyDecoded.mimeType)
    }

    @Test
    fun parseFileDocumentData_extractsFallbackMimeAndRemoteUriForRecipient() {
        val remoteUrl = "https://firebasestorage.googleapis.com/v0/b/app/o/photo_uncompressed.png"
        val msg = Message(
            id = "m_file_img",
            chatId = "direct_a_b",
            senderId = "a",
            text = "",
            mediaPath = remoteUrl,
            mediaType = "file",
            documentData = JSONObject().apply {
                put("uri", remoteUrl)
                put("localUri", "file:///sender/sent_files/photo_uncompressed.png")
                put("storagePath", "chats/direct_a_b/files/photo_uncompressed.png")
                put("name", "photo_uncompressed.png")
                put("size", 3_145_728L)
                put("mimeType", "application/octet-stream")
            }.toString()
        )

        val parsed = parseFileDocumentData(msg)
        assertEquals("image/png", parsed.mimeType)
        assertEquals("chats/direct_a_b/files/photo_uncompressed.png", parsed.storagePath)

        val bestUri = resolveBestMediaUri(msg.mediaPath, msg.documentData, localExistsCheck = { false })
        assertEquals(remoteUrl, bestUri)
    }

    @Test
    fun buildChatPreviewText_rendersHumanLabelsForEmptyCaptionAttachments() {
        assertEquals("📷 Фото", FirestoreChatRepositoryImpl.buildChatPreviewText("", "image", null, null))
        assertEquals("🎬 Видео", FirestoreChatRepositoryImpl.buildChatPreviewText("", "video", null, null))
        assertEquals("📹 Видеосообщение", FirestoreChatRepositoryImpl.buildChatPreviewText("", "video_note", null, null))
        assertEquals(
            "🎵 Synthwave",
            FirestoreChatRepositoryImpl.buildChatPreviewText(
                "",
                "audio",
                JSONObject().put("title", "Synthwave").toString(),
                "https://example.com/a.mp3"
            )
        )
        assertEquals(
            "📎 invoice.pdf",
            FirestoreChatRepositoryImpl.buildChatPreviewText(
                "",
                "file",
                JSONObject().put("name", "invoice.pdf").toString(),
                null
            )
        )
        assertEquals("Привет", FirestoreChatRepositoryImpl.buildChatPreviewText("Привет", "image", null, null))
    }

    @Test
    fun tokenUrlSurvivesLegacyLocalUrisAndOpensGif() {
        val url = "https://firebasestorage.googleapis.com/v0/b/demo/o/chat%2Fitem.gif?alt=media&token=abc"
        val legacy = JSONObject().put("uri", "file:///sender/image.gif")
            .put("localUri", "content://sender/image").put("mimeType", "image/gif")
            .put("groupId", "album").put("thumbBase64", "x".repeat(6100)).toString()
        val outgoing = com.example.data.repository.chatAttachment("gif", url, null, legacy, true)
        val json = JSONObject(outgoing.documentData!!)
        assertEquals(url, json.getString("uri"))
        assertFalse(json.has("localUri"))
        assertFalse(json.has("thumbBase64"))
        assertEquals("album", json.getString("groupId"))
        val received = com.example.data.repository.firestoreMessage("id", "direct_a_b", mapOf(
            "senderId" to "a", "timestamp" to 123L, "mediaType" to "gif",
            "mediaPath" to url, "documentData" to legacy
        ))!!
        assertEquals(url, com.example.ui.components.extractLightboxMediaItem(received)!!.imageUrl)
        assertEquals(url, resolveBestMediaUri(url, legacy))
        assertEquals(url, parseFileDocumentData(received.copy(mediaType = "file")).uri)
    }

    @Test
    fun recipientDownloadsAndReopensFileFromCache() = kotlinx.coroutines.runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val server = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
        val original = ByteArray(70_000) { it.toByte() }
        server.createContext("/file") { request ->
            if (request.requestURI.rawQuery == "alt=media&token=abc") {
                request.sendResponseHeaders(200, original.size.toLong())
                request.responseBody.use { it.write(original) }
            } else {
                request.sendResponseHeaders(403, -1)
                request.close()
            }
        }
        server.start()
        val url = "http://127.0.0.1:${server.address.port}/file?alt=media&token=abc"
        val file = try {
            requireNotNull(ChatFileTransferManager.ensureFileCached(context, "m1", url, fileName = "doc.pdf"))
        } finally {
            server.stop(0)
        }
        try {
            assertTrue(original.contentEquals(file.readBytes()))
            val reopened = ChatFileTransferManager.ensureFileCached(context, "m2", url, fileName = "doc.pdf")
            assertEquals(file, reopened)
        } finally {
            file.delete()
        }
    }
}
