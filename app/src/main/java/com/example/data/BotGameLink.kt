package com.example.data

import android.net.Uri

data class BotGameLink(val botUsername: String, val gameShortName: String) {
    fun toUrl(): String = Uri.Builder()
        .scheme("https")
        .authority(MiniAppLink.HOST)
        .appendPath(botUsername.removePrefix("@"))
        .appendQueryParameter("game", gameShortName)
        .build()
        .toString()

    companion object {
        private val username = Regex("[A-Za-z0-9_]+")
        private val shortName = Regex("[A-Za-z0-9_-]{3,30}")

        fun parse(raw: String, allowRelative: Boolean = false): BotGameLink? {
            val value = raw.trim()
            val parsed = Uri.parse(value)
            val uri = if (allowRelative && parsed.scheme == null && parsed.authority == null) {
                Uri.parse("https://t.me/${value.trimStart('/')}")
            } else {
                parsed
            }
            if (!uri.scheme.equals("https", ignoreCase = true) && !uri.scheme.equals("http", ignoreCase = true)) return null
            if (uri.host?.lowercase() !in setOf(MiniAppLink.HOST, "t.me", "telegram.me")) return null
            if (uri.userInfo != null || uri.port != -1) return null
            val bot = uri.pathSegments.singleOrNull()?.takeIf(username::matches) ?: return null
            val game = uri.queryParameterNames.firstOrNull { it.equals("game", ignoreCase = true) }
                ?.let(uri::getQueryParameters)?.singleOrNull()?.takeIf(shortName::matches) ?: return null
            return BotGameLink(bot, game)
        }
    }
}
