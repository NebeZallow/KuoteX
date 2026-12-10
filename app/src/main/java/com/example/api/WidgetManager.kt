package com.example.api

import android.util.Base64
import com.example.miniapp.MiniAppOidcAuthRequest
import com.example.ui.UserAccount
import com.example.ui.botapi.BotFatherProtocol
import com.example.ui.botapi.BotOidcConfig
import com.example.ui.botapi.CustomBot
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.abs

/**
 * Реализация стека Telegram Login / OpenID Connect (OIDC) и Login Widget для KuoteX.
 * Спецификация: https://core.telegram.org/bots/telegram-login
 */
object WidgetManager {
    const val TELEGRAM_OIDC_ISSUER = "https://oauth.telegram.org"
    const val TELEGRAM_OIDC_DISCOVERY_URL = "https://oauth.telegram.org/.well-known/openid-configuration"
    const val TELEGRAM_OIDC_AUTH_ENDPOINT = "https://oauth.telegram.org/auth"
    const val TELEGRAM_OIDC_TOKEN_ENDPOINT = "https://oauth.telegram.org/token"
    const val TELEGRAM_OIDC_JWKS_URI = "https://oauth.telegram.org/jwks.json"

    private val SUPPORTED_ALGORITHMS = listOf("RS256", "ES256", "EdDSA", "ES256K")

    /**
     * Генерация HTML-кода для встраиваемого Login Widget (legacy + OIDC data-client-id).
     */
    fun generateLoginWidgetHtml(
        botId: String,
        redirectUrl: String,
        clientId: String? = null
    ): String {
        val cidAttr = clientId?.takeIf { it.isNotBlank() }?.let { " data-client-id=\"$it\"" }.orEmpty()
        return """
            <script async src="https://oauth.telegram.org/js/telegram-login.js?22"></script>
            <script async src="https://telegram.org/js/telegram-widget.js?22"
                    data-telegram-login="$botId"$cidAttr
                    data-size="large"
                    data-auth-url="$redirectUrl"
                    data-request-access="write"></script>
        """.trimIndent()
    }

    /**
     * Криптографическая проверка подписи Telegram Login Widget:
     * secret_key = SHA256(botToken),
     * data_check_string = отсортированные пары key=value (без hash), разделённые '\n',
     * проверка hex(HMAC-SHA256(data_check_string, secret_key)) == authData["hash"].
     */
    fun verifyAuthData(authData: Map<String, String>, botToken: String): Boolean {
        val providedHash = authData["hash"]?.trim()?.lowercase()?.takeIf { it.isNotBlank() } ?: return false
        if (botToken.isBlank()) return false

        authData["auth_date"]?.trim()?.let { rawDate ->
            val epochSec = rawDate.toLongOrNull() ?: return false
            if (epochSec <= 0L) return false
        }

        val dataCheckString = authData
            .filterKeys { it != "hash" }
            .toSortedMap()
            .entries
            .joinToString("\n") { (k, v) -> "$k=$v" }

        val computedHash = computeLoginWidgetHash(dataCheckString, botToken) ?: return false
        return MessageDigest.isEqual(
            computedHash.toByteArray(Charsets.US_ASCII),
            providedHash.toByteArray(Charsets.US_ASCII)
        )
    }

    /**
     * Проверка, разрешён ли переданный redirect_uri в настройках OpenID Connect бота.
     */
    fun isRedirectUriAllowed(oidc: BotOidcConfig, redirectUri: String): Boolean {
        val clean = redirectUri.trim()
        if (clean.isBlank()) return false
        val configuredRedirects = oidc.redirectUris.map { it.trim() }.filter { it.isNotBlank() }
        if (configuredRedirects.any { it.equals(clean, ignoreCase = false) }) {
            return true
        }
        return oidc.boundMiniAppBindings.any { it.miniAppUrl.trim() == clean || it.url.trim() == clean }
    }

    /**
     * Проверка, разрешён ли origin для кросс-доменных OpenID Connect запросов и Mini App Login.
     */
    fun isOriginAllowed(oidc: BotOidcConfig, pageOriginOrUrl: String): Boolean {
        val candidateOrigin = BotFatherProtocol.extractOrigin(pageOriginOrUrl)
            ?: pageOriginOrUrl.trim().takeIf { it.isNotBlank() }
            ?: return false
        if (candidateOrigin.equals("https://kuotex.local", ignoreCase = true) ||
            candidateOrigin.startsWith("internal://", ignoreCase = true)
        ) {
            return true
        }
        val allowedOrigins = buildSet {
            oidc.trustedOrigins.mapNotNullTo(this) { BotFatherProtocol.extractOrigin(it) }
            oidc.redirectUris.mapNotNullTo(this) { BotFatherProtocol.extractOrigin(it) }
            oidc.boundMiniAppBindings.mapNotNullTo(this) { BotFatherProtocol.extractOrigin(it.miniAppUrl) }
        }
        if (allowedOrigins.isEmpty()) return true
        return allowedOrigins.any { it.equals(candidateOrigin, ignoreCase = true) }
    }

