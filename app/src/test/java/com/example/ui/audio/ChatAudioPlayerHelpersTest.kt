package com.example.ui.audio

import com.example.ui.Message
import com.example.ui.UserAccount
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
class ChatAudioPlayerHelpersTest {

    @Test
    fun parsesVoiceNoteAndAudioFileMessagesWithPrePlaybackDuration() {
        val voiceDoc = JSONObject().apply {
            put("type", "voice")
            put("title", "Голосовое сообщение")
            put("durationSec", 17)
            put("uri", "https://example.com/voice.m4a")
            put("mimeType", "audio/mp4")
        }.toString()
        val voiceMsg = Message(
            id = "m_voice",
            chatId = "c1",
            senderId = "u1",
            text = "",
            audioPath = "https://example.com/voice.m4a",
            mediaType = "voice",
            documentData = voiceDoc
        )
        assertTrue(ChatAudioItem.isAudioOrVoiceMessage(voiceMsg))
        assertTrue(ChatAudioItem.isVoiceNoteMessage(voiceMsg))
        val parsedVoice = ChatAudioItem.fromMessage(voiceMsg, senderName = "Вы", isMe = true)
        assertNotNull(parsedVoice)
        assertTrue(parsedVoice!!.isVoiceNote)
        assertEquals(17_000L, parsedVoice.durationMs)
        assertEquals("00:17", formatVoiceTimer(parsedVoice.durationMs))

        val trackDoc = JSONObject().apply {
            put("type", "telegram_sound")
            put("title", "heal")
            put("artist", "rivoices")
            put("duration", "3:44")
            put("uri", "https://example.com/heal.mp3")
            put("mimeType", "audio/mpeg")
        }.toString()
        val trackMsg = Message(
            id = "m_track",
            chatId = "c1",
            senderId = "u2",
            text = "",
            audioPath = "https://example.com/heal.mp3",
            mediaType = "audio",
            documentData = trackDoc
        )
        assertTrue(ChatAudioItem.isAudioOrVoiceMessage(trackMsg))
        assertFalse(ChatAudioItem.isVoiceNoteMessage(trackMsg))
        val parsedTrack = ChatAudioItem.fromMessage(trackMsg, senderName = "Алекс", isMe = false)
        assertNotNull(parsedTrack)
        assertFalse(parsedTrack!!.isVoiceNote)
        assertEquals("heal", parsedTrack.displayTitle)
        assertEquals("rivoices", parsedTrack.displayArtist)
        assertEquals(224_000L, parsedTrack.durationMs)
        assertEquals("3:44", formatAudioTrackTimer(parsedTrack.durationMs))
    }

    @Test
    fun formatsTimersSpeedCycleAndRussianToasts() {
        assertEquals("00:00", formatVoiceTimer(0L))
        assertEquals("00:05", formatVoiceTimer(5_000L))
        assertEquals("01:02", formatVoiceTimer(62_000L))

        assertEquals("0:00", formatAudioTrackTimer(0L))
        assertEquals("0:41", formatAudioTrackTimer(41_000L))
        assertEquals("3:44", formatAudioTrackTimer(224_000L))
        assertEquals("1:02:15", formatAudioTrackTimer(3_735_000L))

        val s1 = nextAudioSpeed(1f)
        assertEquals(1.5f, s1, 0.01f)
        assertEquals("1.5X", formatAudioSpeedLabel(s1))
        assertEquals("Звук будет проигрываться быстрее.", formatAudioSpeedToast(s1))

        val s2 = nextAudioSpeed(s1)
        assertEquals(2f, s2, 0.01f)
        assertEquals("2X", formatAudioSpeedLabel(s2))
        assertEquals("Звук будет проигрываться в два раза быстрее.", formatAudioSpeedToast(s2))

        val s3 = nextAudioSpeed(s2)
        assertEquals(1f, s3, 0.01f)
        assertEquals("1X", formatAudioSpeedLabel(s3))
        assertEquals("Звук будет проигрываться с обычной скоростью.", formatAudioSpeedToast(s3))
    }

    @Test
    fun resolvesPlaylistNavigationAcrossRepeatModes() {
        assertEquals(1, resolveNextAudioTrackIndex(0, 3, AudioRepeatMode.OFF, userInitiated = false))
        assertEquals(-1, resolveNextAudioTrackIndex(2, 3, AudioRepeatMode.OFF, userInitiated = false))
        assertEquals(0, resolveNextAudioTrackIndex(2, 3, AudioRepeatMode.ALL, userInitiated = false))
        assertEquals(2, resolveNextAudioTrackIndex(2, 3, AudioRepeatMode.ONE, userInitiated = false))
        assertEquals(0, resolveNextAudioTrackIndex(2, 3, AudioRepeatMode.ONE, userInitiated = true))
        assertEquals(2, resolvePreviousAudioTrackIndex(0, 3))
        assertEquals(1, resolvePreviousAudioTrackIndex(2, 3))
    }

    @Test
    fun waveformGeneratorIsDeterministicAndBounded() {
        val a = generateDeterministicWaveform("msg_123", 40)
        val b = generateDeterministicWaveform("msg_123", 40)
        assertEquals(40, a.size)
        assertEquals(a, b)
        assertTrue(a.all { it in 0.12f..1.0f })
    }

    @Test
    fun formatsForwardHeadingsForAudioVoiceAndMixedMessages() {
        val audioMsg = Message(
            id = "a1", chatId = "c", senderId = "u", text = "", mediaType = "audio",
            documentData = """{"type":"telegram_sound","title":"heal","artist":"rivoices"}"""
        )
        val voiceMsg = Message(
            id = "v1", chatId = "c", senderId = "u", text = "", mediaType = "voice",
            documentData = """{"type":"voice","durationSec":12}"""
        )
        val textMsg = Message(id = "t1", chatId = "c", senderId = "u", text = "Привет")

        assertEquals("Переслать 1 аудиофайл", formatForwardHeadingForMessages(listOf(audioMsg)))
        assertEquals("Переслать 2 аудиофайла", formatForwardHeadingForMessages(listOf(audioMsg, audioMsg)))
        assertEquals("Переслать 1 голосовое сообщение", formatForwardHeadingForMessages(listOf(voiceMsg)))
        assertEquals("Переслать 2 сообщения", formatForwardHeadingForMessages(listOf(audioMsg, textMsg)))
    }

    @Test
    fun resolvesForwardedSenderAvatarUrlWithPriority() {
        val me = UserAccount(
            id = "me",
            username = "me",
            displayName = "Я",
            profilePicUrl = "https://example.com/me.jpg"
        )
        val msgWithDocAvatar = Message(
            id = "f1",
            chatId = "c",
            senderId = "other",
            text = "",
            isForwarded = true,
            forwardOriginalSenderId = "me",
            forwardOriginalSenderName = "Я",
            senderAvatarUrl = "https://example.com/fallback.jpg",
            documentData = """{"type":"audio","forwardSenderAvatarUrl":"https://example.com/doc_avatar.jpg"}"""
        )
        assertEquals(
            "https://example.com/doc_avatar.jpg",
            resolveForwardedSenderAvatarUrl(msgWithDocAvatar, activeAccount = me)
        )

        val msgWithAccountAvatar = msgWithDocAvatar.copy(documentData = """{"type":"audio"}""")
        assertEquals(
            "https://example.com/me.jpg",
            resolveForwardedSenderAvatarUrl(msgWithAccountAvatar, activeAccount = me)
        )
    }
}
