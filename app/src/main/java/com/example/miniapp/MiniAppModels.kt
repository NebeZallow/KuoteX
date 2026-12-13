package com.example.miniapp

import android.net.Uri
import com.example.ui.UserAccount
import com.example.ui.botapi.Bot
import com.example.ui.botapi.CustomBot
import org.json.JSONObject
import java.net.URLEncoder
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

enum class MiniAppLaunchMode {
    COMPACT,
    FULLSIZE,
    FULLSCREEN;

    companion object {
        fun fromRaw(raw: String?): MiniAppLaunchMode = when (raw?.trim()?.uppercase()) {
            "COMPACT" -> COMPACT
            "FULLSCREEN" -> FULLSCREEN
            else -> FULLSIZE
        }
    }
}

data class MiniAppThemeParams(
    val bgColor: String,
    val textColor: String,
    val hintColor: String,
    val linkColor: String,
    val buttonColor: String,
    val buttonTextColor: String,
    val secondaryBgColor: String,
    val headerBgColor: String,
    val bottomBarBgColor: String,
    val accentTextColor: String,
    val sectionBgColor: String,
    val sectionHeaderTextColor: String,
    val sectionSeparatorColor: String,
    val subtitleTextColor: String,
    val destructiveTextColor: String
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("bg_color", bgColor)
        put("text_color", textColor)
        put("hint_color", hintColor)
        put("link_color", linkColor)
        put("button_color", buttonColor)
        put("button_text_color", buttonTextColor)
        put("secondary_bg_color", secondaryBgColor)
        put("header_bg_color", headerBgColor)
        put("bottom_bar_bg_color", bottomBarBgColor)
        put("accent_text_color", accentTextColor)
        put("section_bg_color", sectionBgColor)
        put("section_header_text_color", sectionHeaderTextColor)
        put("section_separator_color", sectionSeparatorColor)
        put("subtitle_text_color", subtitleTextColor)
        put("destructive_text_color", destructiveTextColor)
    }

    companion object {
        fun create(
            isDark: Boolean,
            bgHex: String? = null,
            headerHex: String? = null,
            accentHex: String? = null
        ): MiniAppThemeParams {
            val accent = accentHex?.takeIf { isValidHex(it) } ?: if (isDark) "#3E88F7" else "#2AABEE"
            val bg = bgHex?.takeIf { isValidHex(it) } ?: if (isDark) "#17212B" else "#FFFFFF"
            val header = headerHex?.takeIf { isValidHex(it) } ?: if (isDark) "#1F2A36" else "#F4F6F9"
            return if (isDark) {
                MiniAppThemeParams(
                    bgColor = bg,
                    textColor = "#F5F7FA",
                    hintColor = "#7E90A6",
                    linkColor = accent,
                    buttonColor = accent,
                    buttonTextColor = "#FFFFFF",
                    secondaryBgColor = "#0E1621",
                    headerBgColor = header,
                    bottomBarBgColor = "#1F2A36",
                    accentTextColor = accent,
                    sectionBgColor = "#1E2A38",
                    sectionHeaderTextColor = accent,
                    sectionSeparatorColor = "#101923",
                    subtitleTextColor = "#8EA1B8",
                    destructiveTextColor = "#FF595A"
                )
            } else {
                MiniAppThemeParams(
                    bgColor = bg,
                    textColor = "#111827",
                    hintColor = "#707579",
                    linkColor = accent,
                    buttonColor = accent,
                    buttonTextColor = "#FFFFFF",
                    secondaryBgColor = "#F1F3F6",
                    headerBgColor = header,
                    bottomBarBgColor = "#F4F6F9",
                    accentTextColor = accent,
                    sectionBgColor = "#FFFFFF",
                    sectionHeaderTextColor = accent,
                    sectionSeparatorColor = "#E5E7EB",
                    subtitleTextColor = "#6B7280",
                    destructiveTextColor = "#E53935"
                )
            }
        }

        fun isValidHex(hex: String): Boolean {
            return Regex("^#([A-Fa-f0-9]{6}|[A-Fa-f0-9]{8})$").matches(hex.trim())
        }
    }
}

data class MiniAppSafeAreaInset(
    val top: Int = 0,
    val bottom: Int = 0,
    val left: Int = 0,
    val right: Int = 0
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("top", top)
        put("bottom", bottom)
        put("left", left)
        put("right", right)
    }
}

