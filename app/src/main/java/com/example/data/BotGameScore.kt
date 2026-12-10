package com.example.data

import com.example.ui.Message
import org.json.JSONObject

data class BotGameScore(
    val botId: String,
    val gameShortName: String,
    val playerId: String,
    val playerName: String,
    val score: Int
) {
    fun leaderboardKey(): String = "${botId.lowercase()}:${gameShortName.lowercase()}"

    fun toJson(): String = JSONObject()
        .put("type", MEDIA_TYPE)
        .put("botId", botId)
        .put("gameShortName", gameShortName)
        .put("playerId", playerId)
        .put("playerName", playerName.take(100))
        .put("score", score)
        .toString()

    companion object {
        const val MEDIA_TYPE = "telegram_game_score"

        fun fromMessage(message: Message): BotGameScore? {
            if (message.mediaType != MEDIA_TYPE || message.documentData.isNullOrBlank()) return null
            return runCatching {
                val json = JSONObject(message.documentData)
                if (json.optString("type") != MEDIA_TYPE) return null
                val botId = json.optString("botId")
                val gameShortName = json.optString("gameShortName")
                val playerId = json.optString("playerId")
                val score = json.optLong("score", -1L)
                if (botId.isBlank() || gameShortName.isBlank() || playerId.isBlank() ||
                    score !in 0..Int.MAX_VALUE.toLong()
                ) return null
                val scoreEntry = BotGameScore(
                    botId = botId,
                    gameShortName = gameShortName,
                    playerId = playerId,
                    playerName = json.optString("playerName").take(100).ifBlank { playerId },
                    score = score.toInt()
                )
                scoreEntry.takeIf { message.senderId == it.playerId }
            }.getOrNull()
        }
    }
}
