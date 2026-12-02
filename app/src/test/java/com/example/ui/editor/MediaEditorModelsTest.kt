package com.example.ui.editor

import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class MediaEditorModelsTest {

    @Test
    fun evaluateCurve_identityCurve_preservesInput() {
        val identity = listOf(0f, 0.25f, 0.50f, 0.75f, 1f)
        for (step in 0..10) {
            val x = step / 10f
            val y = MediaEditorMath.evaluateCurve(identity, x)
            assertEquals("Identity at x=$x", x, y, 0.02f)
        }
    }

    @Test
    fun evaluateCurve_liftedMidtones_raisesMidpointAndClampsBounds() {
        val lifted = listOf(0f, 0.38f, 0.72f, 0.88f, 1f)
        val mid = MediaEditorMath.evaluateCurve(lifted, 0.5f)
        assertEquals(0.72f, mid, 0.001f)
        assertEquals(0f, MediaEditorMath.evaluateCurve(lifted, -0.2f), 0.001f)
        assertEquals(1f, MediaEditorMath.evaluateCurve(lifted, 1.4f), 0.001f)
    }

    @Test
    fun buildCombinedChannelLut_identityAndModified_produceValid256Entries() {
        val identity = listOf(0f, 0.25f, 0.50f, 0.75f, 1f)
        val identityLut = MediaEditorMath.buildCombinedChannelLut(identity, identity)
        assertEquals(256, identityLut.size)
        assertEquals(0, identityLut[0])
        assertEquals(255, identityLut[255])

        val boostedRed = listOf(0.10f, 0.40f, 0.65f, 0.85f, 1f)
        val boostedLut = MediaEditorMath.buildCombinedChannelLut(identity, boostedRed)
        assertTrue(boostedLut[128] > identityLut[128])
        assertTrue(boostedLut.all { it in 0..255 })
    }

    @Test
    fun buildTuneColorMatrixValues_neutralAndModified_behavesPredictably() {
        val neutralMatrix = MediaEditorMath.buildTuneColorMatrixValues(MediaTuneState())
        assertEquals(20, neutralMatrix.size)
        assertEquals(1f, neutralMatrix[0], 0.001f)
        assertEquals(1f, neutralMatrix[6], 0.001f)
        assertEquals(1f, neutralMatrix[12], 0.001f)
        assertEquals(1f, neutralMatrix[18], 0.001f)

        val warmContrastMatrix = MediaEditorMath.buildTuneColorMatrixValues(
            MediaTuneState(exposure = 50f, contrast = 40f, warmth = 60f)
        )
        assertTrue(warmContrastMatrix[0] > warmContrastMatrix[12])
    }

    @Test
    fun mediaItemDraft_pushUndoAndClearAllMarkup_tracksHistoryAccurately() {
        val src = MediaSourceItem(
            id = "test_photo_1",
            uri = Uri.EMPTY,
            displayName = "photo.jpg",
            isVideo = false,
            width = 1080,
            height = 1920,
            sizeBytes = 2_000_000L
        )
        var draft = MediaItemDraft(source = src)
        assertFalse(draft.canUndo)
        assertFalse(draft.hasAnyChanges)

        val stroke = BrushStrokeItem(
            normalizedPoints = listOf(Offset(0.1f, 0.1f), Offset(0.5f, 0.5f)),
            colorArgb = 0xFFFF0000.toInt(),
            strokeWidthNorm = 0.02f,
            toolType = BrushToolType.PEN
        )
        draft = draft.pushSnapshot(draft.snapshot.copy(strokes = listOf(stroke)))
        assertTrue(draft.canUndo)
        assertTrue(draft.hasAnyChanges)
        assertEquals(1, draft.snapshot.strokes.size)

        val blurSnapshot = draft.snapshot.copy(
            blur = BlurRegionState(mode = GradientBlurMode.RADIAL, intensity = 0.8f)
        )
        draft = draft.pushSnapshot(blurSnapshot)
        assertTrue(draft.snapshot.blur.isActive)

        draft = draft.clearAllMarkup()
        assertTrue(draft.snapshot.strokes.isEmpty())
        assertFalse(draft.snapshot.blur.isActive)

        draft = draft.undo()
        assertTrue(draft.snapshot.blur.isActive)
        assertEquals(1, draft.snapshot.strokes.size)

        draft = draft.undo()
        assertFalse(draft.snapshot.blur.isActive)
        assertEquals(1, draft.snapshot.strokes.size)

        draft = draft.undo()
        assertTrue(draft.snapshot.strokes.isEmpty())
        assertFalse(draft.canUndo)
    }

    @Test
    fun metadataAndVideoState_formatsDimensionsDurationAndTrimmedSize() {
        val videoSrc = MediaSourceItem(
            id = "video_1",
            uri = Uri.EMPTY,
            displayName = "clip.mp4",
            isVideo = true,
            width = 1280,
            height = 720,
            sizeBytes = 10L * 1024L * 1024L,
            durationMs = 60_000L
        )
        val draft = MediaItemDraft(
            source = videoSrc,
            videoState = VideoEditState(
                durationMs = 60_000L,
                trimStartMs = 10_000L,
                trimEndMs = 40_000L,
                isMuted = true,
                qualityLevel = 0.8f
            )
        )
        assertTrue(draft.videoState.isTrimmed)
        assertTrue(draft.videoState.isHdQuality)
        assertEquals(30_000L, draft.videoState.effectiveDurationMs)
        assertEquals("0:30", MediaEditorMath.formatDurationMinSec(draft.videoState.effectiveDurationMs))

        val metaLine = MediaEditorMath.formatMediaMetadataLine(draft, BatchSendOptions())
        assertTrue(metaLine.startsWith("1280x720, 0:30, ~"))
    }

    @Test
    fun resolveBestMediaUri_prefersExistingLocalUriOverSyntheticBucketUrl() {
        val tempFile = java.io.File.createTempFile("kuotex_test_", ".jpg")
        try {
            tempFile.writeBytes(byteArrayOf(1, 2, 3, 4))
            val localUri = android.net.Uri.fromFile(tempFile).toString()
            val syntheticRemote = "https://firebasestorage.googleapis.com/v0/b/neon-messenger.appspot.com/o/photos%2Ftest.jpg"
            val docJson = org.json.JSONObject().apply {
                put("uri", syntheticRemote)
                put("localUri", localUri)
                put("mimeType", "image/jpeg")
                put("groupId", "album_1")
            }.toString()

            val resolved = com.example.ui.components.resolveBestMediaUri(syntheticRemote, docJson)
            assertEquals(localUri, resolved)

            val msg = com.example.ui.Message(
                id = "m1",
                senderId = "u1",
                text = "",
                mediaPath = syntheticRemote,
                mediaType = "image",
                documentData = docJson
            )
            val lightboxItem = com.example.ui.components.extractLightboxMediaItem(msg, "Alex", isMe = true)
            assertEquals(localUri, lightboxItem?.imageUrl)
            assertEquals("album_1", lightboxItem?.groupId)

            val replyMeta = com.example.ui.components.extractReplyMediaMeta(msg)
            assertEquals(localUri, replyMeta?.thumbUrl)
            assertEquals("Альбом", replyMeta?.summaryLabel)
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun groupChatMessagesIntoEntries_groupsConsecutiveAlbumItemsWithCapTen() {
        fun photoMsg(id: String, groupId: String? = null): com.example.ui.Message {
            val doc = org.json.JSONObject().apply {
                put("uri", "file:///tmp/$id.jpg")
                put("mimeType", "image/jpeg")
                if (!groupId.isNullOrBlank()) put("groupId", groupId)
            }.toString()
            return com.example.ui.Message(
                id = id,
                senderId = "u1",
                text = "",
                mediaPath = "file:///tmp/$id.jpg",
                mediaType = "image",
                documentData = doc
            )
        }

        val list = buildList {
            add(com.example.ui.Message(id = "txt0", senderId = "u1", text = "Hello"))
            repeat(12) { idx -> add(photoMsg("alb_${idx}", "g_abc")) }
            add(photoMsg("single_g", "g_single"))
            add(photoMsg("plain"))
        }

        val entries = com.example.ui.groupChatMessagesIntoEntries(list)
        assertEquals(5, entries.size)
        assertTrue(entries[0] is com.example.ui.ChatTimelineEntry.Single)
        val firstAlbum = entries[1] as com.example.ui.ChatTimelineEntry.Album
        assertEquals(10, firstAlbum.messages.size)
        val secondAlbum = entries[2] as com.example.ui.ChatTimelineEntry.Album
        assertEquals(2, secondAlbum.messages.size)
        assertTrue(entries[3] is com.example.ui.ChatTimelineEntry.Single)
        assertTrue(entries[4] is com.example.ui.ChatTimelineEntry.Single)
    }

    @Test
    fun extendedMediaTuneState_tracksFadeGrainSharpenAndTint() {
        val neutral = MediaTuneState()
        assertFalse(neutral.isModified)

        val faded = MediaTuneState(fade = 40f)
        assertTrue(faded.isModified)
        val fadedMatrix = MediaEditorMath.buildTuneColorMatrixValues(faded)
        assertTrue(fadedMatrix[4] > 0f)

        val tinted = MediaTuneState(shadowsTintColor = 0xFF3E8CFF.toInt(), grain = 25f, sharpen = 30f)
        assertTrue(tinted.isModified)
    }

    @Test
    fun customImageSticker_roundTripsImagePathThroughDocumentJson() {
        val sticker = com.example.ui.media.StickerItem(
            id = "cutout_1",
            emoji = "✨",
            label = "Мой стикер",
            tags = listOf("стикер"),
            bgColorHex = 0xFF000000L,
            accentColorHex = 0xFF8B5CF6L,
            isAnimated = false,
            imagePath = "/data/user/0/com.example/files/custom_stickers/sticker_1.png"
        )
        val json = com.example.ui.media.MediaExpressionManager.buildStickerDocumentData("custom", sticker)
        val msg = com.example.ui.Message(
            id = "s1",
            senderId = "u1",
            text = "✨",
            mediaType = "sticker",
            documentData = json
        )
        val parsed = com.example.ui.media.MediaExpressionManager.parseStickerFromMessage(msg)
        assertEquals("/data/user/0/com.example/files/custom_stickers/sticker_1.png", parsed?.imagePath)
    }
}