data class MiniAppBottomButtonState(
    val type: String, // "main" | "secondary"
    val text: String = if (type == "main") "Continue" else "Cancel",
    val colorHex: String? = null,
    val textColorHex: String? = null,
    val isVisible: Boolean = false,
    val isActive: Boolean = true,
    val isProgressVisible: Boolean = false,
    val hasShineEffect: Boolean = false,
    val position: String = "left" // "left", "right", "top", "bottom" (SecondaryButton only)
)

data class MiniAppPopupButton(
    val id: String,
    val type: String, // "default", "ok", "close", "cancel", "destructive"
    val text: String
)

data class MiniAppPopupRequest(
    val title: String?,
    val message: String,
    val buttons: List<MiniAppPopupButton>
)

data class MiniAppQrScanRequest(
    val text: String?
)

enum class MiniAppPermissionType {
    WRITE_ACCESS,
    CONTACT,
    EMOJI_STATUS,
    OIDC_AUTH
}

data class MiniAppPermissionPrompt(
    val type: MiniAppPermissionType,
    val title: String,
    val message: String,
    val summary: String? = null
)

data class MiniAppOidcAuthRequest(
    val reqId: String,
    val scope: String = "openid profile",
    val nonce: String = "",
    val state: String = "",
    val redirectUri: String = "",
    val pageOrigin: String = "",
    val requestWriteAccess: Boolean = false
)

data class MiniAppDownloadRequest(
    val url: String,
    val fileName: String
)

data class MiniAppInitBundle(
    val rawInitData: String,
    val initDataUnsafeJson: String,
    val startParam: String?
)

