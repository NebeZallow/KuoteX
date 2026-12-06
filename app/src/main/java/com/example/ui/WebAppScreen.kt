package com.example.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.miniapp.MiniAppBottomButtonsBar
import com.example.miniapp.MiniAppHeaderBar
import com.example.miniapp.MiniAppInitDataBuilder
import com.example.miniapp.MiniAppLaunchMode
import com.example.miniapp.MiniAppRuntimeController
import com.example.miniapp.MiniAppSafeAreaInset
import com.example.miniapp.MiniAppStorageManager
import com.example.miniapp.MiniAppSystemDialogs
import com.example.miniapp.MiniAppThemeParams
import com.example.miniapp.TelegramWebAppSdkScript
import com.example.ui.bot.InternalMiniAppTemplates
import com.example.ui.botapi.BotRegistry
import com.example.ui.botapi.CustomBot
import kotlinx.coroutines.delay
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
    onSendData: (String) -> Unit = {},
    onOpenBotProfile: () -> Unit = {},
    onOpenTelegramLink: (String) -> Unit = {},
    onSwitchInlineQuery: (String) -> Unit = {},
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
    val resolvedApp = remember(candidateBotId, url, resolvedBot) {
        InternalMiniAppTemplates.resolveWebAppByUrl(candidateBotId, url)
    }

    val appTitle = resolvedApp?.title?.takeIf { it.isNotBlank() }
        ?: resolvedBot?.menuButtonText?.takeIf { it.isNotBlank() }
        ?: rawBot?.name
        ?: "Mini App"
    val appHandle = (resolvedBot?.id ?: rawBot?.id)?.let { "@$it" } ?: "Mini App"
    val initialLaunchMode = remember(resolvedApp?.launchMode, resolvedBot?.id) {
        MiniAppLaunchMode.fromRaw(
            resolvedApp?.launchMode ?: resolvedBot?.readExtendedConfig()?.mainAppMode
        )
    }

    val defaultTheme = remember(isDark, resolvedApp) {
        MiniAppThemeParams.create(
            isDark = isDark,
            bgHex = if (isDark) resolvedApp?.darkBgColorHex else resolvedApp?.lightBgColorHex,
            headerHex = if (isDark) resolvedApp?.darkHeaderColorHex else resolvedApp?.lightHeaderColorHex,
            accentHex = resolvedApp?.accentColorHex
        )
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

    val controller = remember(url, candidateBotId, activeAccount?.id) {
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
            }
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
    val sdkScript = remember(initBundle.rawInitData, isDark, defaultTheme, safeArea, contentSafeArea) {
        TelegramWebAppSdkScript.buildSdkScript(
            initData = initBundle.rawInitData,
            initDataUnsafeJson = initBundle.initDataUnsafeJson,
            colorScheme = if (isDark) "dark" else "light",
            themeParams = defaultTheme,
            viewportHeightPx = viewportCssHeight.toFloat(),
            isExpanded = controller.launchMode != MiniAppLaunchMode.COMPACT,
            isFullscreen = controller.launchMode == MiniAppLaunchMode.FULLSCREEN,
            safeArea = safeArea,
            contentSafeArea = contentSafeArea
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

    var showSplash by remember(url) { mutableStateOf(true) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    LaunchedEffect(url, reloadNonce) {
        showSplash = true
        delay(280L)
        showSplash = false
    }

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
    val isFullscreen = controller.launchMode == MiniAppLaunchMode.FULLSCREEN
    val containerFraction = when (controller.launchMode) {
        MiniAppLaunchMode.COMPACT -> 0.76f
        MiniAppLaunchMode.FULLSCREEN -> 1.0f
        MiniAppLaunchMode.FULLSIZE -> 0.96f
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
                .then(if (isFullscreen) Modifier else Modifier.statusBarsPadding())
                .clickable(enabled = false) {},
            shape = if (isFullscreen) RoundedCornerShape(0.dp) else RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            color = bgColor
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
            ) {
                if (!isFullscreen) {
                    MiniAppHeaderBar(
                        appTitle = appTitle,
                        appHandle = appHandle,
                        isInternal = resolvedApp?.isInternal == true,
                        isFullscreen = false,
                        headerColor = headerColor,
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
                        onCopyLink = {
                            val shareLink = if (resolvedApp != null && resolvedBot != null) {
                                "https://t.me/${resolvedBot.id}/${resolvedApp.shortName}"
                            } else {
                                url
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

                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                controller.webView = this
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.cacheMode = WebSettings.LOAD_DEFAULT
                                settings.allowFileAccess = false
                                settings.allowContentAccess = false
                                addJavascriptInterface(controller.createJsInterface(), "Android")
                                webViewClient = object : WebViewClient() {
                                    override fun shouldInterceptRequest(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): WebResourceResponse? {
                                        val reqUrl = request?.url?.toString().orEmpty()
                                        if (reqUrl.startsWith("https://telegram.org/js/telegram-web-app.js")) {
                                            return WebResourceResponse(
                                                "application/javascript",
                                                "UTF-8",
                                                ByteArrayInputStream(sdkScript.toByteArray(Charsets.UTF_8))
                                            )
                                        }
                                        return super.shouldInterceptRequest(view, request)
                                    }

                                    override fun onPageStarted(
                                        view: WebView?,
                                        startedUrl: String?,
                                        favicon: android.graphics.Bitmap?
                                    ) {
                                        super.onPageStarted(view, startedUrl, favicon)
                                        view?.evaluateJavascript(sdkScript, null)
                                    }

                                    override fun onPageFinished(view: WebView?, finishedUrl: String?) {
                                        super.onPageFinished(view, finishedUrl)
                                        view?.evaluateJavascript(sdkScript, null)
                                        controller.dispatchEventToJs("activated")
                                        controller.emitSafeAreas(safeArea, contentSafeArea)
                                        controller.emitViewportChanged(viewportCssHeight, isStable = true)
                                    }
                                }
                                if (internalHtml != null) {
                                    loadDataWithBaseURL("https://kuotex.local/", internalHtml, "text/html", "UTF-8", null)
                                } else {
                                    loadUrl(url)
                                }
                            }
                        },
                        update = { webView ->
                            controller.webView = webView
                            if (internalHtml != null) {
                                val nextKey = reloadNonce to internalHtml.hashCode()
                                if (webView.tag != nextKey) {
                                    webView.tag = nextKey
                                    webView.loadDataWithBaseURL("https://kuotex.local/", internalHtml, "text/html", "UTF-8", null)
                                }
                            } else {
                                val nextKey = reloadNonce to url
                                if (webView.tag != nextKey) {
                                    webView.tag = nextKey
                                    webView.loadUrl(url)
                                }
                            }
                        }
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

                    androidx.compose.animation.AnimatedVisibility(
                        visible = showSplash,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(bgColor),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Surface(
                                    shape = RoundedCornerShape(22.dp),
                                    color = accentColor.copy(alpha = 0.16f),
                                    modifier = Modifier.size(72.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = splashIconForId(resolvedApp?.splashIconId ?: "sparkles"),
                                            contentDescription = null,
                                            tint = accentColor,
                                            modifier = Modifier.size(36.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    text = appTitle,
                                    color = if (bgColor.luminance() < 0.5f) Color.White else Color(0xFF111827),
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 16.sp
                                )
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
                    onSecondaryClick = { controller.dispatchEventToJs("secondaryButtonClicked") }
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

private fun splashIconForId(id: String) = when (id) {
    "rocket" -> Icons.Filled.RocketLaunch
    "bolt" -> Icons.Filled.Bolt
    "shop" -> Icons.Filled.ShoppingBag
    "game" -> Icons.Filled.SportsEsports
    "code" -> Icons.Filled.Code
    else -> Icons.Filled.AutoAwesome
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
