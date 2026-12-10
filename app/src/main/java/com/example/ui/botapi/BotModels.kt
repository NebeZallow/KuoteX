package com.example.ui.botapi

import com.example.botapi.BotApiMoshi
import com.example.botapi.InlineKeyboardButton
import com.example.botapi.InlineKeyboardMarkup
import com.example.botapi.WebAppInfo
import com.example.data.DirectLinkItem
import com.example.data.MessengerRepository
import com.example.data.MiniAppConfig
import com.example.data.MiniAppLaunchScreenConfig
import com.example.data.MiniAppMainAppConfig
import com.example.data.MiniAppMenuButtonConfig
import com.example.data.isMiniAppLaunchUrl
import com.example.miniapp.MiniAppLaunchMode
import com.example.miniapp.MiniAppThemeParams
import com.example.ui.Chat
import com.example.ui.GroupMember
import com.example.ui.Message
import com.example.utils.MessageSanitizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import java.util.UUID

private const val LEGACY_DIRECT_LINK_PREFIX = "legacy:"

data class BotWebApp(
    val shortName: String,
    val title: String,
    val description: String = "",
    val url: String,
    val photoUrl: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val isInternal: Boolean = false,
    val templateId: String = "custom",
    val internalHtml: String = "",
    val launchMode: String = "COMPACT",
    val accentColorHex: String = "#2AABEE",
    val lightBgColorHex: String = "#FFFFFF",
    val lightHeaderColorHex: String = "#FFFFFF",
    val darkBgColorHex: String = "#17212B",
    val darkHeaderColorHex: String = "#17212B",
    val splashIconId: String = "sparkles",
    val itemsConfig: String = "",
    val ctaText: String = "Отправить"
)

data class BotCommandConfig(
    val command: String,
    val description: String,
    val scopeDirect: Boolean = true,
    val scopeGroups: Boolean = true,
    val scopeGroupAdmins: Boolean = true,
    val ephemeral: Boolean = false,
    val languageCode: String = "",
    val customReply: String = "",
    val actionButtonText: String = "",
    val actionButtonUrl: String = "",
    val manualScopeType: String = "",
    val manualChatId: String = ""
)

data class BotLocalization(
    val languageCode: String,
    val languageName: String,
    val name: String = "",
    val about: String = "",
    val description: String = ""
)

data class BotLaunchScreenConfig(
    val lightBgColorHex: String = "#FFFFFF",
    val lightHeaderColorHex: String = "#FFFFFF",
    val darkBgColorHex: String = "#17212B",
    val darkHeaderColorHex: String = "#17212B",
    val splashIconId: String = "sparkles"
)

data class BotNativeAndroidApp(
    val id: String = UUID.randomUUID().toString(),
    val packageName: String = "",
    val sha256Fingerprint: String = ""
)

data class BotNativeIosApp(
    val id: String = UUID.randomUUID().toString(),
    val teamId: String = "",
    val bundleId: String = ""
)

data class BotOidcLinkBinding(
    val url: String = "",
    val targetType: String = "MINI_APP", // "MAIN_APP", "MENU_BUTTON", "DIRECT_LINK", "INTERNAL_APP"
    val miniAppKey: String = "",
    val miniAppTitle: String = "",
    val miniAppUrl: String = ""
)

data class BotOidcConfig(
    val enabled: Boolean = true,
    val clientId: String = "",
    val clientSecret: String = "",
    val redirectUris: List<String> = emptyList(),
    val trustedOrigins: List<String> = emptyList(),
    val androidPackage: String = "",
    val androidSha256: String = "",
    val iosTeamId: String = "",
    val iosBundleId: String = "",
    val nativeAndroidApps: List<BotNativeAndroidApp> = emptyList(),
    val nativeIosApps: List<BotNativeIosApp> = emptyList(),
    val boundMiniAppBindings: List<BotOidcLinkBinding> = emptyList(),
    val signingAlgorithm: String = "RS256"
)

data class BotAdditionalUsername(
    val username: String,
    val isPremium: Boolean = true,
    val isActive: Boolean = true
)

data class BotInlineMenuButton(
    val id: String = UUID.randomUUID().toString(),
    val text: String = "",
    val actionType: String = "CALLBACK", // "CALLBACK", "COMMAND", "URL", "MINI_APP", "SWITCH_INLINE"
    val payload: String = "",
    val row: Int = 0
)

data class BotServerlessConfig(
    val waitlistRegistered: Boolean = false,
    val waitlistRegisteredAt: Long = 0L,
    val registeredUserId: String = "",
    val boundMiniAppKey: String = "",
    val boundMiniAppTitle: String = "",
    val boundMiniAppUrl: String = "",
    val autoActivatedOnRelease: Boolean = false,
    val instantActivatedAt: Long = 0L,
    val functionRuntime: String = "JavaScript (ES2023)",
    val sharedLibraries: List<String> = emptyList()
)

object BotAdminRightsCatalog {
    val GROUP_ADMIN_RIGHTS_13: List<String> = listOf(
        "Change Group Info",
        "Delete Messages",
        "Restrict Users",
        "Invite New Users",
        "Pin Messages",
        "Add New Admins",
        "Manage Video Chats",
        "Promote Anonymous Admins",
        "Manage Topics",
        "Post stories",
        "Edit stories",
        "Delete stories",
        "Manage Group"
    )

    val CHANNEL_ADMIN_RIGHTS_13: List<String> = listOf(
        "Change Channel Info",
        "Post Messages",
        "Edit Messages",
        "Delete Messages",
        "Restrict Users",
        "Add New Admins",
        "Invite New Users",
        "Manage Live Streams",
        "Manage direct messages",
        "Post stories",
        "Edit stories",
        "Delete stories",
        "Manage Channel"
    )

    fun normalizeGroupRights(raw: List<String>): List<String> {
        val map = mapOf(
            "Change Info" to "Change Group Info",
            "Ban Users" to "Restrict Users",
            "Invite Users via Link" to "Invite New Users",
            "Remain Anonymous" to "Promote Anonymous Admins",
            "Manage Stories" to "Post stories"
        )
        return raw.mapNotNull { item ->
            val mapped = map[item] ?: item
            mapped.takeIf { it in GROUP_ADMIN_RIGHTS_13 }
        }.distinct()
    }