object MiniAppInitDataBuilder {
    fun extractStartParam(url: String): String? {
        return runCatching {
            val uri = Uri.parse(url)
            uri.getQueryParameter("startapp")
                ?: uri.getQueryParameter("tgWebAppStartParam")
                ?: uri.fragment?.let { frag ->
                    val queryPart = frag.substringAfter('?', frag)
                    queryPart.split('&')
                        .mapNotNull { part ->
                            val idx = part.indexOf('=')
                            if (idx <= 0) null
                            else part.substring(0, idx) to Uri.decode(part.substring(idx + 1))
                        }
                        .firstOrNull { (k, _) -> k == "startapp" || k == "tgWebAppStartParam" }
                        ?.second
                }
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    fun build(
        account: UserAccount?,
        bot: Bot?,
        botId: String,
        chatId: String?,
        url: String,
        fallbackInitData: String = ""
    ): MiniAppInitBundle {
        val startParam = extractStartParam(url)
        val authDate = System.currentTimeMillis() / 1000L
        val numericUserId = computeNumericId(account?.id ?: "kuotex_guest")
        val fullName = account?.displayName?.trim()?.ifBlank { "KuoteX User" } ?: "KuoteX User"
        val nameParts = fullName.split(" ", limit = 2)
        val firstName = nameParts.firstOrNull().orEmpty().ifBlank { "User" }
        val lastName = nameParts.getOrNull(1).orEmpty()
        val username = account?.username?.trim()?.removePrefix("@")?.takeIf { it.isNotBlank() }
        val languageCode = java.util.Locale.getDefault().language.takeIf { it.isNotBlank() } ?: "ru"

        val userJson = JSONObject().apply {
            put("id", numericUserId)
            put("first_name", firstName)
            if (lastName.isNotBlank()) put("last_name", lastName)
            if (username != null) put("username", username)
            put("language_code", languageCode)
            put("is_premium", account?.customStatus?.isNotBlank() == true)
            put("allows_write_to_pm", true)
            account?.profilePicUrl?.takeIf { it.isNotBlank() }?.let { put("photo_url", it) }
        }

        val chatInstance = computeNumericId("${account?.id ?: "guest"}_${botId}_${chatId ?: botId}").toString()
        val queryId = "AAH${numericUserId.toString().take(8)}KTX${authDate % 100000}"

        val params = sortedMapOf<String, String>(
            "auth_date" to authDate.toString(),
            "chat_instance" to chatInstance,
            "chat_type" to if (chatId.isNullOrBlank() || chatId == botId) "sender" else "private",
            "query_id" to queryId,
            "user" to userJson.toString()
        )
        if (!startParam.isNullOrBlank()) {
            params["start_param"] = startParam
        }

        val botToken = (bot as? CustomBot)?.oauthToken?.takeIf { it.isNotBlank() } ?: "kuotex_bot_$botId"
        val dataCheckString = params.entries.joinToString("\n") { "${it.key}=${it.value}" }
        val hash = computeTelegramInitDataHash(dataCheckString, botToken)

        val encodedQuery = buildString {
            params.forEach { (k, v) ->
                if (isNotEmpty()) append("&")
                append(encodeUriComponent(k))
                append("=")
                append(encodeUriComponent(v))
            }
            append("&hash=")
            append(hash)
        }.ifBlank { fallbackInitData }

        val unsafeJson = JSONObject().apply {
            put("query_id", queryId)
            put("user", userJson)
            put("auth_date", authDate)
            put("chat_type", params["chat_type"])
            put("chat_instance", chatInstance)
            if (!startParam.isNullOrBlank()) put("start_param", startParam)
            if (bot != null) {
                put(
                    "receiver",
                    JSONObject().apply {
                        put("id", (bot as? CustomBot)?.numericId?.takeIf { it > 0L } ?: computeNumericId(bot.id))
                        put("is_bot", true)
                        put("first_name", bot.name)
                        put("username", bot.id)
                    }
                )
            }
            put("hash", hash)
        }.toString()

        return MiniAppInitBundle(
            rawInitData = encodedQuery,
            initDataUnsafeJson = unsafeJson,
            startParam = startParam
        )
    }

    fun buildLaunchUrlWithFragment(
        baseUrl: String,
        initBundle: MiniAppInitBundle,
        themeParams: MiniAppThemeParams,
        version: String = "8.0",
        platform: String = "android",
        includeInitData: Boolean = true,
        isGame: Boolean = false
    ): String {
        val trimmed = baseUrl.trim()
        if (trimmed.isBlank() || trimmed.startsWith("internal://", ignoreCase = true)) {
            return trimmed
        }
        val hashIdx = trimmed.indexOf('#')
        // SPAs own their hash route. Bot pages can still read initData from the scoped SDK.
        if (!isGame && (hashIdx >= 0 || isExternalSite(Uri.parse(trimmed).host))) return trimmed
        val existingFragment = if (hashIdx >= 0) trimmed.substring(hashIdx + 1) else ""
        if (existingFragment.contains("tgWebAppData=") || existingFragment.contains("tgWebAppVersion=")) {
            return trimmed
        }
        val tgParams = buildString {
            append("tgWebAppData=")
            append(if (includeInitData) encodeUriComponent(initBundle.rawInitData) else "")
            append("&tgWebAppVersion=")
            append(encodeUriComponent(version))
            append("&tgWebAppPlatform=")
            append(encodeUriComponent(platform))
            append("&tgWebAppThemeParams=")
            append(encodeUriComponent(themeParams.toJson().toString()))
        }
        if (hashIdx < 0) {
            return "$trimmed#$tgParams"
        }
        val baseWithoutFragment = trimmed.substring(0, hashIdx)
        return when {
            existingFragment.isEmpty() -> "$baseWithoutFragment#$tgParams"
            existingFragment.contains('=') || existingFragment.contains('?') -> "$trimmed&$tgParams"
            else -> "$trimmed?$tgParams"
        }
    }

    private fun encodeUriComponent(value: String): String {
        return URLEncoder.encode(value, "UTF-8").replace("+", "%20")
    }

    private fun computeNumericId(seed: String): Long {
        val digits = seed.filter { it.isDigit() }.toLongOrNull()
        if (digits != null && digits > 0L) return digits
        return kotlin.math.abs(seed.hashCode().toLong()) + 100_000_000L
    }

    private fun computeTelegramInitDataHash(dataCheckString: String, botToken: String): String {
        return runCatching {
            val secretHmac = Mac.getInstance("HmacSHA256")
            secretHmac.init(SecretKeySpec("WebAppData".toByteArray(Charsets.UTF_8), "HmacSHA256"))
            val secretKey = secretHmac.doFinal(botToken.toByteArray(Charsets.UTF_8))

            val dataHmac = Mac.getInstance("HmacSHA256")
            dataHmac.init(SecretKeySpec(secretKey, "HmacSHA256"))
            val bytes = dataHmac.doFinal(dataCheckString.toByteArray(Charsets.UTF_8))
            bytes.joinToString("") { "%02x".format(it) }
        }.getOrElse { "kuotex_local_hash" }
    }
}
