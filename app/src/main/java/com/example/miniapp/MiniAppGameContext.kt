package com.example.miniapp

import org.json.JSONObject

/** The player and message assigned by KuoteX when it launches an HTML5 game. */
data class MiniAppGameContext(
    val botId: String,
    val userId: String,
    val chatId: String?,
    val messageId: String?,
    val inlineMessageId: String?,
    val gameShortName: String,
    val gameUrl: String? = null,
    val gameTitle: String? = null
) {
    internal fun toJsJson(): JSONObject = JSONObject()
        .put("userId", userId)
        .put("chatId", chatId ?: JSONObject.NULL)
        .put("messageId", messageId ?: JSONObject.NULL)
        .put("inlineMessageId", inlineMessageId ?: JSONObject.NULL)
        .put("gameShortName", gameShortName)
}
