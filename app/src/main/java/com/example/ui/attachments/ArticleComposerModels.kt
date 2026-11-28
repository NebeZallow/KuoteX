package com.example.ui.attachments

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class ArticleListStyle(val label: String) {
    NONE("Без списка"),
    BULLET("Маркированный"),
    NUMBERED("Нумерованный"),
    CHECKLIST("Чек-лист"),
    COLLAPSIBLE("Сворачиваемый блок")
}

sealed interface ArticleBlock {
    val id: String

    data class Paragraph(
        override val id: String = UUID.randomUUID().toString(),
        val text: String = "",
        val isBold: Boolean = false,
        val isItalic: Boolean = false,
        val isQuote: Boolean = false
    ) : ArticleBlock

    data class Heading(
        override val id: String = UUID.randomUUID().toString(),
        val text: String = ""
    ) : ArticleBlock

    data class ListBlock(
        override val id: String = UUID.randomUUID().toString(),
        val style: ArticleListStyle = ArticleListStyle.BULLET,
        val items: List<String> = listOf(""),
        val checkedIndices: Set<Int> = emptySet(),
        val collapsibleTitle: String = "Развернуть блок",
        val isCollapsed: Boolean = false
    ) : ArticleBlock

    data class TableBlock(
        override val id: String = UUID.randomUUID().toString(),
        val rows: List<List<String>> = listOf(
            listOf("", ""),
            listOf("", "")
        )
    ) : ArticleBlock

    data class LatexBlock(
        override val id: String = UUID.randomUUID().toString(),
        val formula: String = ""
    ) : ArticleBlock

    data class MediaBlock(
        override val id: String = UUID.randomUUID().toString(),
        val mediaKind: String, // "photo", "video", "file"
        val uri: String,
        val title: String,
        val mimeType: String = "",
        val sizeBytes: Long = 0L
    ) : ArticleBlock
}