    fun normalizeChannelRights(raw: List<String>): List<String> {
        val map = mapOf(
            "Edit Messages of Others" to "Edit Messages",
            "Delete Messages of Others" to "Delete Messages",
            "Invite Users via Link" to "Invite New Users",
            "Manage Direct Messages" to "Manage direct messages",
            "Post Stories" to "Post stories",
            "Edit Stories" to "Edit stories",
            "Delete Stories" to "Delete stories"
        )
        return raw.mapNotNull { item ->
            val mapped = map[item] ?: item
            mapped.takeIf { it in CHANNEL_ADMIN_RIGHTS_13 }
        }.distinct()
    }
}

fun defaultInlineMenuButtons(): List<BotInlineMenuButton> = listOf(
    BotInlineMenuButton(id = "menu_start", text = "📋 Меню", actionType = "COMMAND", payload = "/start", row = 0),
    BotInlineMenuButton(id = "menu_help", text = "ℹ️ Помощь", actionType = "COMMAND", payload = "/help", row = 0)
)

data class BotExtendedConfig(
    val mainAppMode: String = "COMPACT",
    val mainAppUrl: String? = null,
    val sameOriginRestriction: Boolean = false,
    val launchScreen: BotLaunchScreenConfig = BotLaunchScreenConfig(),
    val localizations: List<BotLocalization> = emptyList(),
    val additionalUsernames: List<BotAdditionalUsername> = emptyList(),
    val usernameOrder: List<String> = emptyList(),
    val commandConfigs: List<BotCommandConfig> = emptyList(),
    val commandLanguages: Map<String, String> = emptyMap(),
    val botManagementMode: Boolean = false,
    val guestChatMode: Boolean = false,
    val guardMode: Boolean = false,
    val secretaryMode: Boolean = false,
    val botToBotMode: Boolean = false,
    val inlineStyleCallbacks: String = "OFF",
    val inlineFeedbackProbability: String = "0%",
    val inlineReplyMenuEnabled: Boolean = false,
    val inlineReplyMenuScope: String = "ALL_REPLIES", // "ALL_REPLIES", "COMMANDS_ONLY"
    val inlineReplyMenuButtons: List<BotInlineMenuButton> = defaultInlineMenuButtons(),
    val threadedMode: Boolean = false,
    val disallowUserThreads: Boolean = false,
    val sidebarMode: Boolean = false,
    val groupAdminRights: List<String> = BotAdminRightsCatalog.GROUP_ADMIN_RIGHTS_13,
    val channelAdminRights: List<String> = BotAdminRightsCatalog.CHANNEL_ADMIN_RIGHTS_13,
    val cachedGroupAdminRights: List<String> = emptyList(),
    val cachedChannelAdminRights: List<String> = emptyList(),
    val restrictBotUsage: Boolean = false,
    val allowedUserIds: List<String> = emptyList(),
    val oidcConfig: BotOidcConfig = BotOidcConfig(),
    val serverlessEnabled: Boolean = false,
    val serverlessWebhookLog: String = "",
    val serverlessConfig: BotServerlessConfig = BotServerlessConfig(),
    val starsBalance: Long = 0L,
    val miniAppConfig: MiniAppConfig? = null
) {
    fun toJson(): String = BotApiMoshi.moshi.adapter(BotExtendedConfig::class.java).toJson(this)

    companion object {
        fun fromJson(raw: String?): BotExtendedConfig {
            if (raw.isNullOrBlank()) return BotExtendedConfig()
            return runCatching {
                BotApiMoshi.moshi.adapter(BotExtendedConfig::class.java).fromJson(raw)
            }.getOrNull() ?: BotExtendedConfig()
        }
    }
}

