package com.example.data

import com.example.ui.Message
import com.example.ui.botapi.BotFatherProtocol
import com.example.ui.botapi.BotGameItem
import org.json.JSONObject

data class BotGameMessage(
    val botId: String,
    val game: BotGameItem,
    val inlineMessageId: String? = null
) {
    fun toJson(): String = JSONObject()
        .put("type", MEDIA_TYPE)
        .put("botId", botId)
        .put("shortName", game.shortName)
        .put("title", game.title.take(128))
        .put("description", game.description.take(512))
        .put("coverMediaUri", game.coverMediaUri?.let(BotFatherProtocol::validateGameUrl)?.take(1500))
        .put("gameUrl", game.gameUrl)
        .put("inlineMessageId", inlineMessageId)
        .toString()

    companion object {
        const val MEDIA_TYPE = "telegram_game"
        private val botNamePattern = Regex("[A-Za-z0-9_]{1,32}")

        fun fromGame(botId: String, game: BotGameItem, inlineMessageId: String? = null): BotGameMessage =
            BotGameMessage(botId, game, inlineMessageId)

        fun fromMessage(message: Message): BotGameMessage? {
            if (message.mediaType != MEDIA_TYPE || message.documentData == null) return null
            return fromJson(message.documentData)
        }

        fun fromJson(data: String): BotGameMessage? = runCatching {
            val json = JSONObject(data)
            val botId = json.optString("botId")
            val shortName = json.optString("shortName")
            val gameUrl = BotFatherProtocol.validateGameUrl(json.optString("gameUrl")) ?: return null
            if (json.optString("type") != MEDIA_TYPE || !botNamePattern.matches(botId) ||
                !BotFatherProtocol.validateShortName(shortName)
            ) return null
            val game = BotGameItem(
                shortName = shortName,
                title = json.optString("title").take(128).ifBlank { shortName },
                description = json.optString("description").take(512),
                coverMediaUri = BotFatherProtocol.validateGameUrl(json.optString("coverMediaUri")),
                gameUrl = gameUrl
            )
            BotGameMessage(botId, game, json.optString("inlineMessageId").takeIf { it.length in 1..128 })
        }.getOrNull()
    }
}