    /**
     * Формирует URL авторизации OpenID Connect (Authorization Code Flow + PKCE).
     */
    fun buildOidcAuthorizationUrl(
        oidc: BotOidcConfig,
        redirectUri: String,
        state: String,
        nonce: String,
        scope: String = "openid profile",
        codeChallenge: String? = null
    ): String? {
        if (oidc.clientId.isBlank()) return null
        val targetRedirect = redirectUri.trim()
        if (targetRedirect.isBlank()) return null
        if (oidc.redirectUris.any { it.isNotBlank() } && !isRedirectUriAllowed(oidc, targetRedirect)) {
            return null
        }

        val params = linkedMapOf(
            "client_id" to oidc.clientId,
            "redirect_uri" to targetRedirect,
            "response_type" to "code",
            "scope" to scope.ifBlank { "openid profile" },
            "state" to state,
            "nonce" to nonce
        )
        if (!codeChallenge.isNullOrBlank()) {
            params["code_challenge"] = codeChallenge
            params["code_challenge_method"] = "S256"
        }

        val query = params.entries.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }
        return "$TELEGRAM_OIDC_AUTH_ENDPOINT?$query"
    }

    /**
     * JSON-документ OpenID Connect Discovery (`/.well-known/openid-configuration`).
     */
    fun buildOpenIdConfigurationJson(oidc: BotOidcConfig): String {
        return JSONObject().apply {
            put("issuer", TELEGRAM_OIDC_ISSUER)
            put("authorization_endpoint", TELEGRAM_OIDC_AUTH_ENDPOINT)
            put("token_endpoint", TELEGRAM_OIDC_TOKEN_ENDPOINT)
            put("jwks_uri", TELEGRAM_OIDC_JWKS_URI)
            put("client_id", oidc.clientId)
            put("configured_signing_algorithm", oidc.signingAlgorithm.ifBlank { "RS256" })
            put("response_types_supported", JSONArray(listOf("code", "id_token")))
            put("subject_types_supported", JSONArray(listOf("public")))
            put("id_token_signing_alg_values_supported", JSONArray(SUPPORTED_ALGORITHMS))
            put("scopes_supported", JSONArray(listOf("openid", "profile", "phone")))
            put("code_challenge_methods_supported", JSONArray(listOf("S256")))
        }.toString(2)
    }

    /**
     * Готовый сниппет интеграции OpenID Connect для копирования из Login Widget.
     */
    fun generateOidcIntegrationSnippet(bot: CustomBot): String {
        val oidc = bot.ensureOidcConfig()
        val redirects = oidc.redirectUris.filter { it.isNotBlank() }
        val origins = oidc.trustedOrigins.filter { it.isNotBlank() }
        return buildString {
            appendLine("# Telegram OpenID Connect (KuoteX)")
            appendLine("issuer=$TELEGRAM_OIDC_ISSUER")
            appendLine("discovery_url=$TELEGRAM_OIDC_DISCOVERY_URL")
            appendLine("authorization_endpoint=$TELEGRAM_OIDC_AUTH_ENDPOINT")
            appendLine("token_endpoint=$TELEGRAM_OIDC_TOKEN_ENDPOINT")
            appendLine("jwks_uri=$TELEGRAM_OIDC_JWKS_URI")
            appendLine("client_id=${oidc.clientId}")
            appendLine("signing_algorithm=${oidc.signingAlgorithm}")
            if (redirects.isNotEmpty()) {
                appendLine("redirect_uris=${redirects.joinToString(",")}")
            }
            if (origins.isNotEmpty()) {
                appendLine("trusted_origins=${origins.joinToString(",")}")
            }
        }.trimEnd()
    }

    /**
     * Выпуск подписанного OIDC ID-токена и данных профиля для Mini App внутри KuoteX
     * (используется при вызове Telegram.WebApp.requestOpenIdToken / Telegram.Login.auth).
     */
    fun issueMiniAppOidcToken(
        account: UserAccount?,
        bot: CustomBot?,
        oidc: BotOidcConfig,
        request: MiniAppOidcAuthRequest
    ): JSONObject {
        val nowSec = System.currentTimeMillis() / 1000L
        val expSec = nowSec + 3600L
        val userId = computeNumericUserId(account?.id ?: "kuotex_guest")
        val fullName = account?.displayName?.trim()?.ifBlank { "KuoteX User" } ?: "KuoteX User"
        val nameParts = fullName.split(" ", limit = 2)
        val firstName = nameParts.firstOrNull().orEmpty().ifBlank { "User" }
        val lastName = nameParts.getOrNull(1).orEmpty()
        val username = account?.username?.trim()?.removePrefix("@")?.takeIf { it.isNotBlank() }
        val alg = oidc.signingAlgorithm.takeIf { it in SUPPORTED_ALGORITHMS } ?: "RS256"

        val headerJson = JSONObject().apply {
            put("alg", alg)
            put("typ", "JWT")
            put("kid", "ktx-${oidc.clientId.take(8)}-${alg.lowercase()}")
        }.toString()

        val includePhone = request.scope.contains("phone", ignoreCase = true) && !account?.phoneNumber.isNullOrBlank()
        val payloadJson = JSONObject().apply {
            put("iss", TELEGRAM_OIDC_ISSUER)
            put("sub", userId.toString())
            put("aud", oidc.clientId)
            put("iat", nowSec)
            put("exp", expSec)
            put("auth_time", nowSec)
            put("name", fullName)
            if (username != null) put("preferred_username", username)
            account?.profilePicUrl?.takeIf { it.isNotBlank() }?.let { put("picture", it) }
            if (includePhone) put("phone_number", account?.phoneNumber)
            if (request.nonce.isNotBlank()) put("nonce", request.nonce)
        }.toString()

        val signingInput = "${base64UrlEncode(headerJson)}.${base64UrlEncode(payloadJson)}"
        val signingSecret = oidc.clientSecret.ifBlank { bot?.oauthToken.orEmpty() }
            .ifBlank { "kuotex_oidc_${oidc.clientId}" }
        val signatureB64 = base64UrlEncodeBytes(hmacSha256(signingSecret.toByteArray(Charsets.UTF_8), signingInput))
        val idToken = "$signingInput.$signatureB64"

        val widgetParams = sortedMapOf(
            "auth_date" to nowSec.toString(),
            "first_name" to firstName,
            "id" to userId.toString()
        ).apply {
            if (lastName.isNotBlank()) put("last_name", lastName)
            if (username != null) put("username", username)
            account?.profilePicUrl?.takeIf { it.isNotBlank() }?.let { put("photo_url", it) }
        }
        val widgetCheckString = widgetParams.entries.joinToString("\n") { "${it.key}=${it.value}" }
        val widgetToken = bot?.oauthToken?.takeIf { it.isNotBlank() } ?: signingSecret
        val widgetHash = computeLoginWidgetHash(widgetCheckString, widgetToken).orEmpty()

        val userPayload = JSONObject().apply {
            put("id", userId)
            put("first_name", firstName)
            if (lastName.isNotBlank()) put("last_name", lastName)
            if (username != null) put("username", username)
            account?.profilePicUrl?.takeIf { it.isNotBlank() }?.let { put("photo_url", it) }
            put("auth_date", nowSec)
            put("hash", widgetHash)
        }

        return JSONObject().apply {
            put("req_id", request.reqId)
            put("ok", true)
            put("issuer", TELEGRAM_OIDC_ISSUER)
            put("client_id", oidc.clientId)
            put("signing_algorithm", alg)
            put("token_type", "Bearer")
            put("expires_in", 3600)
            put("id_token", idToken)
            if (request.state.isNotBlank()) put("state", request.state)
            if (request.nonce.isNotBlank()) put("nonce", request.nonce)
            put("auth_date", nowSec)
            put("hash", widgetHash)
            put("user", userPayload)
        }
    }

    private fun computeNumericUserId(seed: String): Long {
        val digits = seed.filter { it.isDigit() }.toLongOrNull()
        if (digits != null && digits > 0L) return digits
        return abs(seed.hashCode().toLong()) + 100_000_000L
    }

    private fun computeLoginWidgetHash(dataCheckString: String, botToken: String): String? {
        return runCatching {
            val sha256 = MessageDigest.getInstance("SHA-256")
            val secretKey = sha256.digest(botToken.toByteArray(Charsets.UTF_8))
            val bytes = hmacSha256(secretKey, dataCheckString)
            bytes.joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }

    private fun hmacSha256(keyBytes: ByteArray, message: String): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(keyBytes, "HmacSHA256"))
        return mac.doFinal(message.toByteArray(Charsets.UTF_8))
    }

    private fun base64UrlEncode(text: String): String =
        base64UrlEncodeBytes(text.toByteArray(Charsets.UTF_8))

    private fun base64UrlEncodeBytes(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
}
