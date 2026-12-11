package com.example.data

import android.net.Uri
import com.example.ui.botapi.CustomBot

data class MiniAppLinkTarget(val url: String, val directLinkId: String? = null)

class MiniAppLink private constructor(
    val botUsername: String,
    private val slug: String?,
    private val encodedQuery: String?,
    private val isMainAppLaunch: Boolean
) {
    fun resolve(bot: CustomBot): MiniAppLinkTarget? {
        val config = bot.readMiniAppConfig()
        if (slug != null) {
            val directLink = config.directLinks.firstOrNull { it.slug.equals(slug, ignoreCase = true) }
            if (directLink != null) {
                return directLink.targetUrl.toLaunchTarget(directLink.id)
            }
            return bot.webApps.firstOrNull { it.shortName.equals(slug, ignoreCase = true) }
                ?.url?.toLaunchTarget()
        }

        if (!isMainAppLaunch) return null
        val url = config.mainApp.url.takeIf { config.mainApp.enabled }
            ?: if (bot.readExtendedConfig().miniAppConfig == null) {
                bot.webApps.firstOrNull()?.url ?: config.menuButton.url.takeIf { config.menuButton.enabled }
            } else {
                null
            }
        return url?.toLaunchTarget()
    }

    private fun String.toLaunchTarget(directLinkId: String? = null): MiniAppLinkTarget? {
        val target = Uri.parse(this)
        if (!isMiniAppLaunchUrl(this)) return null
        val sharedQuery = encodedQuery?.takeIf { it.isNotBlank() }
        if (sharedQuery == null) return MiniAppLinkTarget(this, directLinkId)

        val sharedKeys = sharedQuery.split('&').mapTo(mutableSetOf()) { queryKey(it) }
        val targetQuery = target.encodedQuery.orEmpty().split('&')
            .filter { it.isNotBlank() && queryKey(it) !in sharedKeys }
        val query = (targetQuery + sharedQuery).joinToString("&")
        return MiniAppLinkTarget(target.buildUpon().encodedQuery(query).build().toString(), directLinkId)
    }

    private fun queryKey(parameter: String): String = Uri.decode(parameter.substringBefore('='))

    companion object {
        const val HOST = "kuotex.me"
        private val appName = Regex("[a-zA-Z0-9_-]+")
        private val directLinkInText = Regex("https?://kuotex\\.me/[a-zA-Z0-9_]+/[a-zA-Z0-9_-]+", RegexOption.IGNORE_CASE)

        fun isPresentIn(text: String): Boolean = directLinkInText.containsMatchIn(text)

        fun parse(raw: String, allowRelative: Boolean = false): MiniAppLink? {
            val value = raw.trim()
            val parsed = Uri.parse(value)
            val uri = if (allowRelative && parsed.scheme == null && parsed.authority == null) {
                Uri.parse("https://t.me/${value.trimStart('/')}")
            } else {
                parsed
            }
            if (!uri.scheme.equals("https", ignoreCase = true) && !uri.scheme.equals("http", ignoreCase = true)) return null
            if (uri.host?.lowercase() !in setOf(HOST, "t.me", "telegram.me")) return null
            if (uri.userInfo != null || uri.port != -1) return null
            val path = uri.pathSegments
            if (path.size !in 1..2 || path.any { !appName.matches(it) }) return null
            val isMainAppLaunch = uri.queryParameterNames.any { it.equals("startapp", ignoreCase = true) }
            return MiniAppLink(path[0], path.getOrNull(1), uri.encodedQuery, isMainAppLaunch)
        }
    }
}

internal fun isMiniAppLaunchUrl(url: String): Boolean {
    val target = Uri.parse(url)
    val scheme = target.scheme?.lowercase()
    return (scheme == "https" || scheme == "http" || scheme == "internal") &&
        !target.host.isNullOrBlank() && target.userInfo == null
}