data class BotGame(
    val shortName: String,
    val title: String,
    val description: String = "",
    val photoUrl: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

data class LogEntry(
    val timestamp: Long = System.currentTimeMillis(),
    val level: String = "INFO",
    val message: String
)

data class BotStats(
    var activeUsers: Int = 0,
    var totalMessages: Int = 0,
    var interactionRate: Float = 0f
)

data class CodeSnapshot(
    val version: Int,
    val code: String,
    val timestamp: Long = System.currentTimeMillis()
)

data class Collaborator(
    val username: String,
    val role: String
)

object BotFatherProtocol {
    private val random = SecureRandom()
    private val tokenChars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789_-"
    private val usernameRegex = Regex("^[A-Za-z][A-Za-z0-9_]{3,31}$")
    private val commandRegex = Regex("^[a-z0-9_]{1,32}$")
    private val shortNameRegex = Regex("^[A-Za-z0-9_]{3,30}$")
    private val domainRegex = Regex("^(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,24}$")

    fun validateBotName(raw: String): String? {
        val trimmed = raw.trim()
        return if (trimmed.length in 1..64) trimmed else null
    }

    fun validateBotUsername(raw: String): Pair<Boolean, String?> {
        val cleaned = raw.trim().removePrefix("@").replace(" ", "")
        if (cleaned.length < 5 || cleaned.length > 32) return false to null
        if (!cleaned.lowercase().endsWith("bot")) return false to null
        if (!usernameRegex.matches(cleaned)) return false to null
        return true to cleaned
    }

    fun validateBotUsernameForMiniApp(raw: String): Pair<Boolean, String?> {
        val cleaned = raw.trim().removePrefix("@").replace(" ", "")
        if (cleaned.length < 5 || cleaned.length > 32) return false to null
        val lower = cleaned.lowercase()
        val hasAllowedSuffix = listOf("bot", "agent", "ai", "app", "game").any { lower.endsWith(it) }
        if (!hasAllowedSuffix) return false to null
        if (!usernameRegex.matches(cleaned)) return false to null
        return true to cleaned
    }

    fun validatePremiumBotUsername(raw: String): Pair<Boolean, String?> {
        val cleaned = raw.trim().removePrefix("@").replace(" ", "")
        if (cleaned.length < 5 || cleaned.length > 32) return false to null
        val lower = cleaned.lowercase()
        val hasAllowedSuffix = listOf("app", "agent", "ai", "game").any { lower.endsWith(it) }
        if (!hasAllowedSuffix) return false to null
        if (!usernameRegex.matches(cleaned)) return false to null
        return true to cleaned
    }

    fun generateBotId(): Long {
        val base = 1_000_000_000L
        val span = 8_999_999_999L
        return base + (Math.abs(random.nextLong()) % span)
    }

    fun generateTelegramToken(numericId: Long): String {
        val suffix = buildString(35) {
            append("AA")
            repeat(33) {
                append(tokenChars[random.nextInt(tokenChars.length)])
            }
        }
        return "$numericId:$suffix"
    }

    fun generateClientSecret(): String {
        return buildString(43) {
            repeat(43) {
                append(tokenChars[random.nextInt(tokenChars.length)])
            }
        }
    }

    fun parseCommandsText(input: String): List<BotCommand> {
        return input.lines()
            .mapNotNull { rawLine ->
                val line = rawLine.trim()
                if (line.isBlank()) return@mapNotNull null
                val separatorIndex = line.indexOf(" - ")
                if (separatorIndex <= 0) return@mapNotNull null
                val cmdName = line.substring(0, separatorIndex).trim().removePrefix("/").lowercase()
                val cmdDesc = line.substring(separatorIndex + 3).trim()
                if (!commandRegex.matches(cmdName)) return@mapNotNull null
                if (cmdDesc.length < 3 || cmdDesc.length > 256) return@mapNotNull null
                BotCommand("/$cmdName", cmdDesc)
            }
            .distinctBy { it.command.lowercase() }
            .take(100)
    }

    fun validateHttpsUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true)) return null
        return try {
            val url = URL(trimmed)
            if (url.protocol.equals("https", ignoreCase = true) && !url.host.isNullOrBlank() && url.host.contains(".")) {
                trimmed
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun normalizeDomain(raw: String): String? {
        var candidate = raw.trim().lowercase()
        candidate = candidate.removePrefix("https://").removePrefix("http://")
        val slashIndex = candidate.indexOf('/')
        if (slashIndex >= 0) {
            candidate = candidate.substring(0, slashIndex)
        }
        val colonIndex = candidate.indexOf(':')
        if (colonIndex >= 0) {
            candidate = candidate.substring(0, colonIndex)
        }
        return if (domainRegex.matches(candidate)) candidate else null
    }

    fun extractOrigin(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) return null
        if (trimmed.startsWith("internal://", ignoreCase = true)) {
            val host = trimmed.removePrefix("internal://").substringBefore("/").substringBefore("?").trim()
            return host.takeIf { it.isNotBlank() }?.let { "internal://$it" }
        }
        return try {
            val withScheme = if ("://" in trimmed) trimmed else "https://$trimmed"
            val url = URL(withScheme)
            val proto = url.protocol.lowercase()
            if ((proto == "https" || proto == "http") && !url.host.isNullOrBlank()) {
                val portSuffix = if (url.port != -1 && url.port != url.defaultPort) ":${url.port}" else ""
                "$proto://${url.host}$portSuffix"
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun validateShortName(raw: String): Boolean {
        return shortNameRegex.matches(raw.trim())
    }
}

class CustomBot(
    override var id: String,
    override var name: String,
    override var description: String,
    override var category: String,
    override var longDescription: String,
    override var commands: List<BotCommand> = emptyList(),
    var oauthToken: String? = null,
    var webhookUrl: String? = null,
    var rateLimit: Int = 100,
    var code: String = "fun handleMessage(msg: String): String {\n    return \"Echo from \$name: \$msg\"\n}",
    var snapshots: MutableList<CodeSnapshot> = mutableListOf(),
    var collaborators: MutableList<Collaborator> = mutableListOf(),
    var stats: BotStats = BotStats(),
    val logs: MutableList<LogEntry> = mutableListOf(),
    var about: String = "",
    var botPicUri: String? = null,
    var descriptionPictureUri: String? = null,
    var keyboardLayoutConfig: String? = null,
    var customCommands: List<BotCommand> = emptyList(),
    var paymentProviderToken: String? = null,
    val paymentProviders: MutableMap<String, String> = mutableMapOf(),
    var paymentsEnabled: Boolean = true,
    var domain: String? = null,
    var miniAppUrl: String? = null,
    var miniAppTitle: String? = null,
    var miniAppShortName: String? = null,
    var numericId: Long = 0L,
    var privacyPolicyUrl: String? = null,
    var isInlineEnabled: Boolean = false,
    var inlinePlaceholder: String? = null,
    var isInlineGeoEnabled: Boolean = false,
    var inlineFeedbackPercent: Int = 0,
    var allowGroups: Boolean = true,
    var privacyModeEnabled: Boolean = true,
    var businessModeEnabled: Boolean = false,
    var menuButtonText: String? = null,
    var menuButtonUrl: String? = null,
    var ownerUsername: String? = null,
    val webApps: MutableList<BotWebApp> = mutableListOf(),
    val games: MutableList<BotGame> = mutableListOf(),
    var monthlyActiveUsers: Int = 0,
    var extendedConfigJson: String? = null
) : Bot {
    fun readExtendedConfig(): BotExtendedConfig = BotExtendedConfig.fromJson(extendedConfigJson)

    fun writeExtendedConfig(config: BotExtendedConfig) {
        extendedConfigJson = config.toJson()
    }

    fun readMiniAppConfig(): MiniAppConfig = readMiniAppConfig(readExtendedConfig())

    private fun readMiniAppConfig(extended: BotExtendedConfig): MiniAppConfig {
        val legacyApps = webApps.filterNot { it.isInternal }.associateBy { it.shortName.lowercase() }
        val stored = extended.miniAppConfig
        if (stored != null) {
            val savedLinks = stored.directLinks.mapNotNull { link ->
                if (link.id.startsWith(LEGACY_DIRECT_LINK_PREFIX)) {
                    legacyApps[link.slug.lowercase()]?.toDirectLink(link.id)
                } else {
                    link
                }
            }
            val savedSlugs = savedLinks.mapTo(mutableSetOf()) { it.slug.lowercase() }
            return stored.copy(directLinks = savedLinks + legacyApps.values
                .filterNot { it.shortName.lowercase() in savedSlugs }
                .map { it.toDirectLink() })
        }

        val mainUrl = extended.mainAppUrl?.takeIf { it.isNotBlank() } ?: miniAppUrl.orEmpty()
        val legacyMainApp = webApps.firstOrNull { it.url == mainUrl }
        val legacySplash = extended.launchScreen
        val defaultSplash = BotLaunchScreenConfig()
        return MiniAppConfig(
            menuButton = MiniAppMenuButtonConfig(
                enabled = !menuButtonUrl.isNullOrBlank(),
                title = menuButtonText?.takeIf { it.isNotBlank() } ?: "Open",
                url = menuButtonUrl.orEmpty()
            ),
            mainApp = MiniAppMainAppConfig(
                enabled = mainUrl.isNotBlank(),
                url = mainUrl,
                launchMode = MiniAppLaunchMode.fromRaw(legacyMainApp?.launchMode ?: extended.mainAppMode)
            ),
            launchScreen = MiniAppLaunchScreenConfig(
                lightBgColor = migratedLaunchColor(legacySplash.lightBgColorHex, defaultSplash.lightBgColorHex),
                lightHeaderColor = migratedLaunchColor(legacySplash.lightHeaderColorHex, defaultSplash.lightHeaderColorHex),
                darkBgColor = migratedLaunchColor(legacySplash.darkBgColorHex, defaultSplash.darkBgColorHex),
                darkHeaderColor = migratedLaunchColor(legacySplash.darkHeaderColorHex, defaultSplash.darkHeaderColorHex)
            ),
            directLinks = legacyApps.values.map { it.toDirectLink() }
        )
    }

    fun writeMiniAppConfig(config: MiniAppConfig) {
        val extended = readExtendedConfig()
        val previous = readMiniAppConfig(extended)
        val previousLegacyLinks = previous.directLinks
            .filter { it.id.startsWith(LEGACY_DIRECT_LINK_PREFIX) }
            .associateBy { it.slug.lowercase() }
        val nextLinks = config.directLinks.associateBy { it.id }
        val apps = webApps.listIterator()
        while (apps.hasNext()) {
            val app = apps.next()
            if (app.isInternal) continue
            val previousLink = previousLegacyLinks[app.shortName.lowercase()] ?: continue
            val link = nextLinks[previousLink.id]
            if (link == null) {
                apps.remove()
            } else if (link != previousLink) {
                apps.set(app.copy(
                    shortName = link.slug,
                    title = link.title,
                    description = link.description,
                    url = link.targetUrl,
                    photoUrl = link.coverMediaUri
                ))
            }
            if (miniAppShortName.equals(previousLink.slug, ignoreCase = true)) {
                miniAppShortName = link?.slug
                miniAppUrl = link?.targetUrl
                miniAppTitle = link?.title
            }
        }
        menuButtonText = config.menuButton.title
        menuButtonUrl = config.menuButton.url.takeIf { config.menuButton.enabled && it.isNotBlank() }
        writeExtendedConfig(extended.copy(miniAppConfig = config))
    }

    fun updateMiniAppMenuButton(menuButton: MiniAppMenuButtonConfig) {
        menuButtonText = menuButton.title.takeIf { menuButton.enabled }
        menuButtonUrl = menuButton.url.takeIf { menuButton.enabled && it.isNotBlank() }
        val extended = readExtendedConfig()
        extended.miniAppConfig?.let { config ->
            writeExtendedConfig(extended.copy(miniAppConfig = config.copy(menuButton = menuButton)))
        }
    }

    fun updateLegacyPrimaryWebApp(app: BotWebApp?) {
        val previousUrl = miniAppUrl
        miniAppUrl = app?.url
        miniAppTitle = app?.title
        miniAppShortName = app?.shortName
        val extended = readExtendedConfig()
        val config = extended.miniAppConfig ?: return
        if (config.mainApp.enabled && config.mainApp.url == previousUrl) {
            val mainApp = config.mainApp.copy(enabled = app != null, url = app?.url.orEmpty())
            writeExtendedConfig(extended.copy(miniAppConfig = config.copy(mainApp = mainApp)))
        }
    }

    fun miniAppMenuButtonForChat(): MiniAppMenuButtonConfig? {
        val extended = readExtendedConfig()
        val config = readMiniAppConfig(extended)
        return config.menuButton.takeIf { it.enabled && isMiniAppLaunchUrl(it.url) }
            ?: config.mainApp.takeIf { extended.miniAppConfig == null && it.enabled && isMiniAppLaunchUrl(it.url) }?.let { legacy ->
                MiniAppMenuButtonConfig(enabled = true, title = config.menuButton.title, url = legacy.url)
            }
    }

    fun primaryMiniAppForProfile(): String? {
        val extended = readExtendedConfig()
        val config = readMiniAppConfig(extended)
        if (extended.miniAppConfig == null && config.menuButton.enabled && isMiniAppLaunchUrl(config.menuButton.url)) {
            return config.menuButton.url
        }
        return config.mainApp.url.takeIf { config.mainApp.enabled && isMiniAppLaunchUrl(it) }
    }

    private fun migratedLaunchColor(color: String, default: String): String? =
        color.takeIf { !it.equals(default, ignoreCase = true) && MiniAppThemeParams.isValidHex(it) }

    private fun BotWebApp.toDirectLink(id: String = LEGACY_DIRECT_LINK_PREFIX + shortName.lowercase()) =
        DirectLinkItem(id, shortName, url, title, description, photoUrl)

    fun ensureOidcConfig(): BotOidcConfig {
        val ext = readExtendedConfig()
        val raw = ext.oidcConfig
        val resolvedNumericId = if (numericId > 0L) numericId else BotFatherProtocol.generateBotId()
        val resolvedClientId = raw.clientId.ifBlank { resolvedNumericId.toString() }
        val resolvedSecret = raw.clientSecret.ifBlank { BotFatherProtocol.generateClientSecret() }
        val migratedAndroid = if (raw.nativeAndroidApps.isEmpty() && (raw.androidPackage.isNotBlank() || raw.androidSha256.isNotBlank())) {
            listOf(BotNativeAndroidApp(packageName = raw.androidPackage, sha256Fingerprint = raw.androidSha256))
        } else {
            raw.nativeAndroidApps
        }
        val migratedIos = if (raw.nativeIosApps.isEmpty() && (raw.iosBundleId.isNotBlank() || raw.iosTeamId.isNotBlank())) {
            listOf(BotNativeIosApp(teamId = raw.iosTeamId, bundleId = raw.iosBundleId))
        } else {
            raw.nativeIosApps
        }
        val validAlgs = setOf("RS256", "ES256", "EdDSA", "ES256K")
        val resolvedAlg = raw.signingAlgorithm.takeIf { it in validAlgs } ?: "RS256"
        return raw.copy(
            enabled = true,
            clientId = resolvedClientId,
            clientSecret = resolvedSecret,
            nativeAndroidApps = migratedAndroid,
            nativeIosApps = migratedIos,
            signingAlgorithm = resolvedAlg
        )
    }

    fun collectAvailableMiniAppTargets(): List<BotOidcLinkBinding> {
        val miniCfg = readMiniAppConfig()
        val items = mutableListOf<BotOidcLinkBinding>()
        val seenKeys = mutableSetOf<String>()

        if (miniCfg.mainApp.enabled && miniCfg.mainApp.url.isNotBlank()) {
            val url = miniCfg.mainApp.url.trim()
            items.add(
                BotOidcLinkBinding(
                    url = url,
                    targetType = "MAIN_APP",
                    miniAppKey = "main_app",
                    miniAppTitle = "Main App",
                    miniAppUrl = url
                )
            )
            seenKeys.add("main:${url.lowercase()}")
        }
        if (miniCfg.menuButton.enabled && miniCfg.menuButton.url.isNotBlank()) {
            val url = miniCfg.menuButton.url.trim()
            val label = miniCfg.menuButton.title.ifBlank { "Menu Button" }
            items.add(
                BotOidcLinkBinding(
                    url = url,
                    targetType = "MENU_BUTTON",
                    miniAppKey = "menu_button",
                    miniAppTitle = "Menu: $label",
                    miniAppUrl = url
                )
            )
            seenKeys.add("menu:${url.lowercase()}")
        }
        miniCfg.directLinks.forEach { link ->
            val targetUrl = link.targetUrl.trim()
            if (targetUrl.isNotBlank()) {
                items.add(
                    BotOidcLinkBinding(
                        url = targetUrl,
                        targetType = "DIRECT_LINK",
                        miniAppKey = link.slug,
                        miniAppTitle = "${link.title.ifBlank { link.slug }} (t.me/$id/${link.slug})",
                        miniAppUrl = targetUrl
                    )
                )
                seenKeys.add("dl:${link.slug.lowercase()}")
            }
        }
        webApps.forEach { app ->
            val appUrl = app.url.trim()
            val key = if (app.isInternal) "internal:${app.shortName.lowercase()}" else "dl:${app.shortName.lowercase()}"
            if (appUrl.isNotBlank() && key !in seenKeys) {
                items.add(
                    BotOidcLinkBinding(
                        url = appUrl,
                        targetType = if (app.isInternal) "INTERNAL_APP" else "DIRECT_LINK",
                        miniAppKey = app.shortName,
                        miniAppTitle = "${app.title.ifBlank { app.shortName }} (t.me/$id/${app.shortName})",
                        miniAppUrl = appUrl
                    )
                )
                seenKeys.add(key)
            }
        }
        return items
    }

    fun getOrderedUsernames(): List<BotAdditionalUsername> {
        val cfg = readExtendedConfig()
        val baseItem = BotAdditionalUsername(username = id, isPremium = false, isActive = true)
        val byLower = linkedMapOf<String, BotAdditionalUsername>()
        byLower[id.lowercase()] = baseItem
        cfg.additionalUsernames.forEach { extra ->
            if (!extra.username.equals(id, ignoreCase = true) && extra.username.isNotBlank()) {
                byLower[extra.username.lowercase()] = extra
            }
        }
        val ordered = mutableListOf<BotAdditionalUsername>()
        cfg.usernameOrder.forEach { key ->
            byLower.remove(key.lowercase())?.let { ordered.add(it) }
        }
        ordered.addAll(byLower.values)
        return ordered
    }

    fun getPrimaryUsername(): String {
        return getOrderedUsernames().firstOrNull { it.isActive }?.username ?: id
    }

    fun localizedName(langCode: String = java.util.Locale.getDefault().language): String {
        val loc = readExtendedConfig().localizations.firstOrNull {
            it.languageCode.equals(langCode, ignoreCase = true)
        }
        return loc?.name?.takeIf { it.isNotBlank() } ?: name
    }

    fun localizedAbout(langCode: String = java.util.Locale.getDefault().language): String {
        val loc = readExtendedConfig().localizations.firstOrNull {
            it.languageCode.equals(langCode, ignoreCase = true)
        }
        return loc?.about?.takeIf { it.isNotBlank() } ?: about
    }

    fun localizedDescription(langCode: String = java.util.Locale.getDefault().language): String {
        val loc = readExtendedConfig().localizations.firstOrNull {
            it.languageCode.equals(langCode, ignoreCase = true)
        }
        return loc?.description?.takeIf { it.isNotBlank() } ?: description
    }

    fun getCommandsForLanguage(languageCode: String = ""): List<BotCommandConfig> {
        val cfg = readExtendedConfig()
        val normalizedLang = languageCode.trim().lowercase()
        val configuredForLang = cfg.commandConfigs
            .filter { it.languageCode.trim().lowercase() == normalizedLang }
            .map { it.copy(command = "/" + it.command.removePrefix("/").lowercase()) }
        if (normalizedLang.isNotEmpty()) {
            return configuredForLang.distinctBy { it.command.lowercase() }
        }
        val byKey = linkedMapOf<String, BotCommandConfig>()
        configuredForLang.forEach { item ->
            byKey[item.command.lowercase()] = item
        }
        (commands + customCommands).forEach { cmd ->
            val normalized = "/" + cmd.command.removePrefix("/").lowercase()
            if (!byKey.containsKey(normalized)) {
                byKey[normalized] = BotCommandConfig(
                    command = normalized,
                    description = cmd.description,
                    scopeDirect = true,
                    scopeGroups = true,
                    scopeGroupAdmins = true,
                    ephemeral = false,
                    languageCode = ""
                )
            }
        }
        return byKey.values.toList()
    }

    fun replaceCommandsForLanguage(languageCode: String, nextList: List<BotCommandConfig>) {
        val normalizedLang = languageCode.trim().lowercase()
        val cleaned = nextList
            .map {
                val cleanName = it.command.trim().removePrefix("/").lowercase().replace(" ", "_")
                it.copy(
                    command = "/$cleanName",
                    description = it.description.trim(),
                    languageCode = normalizedLang
                )
            }
            .distinctBy { it.command.lowercase() }
        val cfg = readExtendedConfig()
        val preservedOtherLangs = cfg.commandConfigs.filter {
            it.languageCode.trim().lowercase() != normalizedLang
        }
        val merged = preservedOtherLangs + cleaned
        if (normalizedLang.isEmpty()) {
            customCommands = cleaned.map { BotCommand(it.command, it.description) }
        }
        writeExtendedConfig(cfg.copy(commandConfigs = merged))
    }

    fun getEffectiveCommandsForChat(
        isGroup: Boolean,
        isAdmin: Boolean = true,
        languageCode: String = java.util.Locale.getDefault().language
    ): List<BotCommandConfig> {
        val localized = if (languageCode.isNotBlank()) getCommandsForLanguage(languageCode) else emptyList()
        val base = localized.ifEmpty { getCommandsForLanguage("") }
        return base.filter { cmd ->
            when (cmd.manualScopeType) {
                "all_private_chats" -> !isGroup
                "all_group_chats" -> isGroup
                "all_chat_administrators", "chat_administrators" -> isGroup && isAdmin
                else -> if (!isGroup) cmd.scopeDirect else (cmd.scopeGroups || (isAdmin && cmd.scopeGroupAdmins))
            }
        }
    }

    fun countConfiguredCommands(): Int {
        val cfg = readExtendedConfig()
        val keys = linkedSetOf<String>()
        (commands + customCommands).forEach {
            keys.add(it.command.removePrefix("/").lowercase())
        }
        cfg.commandConfigs.forEach {
            keys.add(it.command.removePrefix("/").lowercase())
        }
        return keys.size
    }
    fun hasActivePremiumUsername(): Boolean {
        return readExtendedConfig().additionalUsernames.any { it.isPremium && it.isActive }
    }

    fun normalizedGroupAdminRights(): List<String> =
        BotAdminRightsCatalog.normalizeGroupRights(readExtendedConfig().groupAdminRights)

    fun normalizedChannelAdminRights(): List<String> =
        BotAdminRightsCatalog.normalizeChannelRights(readExtendedConfig().channelAdminRights)

    fun effectiveInlineFeedbackLabel(): String {
        val ext = readExtendedConfig()
        if (ext.inlineFeedbackProbability.isNotBlank()) return ext.inlineFeedbackProbability
        return when (inlineFeedbackPercent) {
            0 -> "0%"
            1 -> "1%"
            10 -> "10%"
            100 -> "100%"
            else -> "${inlineFeedbackPercent}%"
        }
    }

    fun canUserInteract(senderId: String, senderUsername: String? = null): Boolean {
        val ext = readExtendedConfig()
        if (!ext.restrictBotUsage) return true
        val ownerClean = ownerUsername?.trim()?.removePrefix("@").orEmpty()
        val senderUserClean = senderUsername?.trim()?.removePrefix("@").orEmpty()
        if (ownerClean.isNotBlank() && senderUserClean.equals(ownerClean, ignoreCase = true)) {
            return true
        }
        if (senderId == "you" || senderId.isBlank()) return true
        if (ext.allowedUserIds.any { it == senderId }) return true
        // Owner's personal account when ownerUsername is not set or matches
        return ownerClean.isBlank() && ext.allowedUserIds.isEmpty()
    }

    fun matchesMention(messageText: String): Boolean {
        val usernames = getOrderedUsernames().map { it.username.removePrefix("@") } + id + name
        return usernames.filter { it.isNotBlank() }.any { candidate ->
            messageText.contains("@$candidate", ignoreCase = true)
        }
    }

    fun shouldRespondInGroup(
        messageText: String,
        isBotGroupMember: Boolean,
        isReplyToBot: Boolean,
        isSenderBot: Boolean
    ): Boolean {
        val ext = readExtendedConfig()
        if (isSenderBot && !ext.botToBotMode) return false
        val isMentioned = matchesMention(messageText)
        if (!isBotGroupMember) {
            return ext.guestChatMode && isMentioned
        }
        if (!allowGroups) return false
        if (!privacyModeEnabled) return true
        return isMentioned || isReplyToBot || messageText.trimStart().startsWith("/")
    }

    fun applyGroupPermissionsToMember(member: GroupMember): GroupMember {
        val rights = normalizedGroupAdminRights().toSet()
        val hasAdminRights = rights.isNotEmpty()
        return member.copy(
            isAdmin = hasAdminRights,
            role = if (hasAdminRights) "admin" else "bot",
            canChangeChannelInfo = "Change Group Info" in rights || "Manage Group" in rights,
            canDeleteMessages = "Delete Messages" in rights,
            canBanUsers = "Restrict Users" in rights,
            canManageInvites = "Invite New Users" in rights,
            canAddAdmins = "Add New Admins" in rights,
            canManageStreams = "Manage Video Chats" in rights,
            canPostStories = "Post stories" in rights,
            canEditStories = "Edit stories" in rights,
            canDeleteStories = "Delete stories" in rights,
            canReadMessages = !privacyModeEnabled || hasAdminRights,
            canSendMessages = allowGroups
        )
    }

    fun applyChannelPermissionsToMember(member: GroupMember): GroupMember {
        val rights = normalizedChannelAdminRights().toSet()
        val hasAdminRights = rights.isNotEmpty()
        return member.copy(
            isAdmin = hasAdminRights,
            role = if (hasAdminRights) "admin" else "bot",
            canChangeChannelInfo = "Change Channel Info" in rights || "Manage Channel" in rights,
            canPostMessages = "Post Messages" in rights,
            canEditMessages = "Edit Messages" in rights,
            canDeleteMessages = "Delete Messages" in rights,
            canBanUsers = "Restrict Users" in rights,
            canAddAdmins = "Add New Admins" in rights,
            canManageInvites = "Invite New Users" in rights,
            canManageStreams = "Manage Live Streams" in rights,
            canAccessDirectMessages = "Manage direct messages" in rights,
            canPostStories = "Post stories" in rights,
            canEditStories = "Edit stories" in rights,
            canDeleteStories = "Delete stories" in rights
        )
    }

    fun buildInlineReplyMenuRows(primaryAppUrl: String? = primaryMiniAppForProfile()): List<List<InlineKeyboardButton>> {
        val ext = readExtendedConfig()
        if (!ext.inlineReplyMenuEnabled) return emptyList()
        val configured = ext.inlineReplyMenuButtons.filter { it.text.isNotBlank() }
        if (configured.isEmpty()) return emptyList()
        return configured
            .sortedWith(compareBy<BotInlineMenuButton> { it.row.coerceIn(0, 4) })
            .groupBy { it.row.coerceIn(0, 4) }
            .toSortedMap()
            .values
            .map { rowButtons ->
                rowButtons.map { btn ->
                    when (btn.actionType.uppercase()) {
                        "COMMAND" -> {
                            val cmd = "/" + btn.payload.trim().ifBlank { "start" }.removePrefix("/")
                            InlineKeyboardButton(text = btn.text.trim(), callbackData = "menu_cmd:$cmd")
                        }
                        "URL" -> {
                            val url = btn.payload.trim().ifBlank { "https://t.me/${getPrimaryUsername()}" }
                            InlineKeyboardButton(text = btn.text.trim(), url = url)
                        }
                        "MINI_APP" -> {
                            val appUrl = btn.payload.trim().ifBlank {
                                primaryAppUrl ?: miniAppMenuButtonForChat()?.url ?: "internal://$id/main"
                            }
                            InlineKeyboardButton(
                                text = btn.text.trim(),
                                url = appUrl,
                                webApp = WebAppInfo(appUrl)
                            )
                        }
                        "SWITCH_INLINE" -> {
                            val query = btn.payload.trim()
                            val switchValue = if (query.isBlank()) "@${getPrimaryUsername()} " else "@${getPrimaryUsername()} $query"
                            InlineKeyboardButton(
                                text = btn.text.trim(),
                                switchInlineQueryCurrentChat = switchValue
                            )
                        }
                        else -> {
                            val data = btn.payload.trim().ifBlank { btn.text.trim() }
                            InlineKeyboardButton(text = btn.text.trim(), callbackData = "menu_cb:$data")
                        }
                    }
                }
            }
    }

    fun buildMergedReplyMarkupJson(
        commandRows: List<List<InlineKeyboardButton>>,
        isCommandReply: Boolean
    ): String? {
        val ext = readExtendedConfig()
        val includeMenu = ext.inlineReplyMenuEnabled &&
            (ext.inlineReplyMenuScope == "ALL_REPLIES" || isCommandReply)
        val menuRows = if (includeMenu) buildInlineReplyMenuRows() else emptyList()
        val combined = commandRows + menuRows
        if (combined.isEmpty()) return null
        return BotApiMoshi.moshi.adapter(InlineKeyboardMarkup::class.java)
            .toJson(InlineKeyboardMarkup(combined))
    }

    override suspend fun onCallbackQuery(
        callbackData: String,
        messageId: String,
        chat: Chat,
        repository: MessengerRepository
    ) {
        handleInput(callbackData, chat, repository, messageId)
    }

    override suspend fun onMessageReceived(
        messageText: String,
        chat: Chat,
        repository: MessengerRepository
    ) {
        handleInput(messageText, chat, repository, null)
    }

    private suspend fun handleInput(
        messageText: String,
        chat: Chat,
        repository: MessengerRepository,
        messageIdToEdit: String?
    ) {
        stats.totalMessages++
        stats.activeUsers = (stats.activeUsers + 1).coerceAtMost(1000)
        stats.interactionRate = if (stats.activeUsers > 0) stats.totalMessages.toFloat() / stats.activeUsers else 0f
        if (monthlyActiveUsers == 0) monthlyActiveUsers = 1

        val ext = readExtendedConfig()
        if (messageIdToEdit != null) {
            val inlineId = if (ext.inlineStyleCallbacks != "OFF") messageIdToEdit else "none"
            logs.add(LogEntry(message = "CallbackQuery [inline_style=${ext.inlineStyleCallbacks}, inline_message_id=$inlineId]: $messageText"))
        } else {
            logs.add(LogEntry(message = "Received message from ${chat.id}: $messageText"))
        }

        if (messageIdToEdit == null && !webhookUrl.isNullOrBlank()) {
            logs.add(LogEntry(message = "Dispatching to webhook: $webhookUrl"))
            try {
                val responseText = withContext(Dispatchers.IO) {
                    val url = URL(webhookUrl)
                    val conn = url.openConnection() as HttpURLConnection
                    conn.requestMethod = "POST"
                    conn.setRequestProperty("Content-Type", "application/json")
                    conn.doOutput = true

                    val payload = org.json.JSONObject().apply {
                        put("update_type", "message")
                        put("bot_id", id)
                        put(
                            "message",
                            org.json.JSONObject().apply {
                                put("text", messageText)
                                put("chat_id", chat.id)
                            }
                        )
                    }.toString()

                    conn.outputStream.use { os ->
                        val input = payload.toByteArray(Charsets.UTF_8)
                        os.write(input, 0, input.size)
                    }

                    val responseCode = conn.responseCode
                    if (responseCode in 200..299) {
                        conn.inputStream.bufferedReader().readText()
                    } else {
                        null
                    }
                }
                logs.add(LogEntry(message = "Webhook dispatched successfully."))
                if (!responseText.isNullOrBlank()) {
                    var reply = responseText
                    if (responseText.contains("\"text\":")) {
                        val textMatch = "\"text\"\\s*:\\s*\"([^\"]+)\"".toRegex().find(responseText)
                        if (textMatch != null) {
                            reply = textMatch.groupValues[1]
                        }
                    }
                    logs.add(LogEntry(message = "Webhook reply: $reply"))
                    sendCustomReply(
                        text = reply,
                        chatId = chat.id,
                        repository = repository,
                        buttonsData = buildMergedReplyMarkupJson(emptyList(), isCommandReply = false),
                        messageIdToEdit = null
                    )
                }
                return
            } catch (e: Exception) {
                logs.add(LogEntry(level = "ERROR", message = "Webhook failed: ${e.message}"))
            }
        }

        val effectiveInput = when {
            messageText.startsWith("menu_cmd:") -> messageText.removePrefix("menu_cmd:").trim()
            messageText.startsWith("menu_cb:") -> {
                val actionLabel = messageText.removePrefix("menu_cb:").trim()
                val shouldEditInPlace = messageIdToEdit != null && ext.inlineStyleCallbacks != "OFF"
                val replyBody = "⚡ Выбрано: «$actionLabel»\n🤖 $name (@${getPrimaryUsername()})"
                sendCustomReply(
                    text = replyBody,
                    chatId = chat.id,
                    repository = repository,
                    buttonsData = buildMergedReplyMarkupJson(emptyList(), isCommandReply = true),
                    messageIdToEdit = if (shouldEditInPlace) messageIdToEdit else null
                )
                return
            }
            else -> messageText
        }

        val editMessageId = if (messageIdToEdit != null && ext.inlineStyleCallbacks != "OFF") {
            messageIdToEdit
        } else {
            null
        }

        val trimmed = effectiveInput.trim()
        val firstToken = trimmed.substringBefore(" ")
        val normalizedCmd = "/" + firstToken.removePrefix("/").substringBefore("@").lowercase()
        val commandArgs = if (trimmed.contains(" ")) trimmed.substringAfter(" ").trim() else ""
        val effectiveCmds = getEffectiveCommandsForChat(
            isGroup = chat.isGroup,
            isAdmin = true
        )
        val allCmds = (effectiveCmds.map { BotCommand(it.command, it.description) } + commands + customCommands)
            .distinctBy { "/" + it.command.removePrefix("/").lowercase() }
        val matchedConfig = effectiveCmds.find {
            "/" + it.command.removePrefix("/").lowercase() == normalizedCmd
        } ?: getCommandsForLanguage("").find {
            "/" + it.command.removePrefix("/").lowercase() == normalizedCmd
        }

        fun formatTemplate(template: String): String {
            return template
                .replace("{bot}", name)
                .replace("{username}", "@${getPrimaryUsername()}")
                .replace("{chat}", chat.title)
                .replace("{args}", commandArgs)
        }

        fun buildActionRows(cfg: BotCommandConfig?): List<List<InlineKeyboardButton>> {
            val btnText = cfg?.actionButtonText?.trim().orEmpty()
            if (btnText.isBlank()) return emptyList()
            val btnUrl = cfg?.actionButtonUrl?.trim().orEmpty()
            val button = if (btnUrl.startsWith("https://", ignoreCase = true) || btnUrl.startsWith("internal://", ignoreCase = true)) {
                InlineKeyboardButton(text = btnText, url = btnUrl)
            } else {
                InlineKeyboardButton(text = btnText, callbackData = btnUrl.ifBlank { cfg?.command ?: normalizedCmd })
            }
            return listOf(listOf(button))
        }

        val ephemeralPrefix = if (matchedConfig?.ephemeral == true && chat.isGroup) {
            "👁 Только для вас:\n"
        } else {
            ""
        }

        when {
            normalizedCmd == "/start" -> {
                if (matchedConfig != null && matchedConfig.customReply.isNotBlank()) {
                    val textBody = ephemeralPrefix + formatTemplate(matchedConfig.customReply)
                    sendCustomReply(
                        text = textBody,
                        chatId = chat.id,
                        repository = repository,
                        buttonsData = buildMergedReplyMarkupJson(buildActionRows(matchedConfig), isCommandReply = true),
                        messageIdToEdit = editMessageId
                    )
                } else {
                    val locName = localizedName()
                    val intro = localizedDescription().takeIf { it.isNotBlank() }
                        ?: longDescription.takeIf { it.isNotBlank() }
                        ?: localizedAbout().takeIf { it.isNotBlank() }
                        ?: "Привет! Я $locName (@${getPrimaryUsername()})."
                    val cmdListText = if (allCmds.isNotEmpty()) {
                        "\n\nДоступные команды:\n" + allCmds.joinToString("\n") {
                            "/${it.command.removePrefix("/")} — ${it.description}"
                        }
                    } else {
                        ""
                    }
                    val customRows = buildActionRows(matchedConfig)
                    val menuButton = miniAppMenuButtonForChat()
                    val appUrl = menuButton?.url ?: primaryMiniAppForProfile()
                    val baseRows = customRows.ifEmpty {
                        if (appUrl != null) {
                            val label = menuButton?.title?.takeIf { it.isNotBlank() }
                                ?: miniAppTitle?.takeIf { it.isNotBlank() }
                                ?: "Открыть приложение"
                            listOf(listOf(InlineKeyboardButton(text = label, url = appUrl)))
                        } else {
                            emptyList()
                        }
                    }
                    sendCustomReply(
                        text = "$ephemeralPrefix$intro$cmdListText",
                        chatId = chat.id,
                        repository = repository,
                        buttonsData = buildMergedReplyMarkupJson(baseRows, isCommandReply = true),
                        messageIdToEdit = editMessageId
                    )
                }
            }
            normalizedCmd == "/help" -> {
                if (matchedConfig != null && matchedConfig.customReply.isNotBlank()) {
                    sendCustomReply(
                        text = ephemeralPrefix + formatTemplate(matchedConfig.customReply),
                        chatId = chat.id,
                        repository = repository,
                        buttonsData = buildMergedReplyMarkupJson(buildActionRows(matchedConfig), isCommandReply = true),
                        messageIdToEdit = editMessageId
                    )
                } else {
                    val helpBody = if (allCmds.isNotEmpty()) {
                        "Команды бота $name:\n" + allCmds.joinToString("\n") {
                            "/${it.command.removePrefix("/")} — ${it.description}"
                        }
                    } else {
                        "Бот $name (@$id) готов к работе. Отправьте сообщение или настройте команды через @BotFather."
                    }
                    sendCustomReply(
                        text = "$ephemeralPrefix$helpBody",
                        chatId = chat.id,
                        repository = repository,
                        buttonsData = buildMergedReplyMarkupJson(buildActionRows(matchedConfig), isCommandReply = true),
                        messageIdToEdit = editMessageId
                    )
                }
            }
            trimmed.startsWith("/") -> {
                val matched = allCmds.find {
                    "/" + it.command.removePrefix("/").lowercase() == normalizedCmd
                }
                if (matchedConfig != null || matched != null) {
                    val body = if (matchedConfig != null && matchedConfig.customReply.isNotBlank()) {
                        formatTemplate(matchedConfig.customReply)
                    } else {
                        val cmdDisplay = (matchedConfig?.command ?: matched?.command ?: normalizedCmd).removePrefix("/")
                        val descDisplay = matchedConfig?.description ?: matched?.description.orEmpty()
                        "Выполнена команда /$cmdDisplay: $descDisplay"
                    }
                    sendCustomReply(
                        text = "$ephemeralPrefix$body",
                        chatId = chat.id,
                        repository = repository,
                        buttonsData = buildMergedReplyMarkupJson(buildActionRows(matchedConfig), isCommandReply = true),
                        messageIdToEdit = editMessageId
                    )
                } else {
                    sendCustomReply(
                        text = "Неизвестная команда $normalizedCmd. Используйте /help.",
                        chatId = chat.id,
                        repository = repository,
                        buttonsData = buildMergedReplyMarkupJson(emptyList(), isCommandReply = true),
                        messageIdToEdit = editMessageId
                    )
                }
            }
            else -> {
                val reply = "Echo from $name: $trimmed"
                logs.add(LogEntry(message = "Replied: $reply"))
                sendCustomReply(
                    text = reply,
                    chatId = chat.id,
                    repository = repository,
                    buttonsData = buildMergedReplyMarkupJson(emptyList(), isCommandReply = false),
                    messageIdToEdit = editMessageId
                )
            }
        }
    }

    private suspend fun sendCustomReply(
        text: String,
        chatId: String,
        repository: MessengerRepository,
        buttonsData: String?,
        messageIdToEdit: String? = null
    ) {
        val sanitizedText = MessageSanitizer.sanitize(text)
        if (messageIdToEdit != null) {
            val existingMsg = repository.getDecryptedMessageById(messageIdToEdit)
            if (existingMsg != null) {
                repository.updateMessageEncrypted(
                    existingMsg.copy(
                        text = sanitizedText,
                        buttonsData = buttonsData
                    )
                )
                return
            }
        }
        val replyMsg = Message(
            id = UUID.randomUUID().toString(),
            chatId = chatId,
            senderId = "bot_$id",
            text = sanitizedText,
            buttonsData = buttonsData,
            timestamp = System.currentTimeMillis()
        )
        repository.insertMessageAndUpdateChat(replyMsg, sanitizedText, name)
    }
}
