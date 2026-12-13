package com.example.miniapp

import android.content.Context
import android.webkit.WebView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class MiniAppBridgeTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun sameOriginBotKeepsItsLaunchOrigins() {
        val controller = createController("http://bot.example:8080/launch")

        assertTrue(controller.isOriginAllowed("http://bot.example:8080/page"))
        assertTrue(controller.isOriginAllowed("https://www.bot.example:8080/page"))
        assertFalse(controller.isOriginAllowed("https://bot.example/page"))
        assertFalse(controller.isOriginAllowed("https://other.example/page"))
    }

    @Test
    fun optOutStillExcludesOrdinarySitesAndOpaqueOrigins() {
        val controller = createController("https://bot.example", sameOriginRestriction = false)

        assertTrue(controller.isOriginAllowed("https://redirect.example/complete"))
        assertFalse(controller.isOriginAllowed("https://id.vk.com/authorize"))
        assertFalse(controller.isOriginAllowed("https://mincify-cert.vk.ru/"))
        assertFalse(controller.isOriginAllowed("https://accounts.google.com/"))
        assertFalse(controller.isOriginAllowed("data:text/html,untrusted"))
        assertFalse(controller.isOriginAllowed(null))
        assertFalse(createController("https://m.vk.com").isOriginAllowed("https://m.vk.com/"))
    }

    @Test
    fun internalAppsAndGamesUseTheirExactOrigins() {
        assertTrue(createController("https://kuotex.local/").isOriginAllowed("https://kuotex.local/"))

        val controller = createController(
            allowedPageUrl = "https://game.example/play",
            sameOriginRestriction = false,
            gameContext = MiniAppGameContext("bot", "user", null, null, null, "game")
        )
        assertTrue(controller.isOriginAllowed("https://game.example/play"))
        assertFalse(controller.isOriginAllowed("https://redirect.example/play"))
    }

    @Test
    fun newDocumentClearsPreviousDocumentControlsAndPermission() {
        val view = WebView(context)
        val controller = createController("https://bot.example")
        try {
            controller.webView = view
            controller.isReady = true
            controller.backButtonVisible = true
            controller.mainButton = controller.mainButton.copy(isVisible = true)
            controller.activeOidcRequest = MiniAppOidcAuthRequest(reqId = "old-document")
            controller.activePermissionPrompt = MiniAppPermissionPrompt(
                type = MiniAppPermissionType.OIDC_AUTH,
                title = "Confirm",
                message = "Sign in"
            )

            controller.onNavigationStarted(view)

            assertFalse(controller.isReady)
            assertFalse(controller.backButtonVisible)
            assertFalse(controller.mainButton.isVisible)
            assertNull(controller.activeOidcRequest)
            assertNull(controller.activePermissionPrompt)
        } finally {
            controller.detachFromWebView()
            view.destroy()
        }
    }

    @Test
    fun generatedSdkEmbedsInitDataOnlyForExplicitOrigins() {
        val initBundle = MiniAppInitBundle("signed-test-init-data", "{}", null)
        fun build(allowedOrigins: List<String>?) = TelegramWebAppSdkScript.buildSdkScript(
            colorScheme = "dark",
            themeParams = MiniAppThemeParams.create(isDark = true),
            viewportHeightPx = 640f,
            isExpanded = false,
            isFullscreen = false,
            safeArea = MiniAppSafeAreaInset(),
            contentSafeArea = MiniAppSafeAreaInset(),
            allowedOrigins = allowedOrigins,
            initBundle = initBundle
        )

        assertFalse(initBundle.rawInitData in build(null))
        assertFalse(initBundle.rawInitData in build(emptyList()))
        assertTrue(initBundle.rawInitData in build(listOf("https://bot.example")))
    }

    private fun createController(
        allowedPageUrl: String,
        sameOriginRestriction: Boolean = true,
        gameContext: MiniAppGameContext? = null
    ) = MiniAppRuntimeController(
        context = context,
        storage = MiniAppStorageManager(context, "test-user", "test-bot"),
        initialLaunchMode = MiniAppLaunchMode.COMPACT,
        defaultTheme = MiniAppThemeParams.create(isDark = true),
        onClose = {},
        onSendData = {},
        onOpenTelegramLink = {},
        onSwitchInlineQuery = {},
        onRequestLocationPermission = {},
        allowedPageUrl = allowedPageUrl,
        sameOriginRestriction = sameOriginRestriction,
        gameContext = gameContext
    )
}
