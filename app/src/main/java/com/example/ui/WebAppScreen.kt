package com.example.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.net.Uri
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.BotGameLink
import com.example.miniapp.MiniAppBottomButtonsBar
import com.example.miniapp.MiniAppGameContext
import com.example.miniapp.MiniAppHeaderBar
import com.example.miniapp.MiniAppInitBundle
import com.example.miniapp.MiniAppInitDataBuilder
import com.example.miniapp.MiniAppLaunchMode
import com.example.miniapp.MiniAppLaunchOverlay
import com.example.miniapp.MiniAppRuntimeController
import com.example.miniapp.MiniAppSafeAreaInset
import com.example.miniapp.MiniAppStorageManager
import com.example.miniapp.MiniAppSystemDialogs
import com.example.miniapp.MiniAppThemeParams
import com.example.miniapp.TelegramWebAppSdkScript
import com.example.api.WidgetManager
import com.example.ui.bot.InternalMiniAppTemplates
import com.example.ui.botapi.BotRegistry
import com.example.ui.botapi.CustomBot
import org.json.JSONObject
import java.io.ByteArrayInputStream

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebAppScreen(
    url: String,
    initData: String,
    botId: String = "",
    activeAccount: UserAccount? = null,
    chatId: String = "",
    directLinkId: String? = null,
    onSendData: (String) -> Unit = {},
    onOpenBotProfile: () -> Unit = {},
    onOpenTelegramLink: (String) -> Unit = {},
    onSwitchInlineQuery: (String) -> Unit = {},
    gameContext: MiniAppGameContext? = null,
    gameTitle: String? = null,
    onGameScore: (MiniAppGameContext, Int) -> Unit = { _, _ -> },
    onShareGameScore: (MiniAppGameContext) -> Unit = {},
    onClose: () -> Unit = {}
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val isDark = isSystemInDarkTheme()

    val candidateBotId = remember(botId, url) {
        botId.ifBlank {
            if (InternalMiniAppTemplates.isInternalUrl(url)) {
                url.removePrefix("internal://").substringBefore("/")
            } else {
                ""
            }
        }
    }
    val rawBot = remember(candidateBotId) { BotRegistry.getBot(candidateBotId) }
    val resolvedBot = rawBot as? CustomBot
    val extendedConfig = remember(resolvedBot) { resolvedBot?.readExtendedConfig() }
    val miniAppConfig = remember(resolvedBot) { resolvedBot?.readMiniAppConfig() }
    val directLink = miniAppConfig?.directLinks?.firstOrNull { it.id == directLinkId }
    val legacyDirectApp = directLink?.let { link ->
        resolvedBot?.webApps?.firstOrNull {
            !it.isInternal && it.shortName.equals(link.slug, ignoreCase = true) && it.url == link.targetUrl
        }
    }
    val resolvedApp = remember(candidateBotId, url, resolvedBot, directLink, legacyDirectApp) {
        if (directLink == null || InternalMiniAppTemplates.isInternalUrl(url)) {
            InternalMiniAppTemplates.resolveWebAppByUrl(candidateBotId, url)
        } else {
            legacyDirectApp
        }
    }
    val isMainApp = miniAppConfig?.mainApp?.let { it.enabled && matchesLaunchUrl(it.url, url) } == true
    val isMenuApp = miniAppConfig?.menuButton?.let { it.enabled && matchesLaunchUrl(it.url, url) } == true
    val usesBotLaunchSettings = isMainApp || (directLink != null && legacyDirectApp == null) ||
        (isMenuApp && extendedConfig?.miniAppConfig != null)
    val launchScreen = miniAppConfig?.launchScreen?.takeIf { usesBotLaunchSettings }

    val appTitle = gameTitle?.takeIf { it.isNotBlank() }
        ?: directLink?.title?.takeIf { it.isNotBlank() }
        ?: resolvedApp?.title?.takeIf { it.isNotBlank() }
        ?: miniAppConfig?.menuButton?.title?.takeIf { isMenuApp && !isMainApp }
        ?: resolvedBot?.menuButtonText?.takeIf { !usesBotLaunchSettings && it.isNotBlank() }
        ?: rawBot?.name
        ?: "Mini App"
    val appHandle = (gameContext?.botId ?: resolvedBot?.id ?: rawBot?.id)?.let { "@$it" } ?: "Mini App"
    val initialLaunchMode = MiniAppLaunchMode.FULLSCREEN.takeIf { gameContext != null }
        ?: miniAppConfig?.mainApp?.launchMode?.takeIf { usesBotLaunchSettings }
        ?: MiniAppLaunchMode.fromRaw(resolvedApp?.launchMode ?: extendedConfig?.mainAppMode)

    val defaultTheme = remember(isDark, resolvedApp) {
        MiniAppThemeParams.create(
            isDark = isDark,
            bgHex = if (isDark) resolvedApp?.darkBgColorHex else resolvedApp?.lightBgColorHex,
            headerHex = if (isDark) resolvedApp?.darkHeaderColorHex else resolvedApp?.lightHeaderColorHex,
            accentHex = resolvedApp?.accentColorHex
        )
    }
    val usesSavedLaunchScreen = launchScreen != null && extendedConfig?.miniAppConfig != null
    val defaultSplashTheme = remember(isDark, defaultTheme, usesSavedLaunchScreen) {
        if (usesSavedLaunchScreen) MiniAppThemeParams.create(isDark = isDark) else defaultTheme
    }
    val initBundle = remember(activeAccount?.id, candidateBotId, chatId, url, initData) {
        MiniAppInitDataBuilder.build(
            account = activeAccount,
            bot = rawBot,
            botId = candidateBotId,
            chatId = chatId,
            url = url,
            fallbackInitData = initData
        )
    }
    val storageManager = remember(activeAccount?.id, candidateBotId) {
        MiniAppStorageManager(
            context = context,
            userId = activeAccount?.id ?: "guest",
            botId = candidateBotId
        )
    }

    var controllerRef by remember { mutableStateOf<MiniAppRuntimeController?>(null) }
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val granted = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        controllerRef?.onLocationPermissionResult(granted)
    }

    val submitScore by rememberUpdatedState(onGameScore)
    val controller = remember(url, candidateBotId, activeAccount?.id, gameContext) {
        MiniAppRuntimeController(
            context = context,
            storage = storageManager,
            initialLaunchMode = initialLaunchMode,
            defaultTheme = defaultTheme,
            onClose = onClose,
            onSendData = onSendData,
            onOpenTelegramLink = onOpenTelegramLink,
            onSwitchInlineQuery = onSwitchInlineQuery,
            onRequestLocationPermission = {
                locationPermissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    )
                )
            },
            allowedPageUrl = if (gameContext != null) {
                url
            } else if (InternalMiniAppTemplates.isInternalUrl(url) || resolvedApp?.isInternal == true) {
                internalBaseUrl
            } else {
                directLink?.targetUrl ?: url
            },
            sameOriginRestriction = miniAppConfig?.sameOriginRestriction ?: true,
            onValidateOidcRequest = { req ->
                val oidc = resolvedBot?.ensureOidcConfig()
                if (oidc == null || !oidc.enabled) {
                    false
                } else {
                    val originToCheck = req.pageOrigin.ifBlank { url }
                    val originOk = WidgetManager.isOriginAllowed(oidc, originToCheck)
                    val redirectOk = req.redirectUri.isBlank() ||
                        oidc.redirectUris.none { it.isNotBlank() } ||
                        WidgetManager.isRedirectUriAllowed(oidc, req.redirectUri)
                    originOk && redirectOk
                }
            },
            onIssueOidcToken = { req ->
                val oidc = resolvedBot?.ensureOidcConfig() ?: return@MiniAppRuntimeController null
                WidgetManager.issueMiniAppOidcToken(
                    account = activeAccount,
                    bot = resolvedBot,
                    oidc = oidc,
                    request = req
                )
            },
            gameContext = gameContext,
            onGameScore = { game, score -> submitScore(game, score) }
        )
    }
    SideEffect { controllerRef = controller }

    DisposableEffect(controller) {
        onDispose { controller.hardware.release() }
    }

    DisposableEffect(controller.isOrientationLocked) {
        val activity = context.findActivity()
        val prevOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        if (controller.isOrientationLocked && activity != null) {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED
        }
        onDispose {
            if (controller.isOrientationLocked && activity != null) {
                activity.requestedOrientation = prevOrientation
            }
        }
    }

    val statusTopDp = with(density) { WindowInsets.statusBars.getTop(density).toDp().value.toInt() }
    val navBottomDp = with(density) { WindowInsets.navigationBars.getBottom(density).toDp().value.toInt() }
    val cutoutTopDp = with(density) { WindowInsets.displayCutout.getTop(density).toDp().value.toInt() }
    val cutoutLeftDp = with(density) { WindowInsets.displayCutout.getLeft(density, layoutDirection).toDp().value.toInt() }
    val cutoutRightDp = with(density) { WindowInsets.displayCutout.getRight(density, layoutDirection).toDp().value.toInt() }

    val safeArea = remember(controller.launchMode, statusTopDp, navBottomDp, cutoutTopDp, cutoutLeftDp, cutoutRightDp) {
        if (controller.launchMode == MiniAppLaunchMode.FULLSCREEN) {
            MiniAppSafeAreaInset(
                top = maxOf(statusTopDp, cutoutTopDp),
                bottom = navBottomDp,
                left = cutoutLeftDp,
                right = cutoutRightDp
            )
        } else {
            MiniAppSafeAreaInset()
        }
    }
    val contentSafeArea = remember(controller.launchMode, safeArea) {
        if (controller.launchMode == MiniAppLaunchMode.FULLSCREEN) {
            MiniAppSafeAreaInset(
                top = safeArea.top + 52,
                bottom = safeArea.bottom,
                left = safeArea.left,
                right = safeArea.right
            )
        } else {
            MiniAppSafeAreaInset()
        }
    }

    var viewportCssHeight by remember { mutableIntStateOf(640) }
    val sdkOrigin = controller.sdkOrigin
    val (sdkScript, protectedSdkScript) = remember(
        initBundle, sdkOrigin, isDark, defaultTheme, viewportCssHeight, controller.launchMode, safeArea, contentSafeArea, gameContext
    ) {
        fun buildScript(bundle: MiniAppInitBundle?) = TelegramWebAppSdkScript.buildSdkScript(
            allowedOrigin = sdkOrigin,
            initBundle = bundle,
            isGame = gameContext != null,
            gameContext = gameContext.takeIf { bundle != null },
            colorScheme = if (isDark) "dark" else "light",
            themeParams = defaultTheme,
            viewportHeightPx = viewportCssHeight.toFloat(),
            isExpanded = controller.launchMode != MiniAppLaunchMode.COMPACT,
            isFullscreen = controller.launchMode == MiniAppLaunchMode.FULLSCREEN,
            safeArea = safeArea,
            contentSafeArea = contentSafeArea
        )
        val protectedScript = buildScript(initBundle)
        if (sdkOrigin == null) protectedScript to protectedScript else buildScript(null) to protectedScript
    }
    val currentSdkScript by rememberUpdatedState(sdkScript)
    val currentSafeArea by rememberUpdatedState(safeArea)
    val currentContentSafeArea by rememberUpdatedState(contentSafeArea)

    if (controller.showGameScoreShareConfirmation) {
        AlertDialog(
            onDismissRequest = { controller.resolveGameScoreSharing(false, onShareGameScore) },
            title = { Text("Поделиться результатом?") },
            text = { Text("Результат и ссылку на игру можно отправить через меню Android.") },
            confirmButton = {
                TextButton(onClick = { controller.resolveGameScoreSharing(true, onShareGameScore) }) {
                    Text("Поделиться")
                }
            },
            dismissButton = {
                TextButton(onClick = { controller.resolveGameScoreSharing(false, onShareGameScore) }) {
                    Text("Отмена")
                }
            }
        )
    }

    LaunchedEffect(safeArea, contentSafeArea) {
        controller.emitSafeAreas(safeArea, contentSafeArea)
    }
    LaunchedEffect(viewportCssHeight, controller.launchMode) {
        controller.emitViewportChanged(viewportCssHeight, isStable = true)
    }
    LaunchedEffect(isDark, defaultTheme) {
        controller.dispatchEventToJs(
            "themeChanged",
            JSONObject()
                .put("color_scheme", if (isDark) "dark" else "light")
                .put("theme_params", defaultTheme.toJson())
        )
    }

    var reloadNonce by remember(controller) { mutableIntStateOf(0) }
    var showSplash by remember(controller) { mutableStateOf(true) }

    BackHandler { controller.handleHardwareBack() }

    val bgColor = controller.resolveColor(
        controller.backgroundColorHex,
        fallback = if (isDark) Color(0xFF17212B) else Color.White
    )
    val headerColor = controller.resolveColor(
        controller.headerColorHex,
        fallback = if (isDark) Color(0xFF1F2A36) else Color(0xFFF4F6F9)
    )
    val bottomBarColor = controller.resolveColor(
        controller.bottomBarColorHex,
        fallback = if (isDark) Color(0xFF1F2A36) else Color(0xFFF4F6F9)
    )
    val accentColor = controller.resolveColor(
        resolvedApp?.accentColorHex ?: defaultTheme.buttonColor,
        fallback = Color(0xFF2AABEE)
    )
    val secondaryDefaultBg = controller.resolveColor(
        defaultTheme.secondaryBgColor,
        fallback = if (isDark) Color(0xFF263344) else Color(0xFFE9EDF2)
    )
    val splashBgColor = controller.resolveColor(
        if (isDark) launchScreen?.darkBgColor else launchScreen?.lightBgColor,
        fallback = controller.resolveColor(defaultSplashTheme.bgColor, bgColor)
    )
    val splashHeaderColor = controller.resolveColor(
        if (isDark) launchScreen?.darkHeaderColor else launchScreen?.lightHeaderColor,
        fallback = controller.resolveColor(defaultSplashTheme.headerBgColor, headerColor)
    )
    val isFullscreen = controller.launchMode == MiniAppLaunchMode.FULLSCREEN
    val containerFraction = when (controller.launchMode) {
        MiniAppLaunchMode.COMPACT -> 0.65f
        MiniAppLaunchMode.FULLSCREEN -> 1.0f
        MiniAppLaunchMode.FULLSIZE -> 0.92f
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = if (isFullscreen) 1f else 0.54f))
            .clickable(enabled = !isFullscreen && controller.isVerticalSwipesEnabled) {
                controller.requestCloseAttempt()
            },
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(containerFraction)
                .clickable(enabled = false) {},
            shape = if (isFullscreen) RoundedCornerShape(0.dp) else RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            color = if (showSplash) splashBgColor else bgColor
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (isFullscreen) Modifier else Modifier.navigationBarsPadding())
            ) {
                if (!isFullscreen) {
                    MiniAppHeaderBar(
                        appTitle = appTitle,
                        appHandle = appHandle,
                        isInternal = resolvedApp?.isInternal == true,
                        isFullscreen = false,
                        headerColor = if (showSplash) splashHeaderColor else headerColor,
                        backButtonVisible = controller.backButtonVisible,
                        settingsButtonVisible = controller.settingsButtonVisible,
                        hasBotProfile = candidateBotId.isNotBlank(),
                        onBackClick = { controller.dispatchEventToJs("backButtonClicked") },
                        onCloseClick = { controller.requestCloseAttempt() },
                        onSettingsClick = { controller.dispatchEventToJs("settingsButtonClicked") },
                        onOpenBotProfile = onOpenBotProfile,
                        onReload = { reloadNonce++ },
                        onToggleFullscreen = {
                            controller.launchMode = MiniAppLaunchMode.FULLSCREEN
                            controller.dispatchEventToJs("fullscreenChanged", JSONObject().put("is_fullscreen", true))
                        },
                        onAddToHomeScreen = {
                            storageManager.markAddedToHomeScreen()
                            controller.dispatchEventToJs("homeScreenAdded")
                            Toast.makeText(context, "Mini App добавлено на главный экран", Toast.LENGTH_SHORT).show()
                        },
                        onShareGameScore = if (gameContext != null) controller::requestGameScoreSharing else null,
                        onCopyLink = {
                            val shareLink = when {
                                gameContext != null -> BotGameLink(gameContext.botId, gameContext.gameShortName).toUrl()
                                directLink != null && resolvedBot != null -> directLink.shareUrl(resolvedBot.id)
                                resolvedApp != null && resolvedBot != null -> "https://t.me/${resolvedBot.id}/${resolvedApp.shortName}"
                                else -> url
                            }
                            clipboard.setText(AnnotatedString(shareLink))
                            Toast.makeText(context, "Ссылка скопирована", Toast.LENGTH_SHORT).show()
                        }
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .onSizeChanged { size ->
                            val cssH = (size.height / density.density).toInt().coerceAtLeast(100)
                            if (cssH != viewportCssHeight) viewportCssHeight = cssH
                        }
                ) {
                    val internalHtml = remember(url, resolvedApp, reloadNonce) {
                        when {
                            resolvedApp?.isInternal == true -> {
                                resolvedApp.internalHtml.takeIf { it.isNotBlank() }
                                    ?: InternalMiniAppTemplates.buildTemplateHtml(
                                        templateId = resolvedApp.templateId,
                                        title = resolvedApp.title,
                                        subtitle = resolvedApp.description,
                                        accentHex = resolvedApp.accentColorHex,
                                        ctaText = resolvedApp.ctaText,
                                        itemsRaw = resolvedApp.itemsConfig,
                                        botUsername = resolvedBot?.id ?: candidateBotId
                                    )
                            }
                            InternalMiniAppTemplates.isInternalUrl(url) -> {
                                InternalMiniAppTemplates.buildTemplateHtml(
                                    templateId = "custom_html",
                                    title = appTitle,
                                    subtitle = "Внутреннее Mini App • $appHandle",
                                    accentHex = defaultTheme.buttonColor,
                                    ctaText = "Отправить",
                                    itemsRaw = "",
                                    botUsername = resolvedBot?.id ?: candidateBotId
                                )
                            }
                            else -> null
                        }
                    }

                    key(controller) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    settings.cacheMode = WebSettings.LOAD_DEFAULT
                                    settings.allowFileAccess = false
                                    settings.allowContentAccess = false
                                    controller.attachToWebView(this, protectedSdkScript, initBundle)
                                    webViewClient = object : WebViewClient() {
                                        override fun shouldInterceptRequest(
                                            view: WebView?,
                                            request: WebResourceRequest?
                                        ): WebResourceResponse? {
                                            val requestUrl = request?.url
                                            val isTelegramSdkScript = requestUrl?.scheme == "https" && (
                                                (requestUrl.host == "telegram.org" &&
                                                    (requestUrl.path == "/js/telegram-web-app.js" ||
                                                        requestUrl.path == "/js/telegram-widget.js" ||
                                                        (gameContext != null && requestUrl.path == "/js/games.js"))) ||
                                                    (requestUrl.host == "oauth.telegram.org" &&
                                                        requestUrl.path == "/js/telegram-login.js")
                                                )
                                            if (isTelegramSdkScript) {
                                                return WebResourceResponse(
                                                    "application/javascript",
                                                    "UTF-8",
                                                    ByteArrayInputStream(currentSdkScript.toByteArray(Charsets.UTF_8))
                                                ).apply {
                                                    responseHeaders = mapOf("Cache-Control" to "no-store")
                                                }
                                            }
                                            return super.shouldInterceptRequest(view, request)
                                        }

                                        override fun onPageStarted(
                                            view: WebView?,
                                            startedUrl: String?,
                                            favicon: android.graphics.Bitmap?
                                        ) {
                                            super.onPageStarted(view, startedUrl, favicon)
                                            if (view != null) controller.onNavigationStarted(view)
                                        }

                                        override fun onPageCommitVisible(view: WebView?, pageUrl: String?) {
                                            super.onPageCommitVisible(view, pageUrl)
                                            if (view != null && pageUrl != null) {
                                                controller.injectSdk(view, pageUrl, currentSdkScript, initBundle)
                                            }
                                        }

                                        override fun onPageFinished(view: WebView?, finishedUrl: String?) {
                                            super.onPageFinished(view, finishedUrl)
                                            if (view == null || finishedUrl == null || view.url != finishedUrl) return
                                            controller.injectSdk(view, finishedUrl, currentSdkScript, initBundle)
                                            showSplash = false
                                            controller.dispatchEventToJs("activated")
                                            controller.emitSafeAreas(currentSafeArea, currentContentSafeArea)
                                            controller.emitViewportChanged(viewportCssHeight, isStable = true)
                                        }

                                        override fun onReceivedError(
                                            view: WebView?,
                                            request: WebResourceRequest?,
                                            error: WebResourceError?
                                        ) {
                                            super.onReceivedError(view, request, error)
                                            if (request?.isForMainFrame == true) showSplash = false
                                        }
                                    }
                                }
                            },
                            onReset = null,
                            onRelease = { webView ->
                                controller.detachFromWebView()
                                webView.destroy()
                            },
                            update = { webView ->
                                val nextLoad = reloadNonce to (internalHtml ?: url)
                                if (webView.tag != nextLoad) {
                                    webView.tag = nextLoad
                                    showSplash = true
                                    webView.stopLoading()
                                    if (internalHtml != null) {
                                        webView.loadDataWithBaseURL(internalBaseUrl, internalHtml, "text/html", "UTF-8", null)
                                    } else {
                                        webView.loadUrl(url)
                                    }
                                }
                            }
                        )
                    }

                    MiniAppLaunchOverlay(
                        visible = showSplash,
                        backgroundColor = splashBgColor,
                        accentColor = accentColor,
                        splashIconUri = launchScreen?.splashIconUri,
                        fallbackIconId = resolvedApp?.splashIconId
                            ?: extendedConfig?.launchScreen?.splashIconId,
                        fullscreenHeaderColor = splashHeaderColor.takeIf { isFullscreen },
                        fullscreenHeaderHeight = contentSafeArea.top.dp
                    )

                    if (isFullscreen) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    onClick = {
                                        if (controller.backButtonVisible) {
                                            controller.dispatchEventToJs("backButtonClicked")
                                        } else {
                                            controller.requestCloseAttempt()
                                        }
                                    },
                                    shape = CircleShape,
                                    color = Color.Black.copy(alpha = 0.56f),
                                    modifier = Modifier
                                        .size(38.dp)
                                        .testTag("webapp_fullscreen_close_button")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (controller.backButtonVisible) Icons.AutoMirrored.Filled.ArrowBack else Icons.Filled.Close,
                                            contentDescription = if (controller.backButtonVisible) "Назад" else "Закрыть",
                                            tint = Color.White,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                }
                                if (gameContext != null) {
                                    Column {
                                        Text(appTitle, color = Color.White, maxLines = 1)
                                        Text(appHandle, color = Color.White.copy(alpha = 0.68f), maxLines = 1)
                                    }
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (controller.settingsButtonVisible) {
                                    Surface(
                                        onClick = { controller.dispatchEventToJs("settingsButtonClicked") },
                                        shape = CircleShape,
                                        color = Color.Black.copy(alpha = 0.56f),
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(Icons.Filled.Settings, contentDescription = "Настройки", tint = Color.White, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                                Surface(
                                    onClick = {
                                        controller.launchMode = MiniAppLaunchMode.FULLSIZE
                                        controller.dispatchEventToJs("fullscreenChanged", JSONObject().put("is_fullscreen", false))
                                    },
                                    shape = CircleShape,
                                    color = Color.Black.copy(alpha = 0.56f),
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Свернуть", tint = Color.White, modifier = Modifier.size(20.dp))
                                    }
                                }
                            }
                        }
                    }

                }

                MiniAppBottomButtonsBar(
                    mainButton = controller.mainButton,
                    secondaryButton = controller.secondaryButton,
                    bottomBarColor = bottomBarColor,
                    defaultPrimaryColor = accentColor,
                    defaultSecondaryColor = secondaryDefaultBg,
                    onMainClick = { controller.dispatchEventToJs("mainButtonClicked") },
                    onSecondaryClick = { controller.dispatchEventToJs("secondaryButtonClicked") },
                    modifier = if (isFullscreen) Modifier.navigationBarsPadding() else Modifier
                )
            }
        }
    }

    MiniAppSystemDialogs(
        controller = controller,
        userPhone = activeAccount?.phoneNumber,
        onForceClose = onClose
    )
}

private const val internalBaseUrl = "https://kuotex.local/"

private fun matchesLaunchUrl(configuredUrl: String, launchedUrl: String): Boolean {
    val configured = Uri.parse(configuredUrl)
    val launched = Uri.parse(launchedUrl)
    return configured.scheme.equals(launched.scheme, ignoreCase = true) &&
        configured.encodedAuthority.equals(launched.encodedAuthority, ignoreCase = true) &&
        configured.encodedPath == launched.encodedPath
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
