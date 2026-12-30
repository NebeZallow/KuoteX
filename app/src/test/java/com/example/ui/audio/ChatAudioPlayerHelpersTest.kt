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

    @Test
    fun resolvesPlaylistNavigationAcrossAllPlaybackModes() {
        // NORMAL
        assertEquals(1, resolveNextPlaylistIndex(0, 3, AudioPlaybackMode.NORMAL, userInitiated = false))
        assertEquals(-1, resolveNextPlaylistIndex(2, 3, AudioPlaybackMode.NORMAL, userInitiated = false))
        assertEquals(0, resolveNextPlaylistIndex(2, 3, AudioPlaybackMode.NORMAL, userInitiated = true))
        assertEquals(2, resolvePreviousPlaylistIndex(0, 3, AudioPlaybackMode.NORMAL))

        // REPEAT_ONE
        assertEquals(1, resolveNextPlaylistIndex(1, 3, AudioPlaybackMode.REPEAT_ONE, userInitiated = false))
        assertEquals(2, resolveNextPlaylistIndex(1, 3, AudioPlaybackMode.REPEAT_ONE, userInitiated = true))

        // REPEAT_ALL
        assertEquals(0, resolveNextPlaylistIndex(2, 3, AudioPlaybackMode.REPEAT_ALL, userInitiated = false))
        assertEquals(1, resolvePreviousPlaylistIndex(2, 3, AudioPlaybackMode.REPEAT_ALL))

        // SHUFFLE avoids repeating the current index when size > 1
        assertEquals(
            1,
            resolveNextPlaylistIndex(0, 3, AudioPlaybackMode.SHUFFLE, userInitiated = false) { 0 }
        )
        assertEquals(
            2,
            resolveNextPlaylistIndex(0, 3, AudioPlaybackMode.SHUFFLE, userInitiated = false) { 2 }
        )

        // REVERSE walks backward and stops at 0 on auto-end, wraps on user tap
        assertEquals(1, resolveNextPlaylistIndex(2, 3, AudioPlaybackMode.REVERSE, userInitiated = false))
        assertEquals(-1, resolveNextPlaylistIndex(0, 3, AudioPlaybackMode.REVERSE, userInitiated = false))
        assertEquals(2, resolveNextPlaylistIndex(0, 3, AudioPlaybackMode.REVERSE, userInitiated = true))
        assertEquals(2, resolvePreviousPlaylistIndex(1, 3, AudioPlaybackMode.REVERSE))
        assertEquals(0, resolvePreviousPlaylistIndex(2, 3, AudioPlaybackMode.REVERSE))

        // Single item & empty playlist edge cases
        assertEquals(-1, resolveNextPlaylistIndex(0, 0, AudioPlaybackMode.REPEAT_ALL, userInitiated = true))
        assertEquals(0, resolveNextPlaylistIndex(0, 1, AudioPlaybackMode.REPEAT_ONE, userInitiated = false))
        assertEquals(0, resolveNextPlaylistIndex(0, 1, AudioPlaybackMode.REPEAT_ALL, userInitiated = false))
        assertEquals(-1, resolveNextPlaylistIndex(0, 1, AudioPlaybackMode.NORMAL, userInitiated = false))
    }

    @Test
    fun reordersAndFiltersPlaylistTracksSafely() {
        val t1 = ProfilePlaylistTrack(id = "1", title = "heal", artist = "rivoices", fileName = "heal.mp3")
        val t2 = ProfilePlaylistTrack(id = "2", title = "solace", artist = "SHIRO", fileName = "solace.mp3")
        val t3 = ProfilePlaylistTrack(id = "3", title = "Line 03:33", artist = "Ethereal Love", fileName = "line_0333.flac")
        val tracks = listOf(t1, t2, t3)

        assertEquals(listOf(t2, t3, t1), moveListItem(tracks, 0, 2))
        assertEquals(listOf(t3, t1, t2), moveListItem(tracks, 2, 0))
        assertEquals(tracks, moveListItem(tracks, 1, 1))
        assertEquals(tracks, moveListItem(tracks, -1, 2))
        assertEquals(tracks, moveListItem(tracks, 0, 99))

        assertEquals(tracks, filterPlaylistTracks(tracks, "   "))
        assertEquals(listOf(t2), filterPlaylistTracks(tracks, "shiro"))
        assertEquals(listOf(t1), filterPlaylistTracks(tracks, "HEAL"))
        assertEquals(listOf(t3), filterPlaylistTracks(tracks, "flac"))
        assertTrue(filterPlaylistTracks(tracks, "nonexistent").isEmpty())
    }

    @Test
    fun roundTripsProfilePlaylistJsonPreservingArtworkAndMetadata() {
        val original = listOf(
            ProfilePlaylistTrack(
                id = "m_1",
                title = "solace",
                artist = "SHIRO",
                localUri = "content://media/external/audio/media/42",
                fileName = "solace.mp3",
                mimeType = "audio/mpeg",
                sizeBytes = 5_432_100L,
                durationMs = 160_000L,
                artworkUri = "content://media/external/audio/albumart/7",
                albumId = 7L,
                isCached = true,
                addedAt = 1_700_000_000_000L
            ),
            ProfilePlaylistTrack(
                id = "m_2",
                title = "heal",
                artist = "rivoices",
                sourceUrl = "https://example.com/heal.mp3",
                durationMs = 224_000L,
                artworkUri = null,
                albumId = -1L,
                isCached = false,
                addedAt = 1_700_000_100_000L
            )
        )

        val encoded = ProfilePlaylistStore.encodePlaylistJson(original)
        val decoded = ProfilePlaylistStore.decodePlaylistJson(encoded)
        assertEquals(original, decoded)
        assertTrue(ProfilePlaylistStore.decodePlaylistJson("").isEmpty())
        assertTrue(ProfilePlaylistStore.decodePlaylistJson("{invalid").isEmpty())
    }

    @Test
    fun buildsLockScreenMediaMetadataForTracksAndVoiceNotes() {
        val fakeCover = byteArrayOf(0x01, 0x02, 0x03, 0x04)
        val track = ChatAudioItem(
            messageId = "m_song",
            chatId = "chat_channel",
            isVoiceNote = false,
            title = "MSG",
            artist = "Don Toliver",
            sourceUrl = "https://example.com/msg.mp3",
            localUri = "",
            storagePath = "",
            fileName = "msg.mp3",
            mimeType = "audio/mpeg",
            sizeBytes = 1024L,
            durationMs = 160_000L,
            senderName = "Канал",
            senderAvatarUrl = null,
            isMe = false,
            timestamp = 1_700_000_000_000L,
            waveformBars = emptyList()
        )
        val trackMeta = AudioNotificationArtworkHelper.buildAudioMediaMetadata(
            item = track,
            artworkBytes = fakeCover,
            durationMs = 160_000L
        )
        assertEquals("MSG", trackMeta.title.toString())
        assertEquals("Don Toliver", trackMeta.artist.toString())
        assertEquals(androidx.media3.common.MediaMetadata.MEDIA_TYPE_MUSIC, trackMeta.mediaType)
        assertTrue(trackMeta.artworkData?.contentEquals(fakeCover) == true)
        assertEquals(
            160_000L,
            trackMeta.extras?.getLong(AudioNotificationArtworkHelper.EXTRA_DURATION_MS)
        )
        assertEquals(
            "m_song",
            trackMeta.extras?.getString(AudioNotificationArtworkHelper.EXTRA_MESSAGE_ID)
        )

        val voice = track.copy(
            messageId = "m_voice_bg",
            isVoiceNote = true,
            title = "",
            artist = "",
            senderName = "Максим",
            durationMs = 17_000L
        )
        val voiceMeta = AudioNotificationArtworkHelper.buildAudioMediaMetadata(
            item = voice,
            artworkBytes = fakeCover,
            durationMs = 17_000L
        )
        assertEquals("Голосовое сообщение", voiceMeta.title.toString())
        assertEquals("Максим", voiceMeta.artist.toString())
        assertEquals(androidx.media3.common.MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE, voiceMeta.mediaType)
        assertEquals(
            true,
            voiceMeta.extras?.getBoolean(AudioNotificationArtworkHelper.EXTRA_IS_VOICE)
        )
    }

    @Test
    fun generatesPlaceholderArtworkBytesAndPreservesStateOnSwipeDismiss() {
        val musicBytes = AudioNotificationArtworkHelper.cachedPlaceholderBytes(isVoiceNote = false)
        val voiceBytes = AudioNotificationArtworkHelper.cachedPlaceholderBytes(isVoiceNote = true)
        assertTrue(musicBytes.isNotEmpty())
        assertTrue(voiceBytes.isNotEmpty())

        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val engine = BackgroundAudioEngine.getInstance(ctx)
        val item = ChatAudioItem(
            messageId = "m_bg_test",
            chatId = "c_bg",
            isVoiceNote = false,
            title = "solace",
            artist = "SHIRO",
            sourceUrl = "https://example.com/solace.mp3",
            localUri = "",
            storagePath = "",
            fileName = "solace.mp3",
            mimeType = "audio/mpeg",
            sizeBytes = 2048L,
            durationMs = 160_000L,
            senderName = "SHIRO",
            senderAvatarUrl = null,
            isMe = false,
            timestamp = 1_700_000_000_000L,
            waveformBars = emptyList()
        )
        engine.updatePlaylist(listOf(item))
        engine.setPlaybackMode(AudioPlaybackMode.REPEAT_ALL)
        assertEquals(AudioPlaybackMode.REPEAT_ALL, engine.state.value.playbackMode)
        assertEquals(AudioRepeatMode.ALL, engine.state.value.repeatMode)
        assertEquals(1, engine.state.value.playlist.size)

        // Swiping notification away pauses cleanly while keeping playlist state intact
        engine.pauseAndPreserveState()
        assertFalse(engine.state.value.isPlaying)
        assertEquals(1, engine.state.value.playlist.size)

        // Reset clean state after test
        engine.stop()
        assertEquals(null, engine.state.value.activeItem)
    }

    @Test
    fun definesDistinctMediaNotificationActionsForShadeControls() {
        val actions = setOf(
            AudioPlaybackMediaService.ACTION_START_FOREGROUND,
            AudioPlaybackMediaService.ACTION_PREVIOUS,
            AudioPlaybackMediaService.ACTION_PLAY_PAUSE,
            AudioPlaybackMediaService.ACTION_NEXT,
            AudioPlaybackMediaService.ACTION_DISMISS
        )
        assertEquals(5, actions.size)
        assertTrue(AudioPlaybackMediaService.NOTIFICATION_ID > 0)
        assertTrue(AudioPlaybackMediaService.CHANNEL_ID.isNotBlank())
    }

    @Test
    fun formatsProfileMusicBarLabelLikeTelegram() {
        val withArtist = ProfilePlaylistTrack(
            id = "p1",
            title = "Rock'n'Roll Queen.mp3",
            artist = "The Subways"
        )
        assertEquals("The Subways - Rock'n'Roll Queen.mp3", formatProfileMusicLabel(withArtist))

        val unknownArtist = ProfilePlaylistTrack(
            id = "p2",
            title = "Мастер и Маргарита (minus).mp3",
            artist = "<unknown>"
        )
        assertEquals("Мастер и Маргарита (minus).mp3", formatProfileMusicLabel(unknownArtist))

        val blankArtist = ProfilePlaylistTrack(
            id = "p3",
            title = "solace",
            artist = "   "
        )
        assertEquals("solace", formatProfileMusicLabel(blankArtist))
    }
}
