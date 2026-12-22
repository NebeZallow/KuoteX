package com.example.media

import com.example.ui.Message
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
class VideoNoteMediaTest {

    @Test
    fun recipientUsesSharedVideoInsteadOfSendersFile() {
        val received = message(
            mediaPath = "file:///sender/cache/recording.mp4",
            data = """{"type":"video_note","uri":"https://media.example.test/note.mp4","durationMs":4321,"thumbBase64":"preview"}"""
        )

        assertTrue(VideoNoteMedia.matches(received))
        val note = VideoNoteMedia.from(received)
        assertEquals("https://media.example.test/note.mp4", note.source)
        assertEquals("0:04", note.duration)
        assertEquals("preview", note.thumbnail)
        assertFalse(note.muted)
    }

    @Test
    fun migratedNoteCanUseStoragePathAndRetainsPlaybackMetadata() {
        val forwarded = message(
            type = null,
            data = """{"isRound":true,"storagePath":"attachments/chat/note.mp4","duration":"0:09","trimStartMs":1200,"trimEndMs":10400,"videoMuted":true}"""
        )

        assertTrue(VideoNoteMedia.matches(forwarded))
        val note = VideoNoteMedia.from(forwarded)
        assertNull(note.source)
        assertEquals("attachments/chat/note.mp4", note.storagePath)
        assertEquals("0:09", note.duration)
        assertEquals(1200L, note.trimStartMs)
        assertEquals(10400L, note.trimEndMs)
        assertTrue(note.muted)
    }

    @Test
    fun ordinaryVideoAndEmojiTextDoNotOpenAsNotes() {
        assertFalse(VideoNoteMedia.matches(message(type = "video", data = """{"type":"video","isRound":false}""")))
        assertFalse(VideoNoteMedia.matches(message(type = null).copy(text = "📹 Видеосообщение")))
    }

    @Test
    fun recordingWithoutMediaDoesNotResolveToAPlaceholder() {
        val note = VideoNoteMedia.from(message(data = "invalid json"))

        assertNull(note.source)
        assertNull(note.storagePath)
        assertEquals("", note.duration)
    }

    private fun message(type: String? = "video_note", mediaPath: String? = null, data: String? = null) =
        Message(id = "note", senderId = "sender", text = "", mediaPath = mediaPath, mediaType = type, documentData = data)
}
