package com.example.miniapp

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.widget.Toast
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private fun String.isDomain(domain: String) = equals(domain, true) || endsWith(".$domain", true)

private fun isVk(host: String) = host.isDomain("vk.com") || host.isDomain("vk.ru")

// These are ordinary websites even when a bot registers one as its main app.
internal fun isExternalSite(host: String?): Boolean =
    host != null && (isVk(host) || host.isDomain("google.com"))

internal fun isWebPage(url: String?): Boolean {
    val uri = url?.toHttpUrlOrNull() ?: return false
    return uri.username.isEmpty() && uri.password.isEmpty()
}

internal fun sameWebDocument(url: String?, pageUrl: String?): Boolean {
    val candidate = url?.toHttpUrlOrNull() ?: return false
    val page = pageUrl?.toHttpUrlOrNull() ?: return false
    // URL fragments (including launch data) are never sent during the TLS handshake.
    return candidate.newBuilder().fragment(null).build() == page.newBuilder().fragment(null).build()
}

internal fun browserUrl(url: String): String {
    val fragment = url.substringAfter('#', "")
    if (!fragment.startsWith("tgWebAppData=")) return url
    return url.substringBefore('#')
}

internal fun Context.openMiniAppTab(url: String): Boolean {
    if (!isWebPage(url)) return false
    // A null session binder requests a Custom Tab without binding a browser service.
    val tab = Intent(Intent.ACTION_VIEW, Uri.parse(browserUrl(url))).apply {
        addCategory(Intent.CATEGORY_BROWSABLE)
        putExtras(Bundle().apply { putBinder("android.support.customtabs.extra.SESSION", null) })
    }
    return runCatching { startActivity(Intent(tab).setPackage("com.android.chrome")) }.isSuccess ||
        runCatching { startActivity(tab) }.isSuccess
}

internal class MiniAppNavigation(
    private val launchUrl: String,
    private val openTelegramLink: (String) -> Unit,
    private val requestBrowser: (String) -> Unit
) {
    private val launchHost = launchUrl.toHttpUrlOrNull()?.host.orEmpty()

    fun shouldOverride(
        view: WebView,
        request: WebResourceRequest,
        fromPopup: Boolean = false
    ): Boolean {
        val uri = request.url
        val scheme = uri.scheme?.lowercase() ?: return false
        val web = scheme == "http" || scheme == "https"
        if (!request.isForMainFrame) {
            return !web && scheme !in setOf("about", "data", "blob", "javascript")
        }
        val target = uri.toString()
        val host = uri.host?.lowercase().orEmpty()
        val explicit = request.hasGesture() || (fromPopup && !isWebPage(view.url))
        if (scheme == "tg" || scheme == "kuotex" ||
            (web && host in setOf("t.me", "telegram.me", "kuotex.me"))
        ) {
            openTelegramLink(target)
            return true
        }
        if (web) {
            if (scheme != "https") return false
            // VK's web login needs the same cookie jar and, in popups, window.opener.
            if (host in setOf("id.vk.com", "oauth.vk.com") && !isVk(launchHost) &&
                !fromPopup && request.hasGesture()
            ) {
                return view.context.openMiniAppTab(target)
            }
            if (host == "accounts.google.com" && request.method == "GET") {
                // Google sign-in requires a browser. Start AI Studio there so the
                // callback and the site share the authenticated browser session.
                val destination = if (launchHost == "aistudio.google.com") launchUrl else target
                if (!explicit || !view.context.openMiniAppTab(destination)) requestBrowser(destination)
                return true
            }
            return false
        }
        if (scheme == "about") return !fromPopup && target == "about:blank" && isWebPage(view.url)
        if (scheme == "blob" || scheme == "data" || scheme == "javascript") return false

        if (scheme == "intent") {
            val parsed = runCatching { Intent.parseUri(target, Intent.URI_INTENT_SCHEME) }.getOrNull()
                ?: return true
            val fallback = parsed.getStringExtra("browser_fallback_url")
            if (fallback != null && isWebPage(fallback)) {
                if (fallback != view.url) view.loadUrl(fallback)
                return true
            }
            val data = parsed.data ?: return true
            if (isWebPage(data.toString())) {
                view.loadUrl(data.toString())
            } else if (explicit) {
                openApp(view.context, data, parsed.`package`)
            }
            return true
        }
        if (explicit) openApp(view.context, uri)
        return true
    }

    private fun openApp(context: Context, uri: Uri, packageName: String? = null) {
        val scheme = uri.scheme?.lowercase() ?: return
        if (scheme in setOf("intent", "file", "content", "javascript", "data", "about", "android-app", "blob")) return
        // Never forward an action, selector, grant flags or extras supplied by a page.
        val intent = Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)
        if (packageName != null) intent.setPackage(packageName)
        runCatching { context.startActivity(intent) }.onFailure {
            Toast.makeText(context, "Нет приложения для открытия ссылки", Toast.LENGTH_SHORT).show()
        }
    }
}