data class ArticleDraftPayload(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "",
    val subtitle: String = "",
    val blocks: List<ArticleBlock> = listOf(ArticleBlock.Paragraph()),
    val isSilentBroadcast: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
) {
    fun toDocumentJson(): String {
        val json = JSONObject()
        json.put("type", "telegram_article")
        json.put("articleId", id)
        json.put("title", title.trim())
        json.put("subtitle", subtitle.trim())
        json.put("isSilentBroadcast", isSilentBroadcast)
        json.put("createdAt", createdAt)
        val blocksArr = JSONArray()
        blocks.forEach { block ->
            val b = JSONObject()
            b.put("id", block.id)
            when (block) {
                is ArticleBlock.Paragraph -> {
                    b.put("kind", "paragraph")
                    b.put("text", block.text)
                    b.put("isBold", block.isBold)
                    b.put("isItalic", block.isItalic)
                    b.put("isQuote", block.isQuote)
                }
                is ArticleBlock.Heading -> {
                    b.put("kind", "heading")
                    b.put("text", block.text)
                }
                is ArticleBlock.ListBlock -> {
                    b.put("kind", "list")
                    b.put("style", block.style.name)
                    b.put("items", JSONArray(block.items))
                    b.put("checked", JSONArray(block.checkedIndices.toList()))
                    b.put("collapsibleTitle", block.collapsibleTitle)
                    b.put("isCollapsed", block.isCollapsed)
                }
                is ArticleBlock.TableBlock -> {
                    b.put("kind", "table")
                    val rowsArr = JSONArray()
                    block.rows.forEach { row -> rowsArr.put(JSONArray(row)) }
                    b.put("rows", rowsArr)
                }
                is ArticleBlock.LatexBlock -> {
                    b.put("kind", "latex")
                    b.put("formula", block.formula)
                }
                is ArticleBlock.MediaBlock -> {
                    b.put("kind", "media")
                    b.put("mediaKind", block.mediaKind)
                    b.put("uri", block.uri)
                    b.put("title", block.title)
                    b.put("mimeType", block.mimeType)
                    b.put("sizeBytes", block.sizeBytes)
                }
            }
            blocksArr.put(b)
        }
        json.put("blocks", blocksArr)
        return json.toString()
    }

    fun buildPlainTextSummary(): String {
        val parts = mutableListOf<String>()
        if (title.isNotBlank()) parts += title.trim()
        if (subtitle.isNotBlank()) parts += subtitle.trim()
        blocks.forEach { block ->
            when (block) {
                is ArticleBlock.Paragraph -> if (block.text.isNotBlank()) parts += block.text.trim()
                is ArticleBlock.Heading -> if (block.text.isNotBlank()) parts += block.text.trim()
                is ArticleBlock.ListBlock -> {
                    if (block.style == ArticleListStyle.COLLAPSIBLE && block.collapsibleTitle.isNotBlank()) {
                        parts += block.collapsibleTitle
                    }
                    block.items.filter { it.isNotBlank() }.forEach { parts += it }
                }
                is ArticleBlock.TableBlock -> {
                    val flat = block.rows.flatten().filter { it.isNotBlank() }
                    if (flat.isNotEmpty()) parts += flat.joinToString(" • ")
                }
                is ArticleBlock.LatexBlock -> if (block.formula.isNotBlank()) parts += "Σ ${block.formula}"
                is ArticleBlock.MediaBlock -> parts += "📎 ${block.title}"
            }
        }
        return parts.joinToString("\n").ifBlank { "Статья" }
    }

    companion object {
        fun fromDocumentJson(raw: String?): ArticleDraftPayload? {
            if (raw.isNullOrBlank() || !raw.contains("\"type\":\"telegram_article\"")) return null
            return try {
                val json = JSONObject(raw)
                if (json.optString("type") != "telegram_article") return null
                val id = json.optString("articleId", UUID.randomUUID().toString())
                val title = json.optString("title", "")
                val subtitle = json.optString("subtitle", "")
                val silent = json.optBoolean("isSilentBroadcast", false)
                val createdAt = json.optLong("createdAt", System.currentTimeMillis())
                val blocksArr = json.optJSONArray("blocks") ?: JSONArray()
                val parsedBlocks = mutableListOf<ArticleBlock>()
                for (i in 0 until blocksArr.length()) {
                    val b = blocksArr.optJSONObject(i) ?: continue
                    val bId = b.optString("id", UUID.randomUUID().toString())
                    when (b.optString("kind")) {
                        "paragraph" -> parsedBlocks += ArticleBlock.Paragraph(
                            id = bId,
                            text = b.optString("text", ""),
                            isBold = b.optBoolean("isBold", false),
                            isItalic = b.optBoolean("isItalic", false),
                            isQuote = b.optBoolean("isQuote", false)
                        )
                        "heading" -> parsedBlocks += ArticleBlock.Heading(
                            id = bId,
                            text = b.optString("text", "")
                        )
                        "list" -> {
                            val styleName = b.optString("style", ArticleListStyle.BULLET.name)
                            val style = runCatching { ArticleListStyle.valueOf(styleName) }
                                .getOrDefault(ArticleListStyle.BULLET)
                            val itemsArr = b.optJSONArray("items") ?: JSONArray()
                            val items = (0 until itemsArr.length()).map { idx -> itemsArr.optString(idx) }
                            val checkedArr = b.optJSONArray("checked") ?: JSONArray()
                            val checked = (0 until checkedArr.length()).map { idx -> checkedArr.optInt(idx) }.toSet()
                            parsedBlocks += ArticleBlock.ListBlock(
                                id = bId,
                                style = style,
                                items = items.ifEmpty { listOf("") },
                                checkedIndices = checked,
                                collapsibleTitle = b.optString("collapsibleTitle", "Развернуть блок"),
                                isCollapsed = b.optBoolean("isCollapsed", false)
                            )
                        }
                        "table" -> {
                            val rowsArr = b.optJSONArray("rows") ?: JSONArray()
                            val rows = (0 until rowsArr.length()).map { r ->
                                val colArr = rowsArr.optJSONArray(r) ?: JSONArray()
                                (0 until colArr.length()).map { c -> colArr.optString(c) }
                            }
                            parsedBlocks += ArticleBlock.TableBlock(
                                id = bId,
                                rows = rows.ifEmpty { listOf(listOf("", ""), listOf("", "")) }
                            )
                        }
                        "latex" -> parsedBlocks += ArticleBlock.LatexBlock(
                            id = bId,
                            formula = b.optString("formula", "")
                        )
                        "media" -> parsedBlocks += ArticleBlock.MediaBlock(
                            id = bId,
                            mediaKind = b.optString("mediaKind", "file"),
                            uri = b.optString("uri", ""),
                            title = b.optString("title", "Вложение"),
                            mimeType = b.optString("mimeType", ""),
                            sizeBytes = b.optLong("sizeBytes", 0L)
                        )
                    }
                }
                ArticleDraftPayload(
                    id = id,
                    title = title,
                    subtitle = subtitle,
                    blocks = parsedBlocks.ifEmpty { listOf(ArticleBlock.Paragraph()) },
                    isSilentBroadcast = silent,
                    createdAt = createdAt
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}
