package com.example.miniapp

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebView
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class MiniAppNavigationTest {
    private lateinit var activity: ActivityController<Activity>
    private lateinit var webView: WebView
    private val telegramLinks = mutableListOf<String>()
    private val browserRequests = mutableListOf<String>()

    @Before
    fun setUp() {
        activity = Robolectric.buildActivity(Activity::class.java).setup()
        webView = WebView(activity.get())
    }

    @After
    fun tearDown() {
        webView.destroy()
        activity.pause().stop().destroy()
    }

    @Test
    fun vkIntentFallbackLoadsInCurrentWebView() {
        val fallback = "https://id.vk.com/auth?client_id=42&response_type=code"
        val intent = "intent://vk.com/login#Intent;scheme=vk;package=com.vkontakte.android;" +
            "S.browser_fallback_url=${Uri.encode(fallback)};end"

        assertTrue(navigation().shouldOverride(webView, Request(intent, gesture = true)))
        assertEquals(fallback, shadowOf(webView).lastLoadedUrl)
        assertNull(shadowOf(activity.get()).nextStartedActivity)
    }

    @Test
    fun subframesCanLoadWebPagesButCannotLaunchAppsOrBrowser() {
        val navigation = navigation()

        assertFalse(navigation.shouldOverride(webView, Request("https://accounts.google.com/", mainFrame = false)))
        assertTrue(navigation.shouldOverride(webView, Request("vk://login", mainFrame = false, gesture = true)))
        assertTrue(navigation.shouldOverride(webView, Request("tg://resolve?domain=bot", mainFrame = false)))
        assertTrue(telegramLinks.isEmpty())
        assertTrue(browserRequests.isEmpty())
        assertNull(shadowOf(activity.get()).nextStartedActivity)
    }

    @Test
    fun normalWebNavigationStaysInWebView() {
        val navigation = navigation()

        assertFalse(navigation.shouldOverride(webView, Request("http://example.com/", gesture = true)))
        assertFalse(navigation.shouldOverride(webView, Request("https://example.com/", gesture = true)))
        assertNull(shadowOf(activity.get()).nextStartedActivity)
    }

    @Test
    fun vkLoginUsesSameWebViewSessionForTopLevelNavigationAndPopup() {
        val navigation = navigation("https://m.vk.com/")

        assertFalse(navigation.shouldOverride(webView, Request("https://id.vk.com/auth", gesture = true)))
        assertFalse(navigation.shouldOverride(webView, Request("https://oauth.vk.com/authorize"), fromPopup = true))
        assertTrue(browserRequests.isEmpty())
        assertNull(shadowOf(activity.get()).nextStartedActivity)
    }

    @Test
    fun googleLoginRedirectRequestsConsentToOpenAiStudioInBrowser() {
        val launchUrl = "https://aistudio.google.com/apps/example"
        val accountRequest = Request("https://accounts.google.com/signin", redirect = true)

        assertTrue(navigation(launchUrl).shouldOverride(webView, accountRequest))
        assertEquals(listOf(launchUrl), browserRequests)
        assertNull(shadowOf(activity.get()).nextStartedActivity)
    }

    @Test
    fun explicitGoogleLoginOpensCustomTabWithoutChangingCurrentPage() {
        val launchUrl = "https://aistudio.google.com/apps/example"
        webView.loadUrl(launchUrl)
        val accountRequest = Request("https://accounts.google.com/signin", gesture = true)

        assertTrue(navigation("$launchUrl#tgWebAppData=private").shouldOverride(webView, accountRequest))
        val intent = requireNotNull(shadowOf(activity.get()).nextStartedActivity)
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("com.android.chrome", intent.`package`)
        assertEquals(launchUrl, intent.dataString)
        assertTrue(intent.hasExtra("android.support.customtabs.extra.SESSION"))
        assertEquals(launchUrl, shadowOf(webView).lastLoadedUrl)
        assertTrue(browserRequests.isEmpty())
    }

    @Test
    fun sslErrorsMatchDocumentUrlIgnoringLaunchFragment() {
        val page = "https://m.vk.com/feed?id=42"
        val pageWithFragment = "$page#tgWebAppData=private"

        assertTrue(sameWebDocument(page, pageWithFragment))
        assertFalse(sameWebDocument("https://mincify-cert.vk.ru/", pageWithFragment))
        assertFalse(sameWebDocument("https://m.vk.com/image.png", pageWithFragment))
    }

    @Test
    fun externalUrlsAndHashRoutesStayIntactWhileBotAppsReceiveLaunchData() {
        val bundle = MiniAppInitBundle("query_id=q&user=test", "{}", null)
        val theme = MiniAppThemeParams.create(isDark = true)
        fun launch(url: String) = MiniAppInitDataBuilder.buildLaunchUrlWithFragment(url, bundle, theme)

        listOf(
            "https://vk.com/",
            "https://m.vk.ru/feed?section=news",
            "https://aistudio.google.com/apps/123?showPreview=true",
            "https://shop.example/#/products?filter=red%26blue"
        ).forEach { assertEquals(it, launch(it)) }

        val bot = "https://shop.example/app?startapp=item"
        assertTrue(launch(bot).startsWith("$bot#tgWebAppData=query_id%3Dq%26user%3Dtest&"))
        assertEquals(bot, browserUrl(launch(bot)))
    }

    @Test
    fun popupPreservesOpenerUntilPageCommitsAndRestoresItOnClose() {
        val host = MiniAppWebViewHost(activity.get())
        val transport = host.main.WebViewTransport()
        val message = Message.obtain(Handler(Looper.getMainLooper())).apply { obj = transport }
        try {
            host.main.loadUrl("https://m.vk.com/")
            assertFalse(host.openPopup(message, userGesture = false, navigation()))
            assertTrue(host.openPopup(message, userGesture = true, navigation()))
            val popup = requireNotNull(transport.webView)
            popup.webViewClient.onPageCommitVisible(popup, "about:blank")
            assertEquals(host.main, host.current)
            assertEquals(View.INVISIBLE, popup.visibility)
            popup.webViewClient.onPageCommitVisible(popup, "https://id.vk.com/auth")
            assertEquals(popup, host.current)
            assertEquals(View.VISIBLE, host.main.visibility)
            popup.webChromeClient!!.onCloseWindow(popup)
            assertEquals(host.main, host.current)
            assertEquals(1, host.childCount)
            assertEquals("https://m.vk.com/", shadowOf(host.main).lastLoadedUrl)
        } finally {
            host.release()
        }
    }

    private fun navigation(launchUrl: String = "https://m.vk.com/") = MiniAppNavigation(
        launchUrl = launchUrl,
        openTelegramLink = { telegramLinks.add(it) },
        requestBrowser = { browserRequests.add(it) }
    )

    private class Request(
        url: String,
        private val mainFrame: Boolean = true,
        private val gesture: Boolean = false,
        private val redirect: Boolean = false
    ) : WebResourceRequest {
        private val uri = Uri.parse(url)

        override fun getUrl(): Uri = uri
        override fun isForMainFrame(): Boolean = mainFrame
        override fun isRedirect(): Boolean = redirect
        override fun hasGesture(): Boolean = gesture
        override fun getMethod(): String = "GET"
        override fun getRequestHeaders(): Map<String, String> = emptyMap()
    }
}
