package com.example.ui.videonote

import android.graphics.Bitmap
import android.graphics.Color
import com.example.media.ChatVideoTransferManager
import com.example.ui.Message
import com.example.ui.components.EmojiItem
import com.example.ui.components.extractReplyMediaMeta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
class VideoNoteUiHelpersTest {

    @Test
    fun speedCyclesAndFormatsLikeTelegram() {
        assertEquals(1.5f, nextVideoNoteSpeed(1f))
        assertEquals(2f, nextVideoNoteSpeed(1.5f))
        assertEquals(1f, nextVideoNoteSpeed(2f))
        assertEquals("1X", formatVideoNoteSpeed(1f))
        assertEquals("1.5X", formatVideoNoteSpeed(1.5f))
        assertEquals("2X", formatVideoNoteSpeed(2f))
    }

    @Test
    fun timerFormatsMinutesAndSecondsWithLeadingZeros() {
        assertEquals("00:00", formatVideoNoteTimer(0L))
        assertEquals("00:04", formatVideoNoteTimer(4_100L))
        assertEquals("00:20", formatVideoNoteTimer(19_800L))
        assertEquals("01:05", formatVideoNoteTimer(65_000L))
    }

    @Test
    fun topBarDateFormatsTodayAndYesterdayInRussian() {
        val now = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 15)
            set(Calendar.MINUTE, 12)
        }
        val todayText = formatVideoNoteTopBarDate(now.timeInMillis)
        assertTrue(todayText.startsWith("сегодня в "))

        val yesterday = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
        val yesterdayText = formatVideoNoteTopBarDate(yesterday.timeInMillis)
        assertTrue(yesterdayText.startsWith("вчера в "))
    }

    @Test
    fun reactionFilterMatchesRussianNameKeywordsAndEmoji() {
        val items = listOf(
            EmojiItem("❤️", "Красное сердце", listOf("heart", "любовь")),
            EmojiItem("👍", "Палец вверх", listOf("like", "класс")),
            EmojiItem("🤣", "Катаюсь со смеху", listOf("rofl", "смех"))
        )
        assertEquals(3, filterReactionEmojis("", items).size)
        assertEquals(listOf("❤️"), filterReactionEmojis("любов", items).map { it.emoji })
        assertEquals(listOf("👍"), filterReactionEmojis("класс", items).map { it.emoji })
        assertEquals(listOf("🤣"), filterReactionEmojis("🤣", items).map { it.emoji })
        assertTrue(filterReactionEmojis("несуществующее", items).isEmpty())
    }

    @Test
    fun replyMetaIncludesCircularThumbnailForVideoNotes() {
        val msg = Message(
            id = "vn_1",
            chatId = "direct_a_b",
            senderId = "a",
            text = "",
            mediaType = "video_note",
            documentData = """{"type":"video_note","isRound":true,"thumbBase64":"aGVsbG8="}"""
        )
        val meta = extractReplyMediaMeta(msg)
        assertNotNull(meta)
        assertEquals("Видеосообщение", meta!!.summaryLabel)
        assertTrue(meta.isCircular)
        assertEquals("aGVsbG8=", meta.thumbBase64)
    }

    @Test
    fun averageLuminanceDistinguishesBlackFrameFromBrightFrame() {
        val black = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.BLACK)
        }
        val bright = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(180, 180, 180))
        }
        val blackLuma = ChatVideoTransferManager.estimateAverageLuminance(black)
        val brightLuma = ChatVideoTransferManager.estimateAverageLuminance(bright)
        assertTrue("Black frame luminance should be near zero", blackLuma < 1f)
        assertTrue("Bright frame luminance should be well above threshold", brightLuma > 100f)
        black.recycle()
        bright.recycle()
    }
}
