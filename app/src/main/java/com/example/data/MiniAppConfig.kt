package com.example.data

import com.example.miniapp.MiniAppLaunchMode

data class MiniAppConfig(
    val menuButton: MiniAppMenuButtonConfig = MiniAppMenuButtonConfig(),
    val mainApp: MiniAppMainAppConfig = MiniAppMainAppConfig(),
    val sameOriginRestriction: Boolean = true,
    val launchScreen: MiniAppLaunchScreenConfig = MiniAppLaunchScreenConfig(),
    val directLinks: List<DirectLinkItem> = emptyList()
)

data class MiniAppMenuButtonConfig(
    val enabled: Boolean = false,
    val title: String = "Open",
    val url: String = ""
)

data class MiniAppMainAppConfig(
    val enabled: Boolean = false,
    val url: String = "",
    val launchMode: MiniAppLaunchMode = MiniAppLaunchMode.COMPACT
)

data class MiniAppLaunchScreenConfig(
    val lightBgColor: String? = null,
    val lightHeaderColor: String? = null,
    val darkBgColor: String? = null,
    val darkHeaderColor: String? = null,
    val splashIconUri: String? = null
)

data class DirectLinkItem(
    val id: String,
    val slug: String,
    val targetUrl: String,
    val title: String,
    val description: String = "",
    val coverMediaUri: String? = null
) {
    fun shareUrl(botUsername: String): String = miniAppDirectLinkPrefix(botUsername) + slug
}

fun miniAppDirectLinkPrefix(botUsername: String): String =
    "https://${MiniAppLink.HOST}/${botUsername.trim().removePrefix("@")}/"
