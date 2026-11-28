package com.example.ui.attachments

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.ui.Message
import com.example.ui.channel.PollData
import com.example.ui.channel.PollInlineAttachment
import com.example.ui.channel.PollOption
import com.example.ui.components.extractReplyMediaMeta
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.net.URI

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class TelegramAttachmentsTest {

    @Test
    fun pollJsonCodec_roundTripPreservesAllGranularSettings() {
        val original = PollData(
            id = "poll_42",
            chatId = "chat_1",
            creatorId = "u_1",
            creatorName = "Алексей",
            question = "Какой вариант дизайна выбрать?",
            options = listOf(
                PollOption(0, "Вариант А", 3, 0.75f, attachment = PollInlineAttachment("photo", "Mockup A", uri = "content://img/1")),
                PollOption(1, "Вариант Б", 1, 0.25f)
            ),
            isAnonymous = true,
            isMultipleChoice = false,
            isQuiz = true,
            correctOptionIndex = 0,
            explanation = "Удобнее на маленьком экране",
            description = "Выберите лучший макет",
            questionAttachment = PollInlineAttachment("location", "Москва, Центр"),
            explanationAttachment = PollInlineAttachment("music", "Intro Theme"),
            allowRevote = false,
            shuffleOptions = true,
            subscribersOnly24h = true,
            restrictedCountries = setOf("RU", "BY", "KZ"),
            expiresAt = 1_900_000_000_000L,
            hideResultsUntilClosed = true
        )

        val json = PollJsonCodec.toDocumentJson(original)
        val restored = PollJsonCodec.fromDocumentJson(json)

        assertNotNull(restored)
        assertEquals(original.id, restored!!.id)
        assertEquals(original.question, restored.question)
        assertEquals("Выберите лучший макет", restored.description)
        assertEquals("Москва, Центр", restored.questionAttachment?.title)
        assertEquals("Mockup A", restored.options[0].attachment?.title)
        assertEquals("Intro Theme", restored.explanationAttachment?.title)
        assertEquals(false, restored.allowRevote)
        assertEquals(true, restored.shuffleOptions)
        assertEquals(true, restored.subscribersOnly24h)
        assertEquals(setOf("RU", "BY", "KZ"), restored.restrictedCountries)
        assertEquals(1_900_000_000_000L, restored.expiresAt)
        assertEquals(true, restored.hideResultsUntilClosed)
        assertEquals(0, restored.correctOptionIndex)
    }

    @Test
    fun articleDraftPayload_roundTripPreservesListsTablesLatexAndMedia() {
        val article = ArticleDraftPayload(
            id = "art_10",
            title = "Архитектура KuoteX",
            subtitle = "Гайд для команды",
            isSilentBroadcast = true,
            blocks = listOf(
                ArticleBlock.Heading(text = "Введение"),
                ArticleBlock.Paragraph(text = "Основной текст", isBold = true, isQuote = true),
                ArticleBlock.ListBlock(
                    style = ArticleListStyle.CHECKLIST,
                    items = listOf("Галерея", "Файлы", "Статьи"),
                    checkedIndices = setOf(0, 2)
                ),
                ArticleBlock.ListBlock(
                    style = ArticleListStyle.COLLAPSIBLE,
                    collapsibleTitle = "Подробности",
                    items = listOf("Скрытая деталь"),
                    isCollapsed = true
                ),
                ArticleBlock.TableBlock(rows = listOf(listOf("Модуль", "Статус"), listOf("AI", "Готово"))),
                ArticleBlock.LatexBlock(formula = "\\sum_{i=1}^{n} x_i"),
                ArticleBlock.MediaBlock(mediaKind = "video", uri = "content://vid/1", title = "demo.mp4", mimeType = "video/mp4", sizeBytes = 4096L),
                ArticleBlock.MediaBlock(mediaKind = "file", uri = "content://doc/2", title = "spec.pdf", mimeType = "application/pdf", sizeBytes = 8192L)
            )
        )

        val json = article.toDocumentJson()
        val parsed = ArticleDraftPayload.fromDocumentJson(json)

        assertNotNull(parsed)
        assertEquals("Архитектура KuoteX", parsed!!.title)
        assertEquals(true, parsed.isSilentBroadcast)
        assertEquals(8, parsed.blocks.size)
        assertTrue(parsed.blocks[1] is ArticleBlock.Paragraph)
        val para = parsed.blocks[1] as ArticleBlock.Paragraph
        assertTrue(para.isBold && para.isQuote)
        val checklist = parsed.blocks[2] as ArticleBlock.ListBlock
        assertEquals(ArticleListStyle.CHECKLIST, checklist.style)
        assertEquals(setOf(0, 2), checklist.checkedIndices)
        val table = parsed.blocks[4] as ArticleBlock.TableBlock
        assertEquals("Готово", table.rows[1][1])
        val latex = parsed.blocks[5] as ArticleBlock.LatexBlock
        assertEquals("\\sum_{i=1}^{n} x_i", latex.formula)
        val video = parsed.blocks[6] as ArticleBlock.MediaBlock
        assertEquals("video", video.mediaKind)
        assertEquals("demo.mp4", video.title)
    }

    @Test
    fun extractInlineSoundsQuery_handlesBotPrefixAndFiltersCorrectly() {
        assertNull(extractInlineSoundsQuery(""))
        assertNull(extractInlineSoundsQuery("Привет"))
        assertNull(extractInlineSoundsQuery("@soundsbot"))
        assertEquals("", extractInlineSoundsQuery("@sounds"))
        assertEquals("", extractInlineSoundsQuery("  @sounds   "))
        assertEquals("мяу", extractInlineSoundsQuery("@sounds мяу"))
        assertEquals("отрыжка", extractInlineSoundsQuery("@SOUNDS отрыжка"))
    }

    @Test
    fun audioCatalogRepository_synthesizesPlayableWavAndFiltersQuery() = runTest {
        val context: Context = ApplicationProvider.getApplicationContext()
        val all = AudioCatalogRepository.loadSounds(context, "")
        assertTrue(all.isNotEmpty())
        val firstFile = File(URI(all.first().uri))
        assertTrue(firstFile.exists() && firstFile.length() > 1000L)

        val filtered = AudioCatalogRepository.loadSounds(context, "мяу")
        assertTrue(filtered.any { it.title.contains("мяу", ignoreCase = true) })
    }

    @Test
    fun locationContactSoundPayloads_andReplyMetaSummarizeCleanly() {
        val loc = LocationAttachmentPayload(55.7558, 37.6173, "Тверская ул., Москва", OsmMapLayer.HYBRID, isLive = true, liveDurationMinutes = 60)
        val parsedLoc = LocationAttachmentPayload.fromDocumentJson(loc.toDocumentJson())!!
        assertEquals(OsmMapLayer.HYBRID, parsedLoc.mapLayer)
        assertTrue(parsedLoc.isLive)

        val replyMeta = extractReplyMediaMeta(
            Message(id = "m_loc", chatId = "c1", senderId = "u1", text = "loc", documentData = loc.toDocumentJson())
        )
        assertEquals("📍 Трансляция геопозиции", replyMeta?.summaryLabel)

        val contact = ContactAttachmentPayload("c_9", "Мария", "+7 999 000-11-22")
        val contactMeta = extractReplyMediaMeta(
            Message(id = "m_ct", chatId = "c1", senderId = "u1", text = "ct", documentData = contact.toDocumentJson())
        )
        assertEquals("👤 Мария", contactMeta?.summaryLabel)

        val sound = SoundAttachmentPayload("snd_1", "Фанфары", "Эффекты", 3, "file:///x.wav", isSoundEffect = true, viaInlineSounds = true)
        val soundMeta = extractReplyMediaMeta(
            Message(id = "m_snd", chatId = "c1", senderId = "u1", text = "snd", documentData = sound.toDocumentJson())
        )
        assertEquals("🎵 Фанфары", soundMeta?.summaryLabel)
    }
}
