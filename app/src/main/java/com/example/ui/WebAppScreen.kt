package com.example.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.net.http.SslError
import android.os.Bundle
import android.os.Build
import android.util.Log
import android.view.View
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.api.WidgetManager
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
import com.example.ui.bot.InternalMiniAppTemplates
import com.example.ui.botapi.BotFatherProtocol
import com.example.ui.botapi.BotRegistry
import com.example.ui.botapi.CustomBot
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.io.ByteArrayInputStream

private data class MiniAppLoadError(
    val title: String,
    val message: String,
    val failingUrl: String
)

private fun isOAuthUrl(uri: Uri): Boolean {
    val host = uri.host?.lowercase() ?: return false
    return uri.scheme.equals("https", ignoreCase = true) &&
        (host == "id.vk.com" || host == "oauth.vk.com" || host == "accounts.google.com")
}

private fun openOAuthCustomTab(context: Context, uri: Uri, toolbarColor: Int): Boolean {
    val customTabIntent = Intent(Intent.ACTION_VIEW, uri).apply {
        putExtra("android.support.customtabs.extra.SESSION", null as Bundle?)
        putExtra("android.support.customtabs.extra.TOOLBAR_COLOR", toolbarColor)
    }
    val chromeIntent = Intent(customTabIntent).setPackage("com.android.chrome")
    if (runCatching { context.startActivity(chromeIntent) }.isSuccess) return true
    return runCatching { context.startActivity(customTabIntent) }.isSuccess
}

private sealed interface MiniAppJsDialog {
    val message: String

    data class Alert(override val message: String, val result: JsResult) : MiniAppJsDialog
    data class Confirm(override val message: String, val result: JsResult) : MiniAppJsDialog
    data class Prompt(override val message: String, val defaultValue: String, val result: JsPromptResult) : MiniAppJsDialog
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebAppScreen(
    url: String,
    initData: String,
    botId: String = "",
    activeAccount: UserAccount? = null,
    chatId: String = "",
    directLinkId: String? = null,
    isMinimized: Boolean = false,
    onMinimize: (() -> Unit)? = null,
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

    val effectiveUrl = remember(url) {
        if (InternalMiniAppTemplates.isInternalUrl(url)) {
            url
        } else {
            BotFatherProtocol.validateWebAppUrl(url) ?: url.trim()
        }
    }

    val candidateBotId = remember(botId, effectiveUrl) {
        botId.ifBlank {
            if (InternalMiniAppTemplates.isInternalUrl(effectiveUrl)) {
                effectiveUrl.removePrefix("internal://").substringBefore("/")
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
    val resolvedApp = remember(candidateBotId, effectiveUrl, resolvedBot, directLink, legacyDirectApp) {
        if (directLink == null || InternalMiniAppTemplates.isInternalUrl(effectiveUrl)) {
            InternalMiniAppTemplates.resolveWebAppByUrl(candidateBotId, effectiveUrl)
        } else {
            legacyDirectApp
        }
    }
    val isMainApp = miniAppConfig?.mainApp?.let { it.enabled && matchesLaunchUrl(it.url, effectiveUrl) } == true
    val isMenuApp = miniAppConfig?.menuButton?.let { it.enabled && matchesLaunchUrl(it.url, effectiveUrl) } == true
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
    val initBundle = remember(activeAccount?.id, candidateBotId, chatId, effectiveUrl, initData) {
        MiniAppInitDataBuilder.build(
            account = activeAccount,
            bot = rawBot,
            botId = candidateBotId,
            chatId = chatId,
            url = effectiveUrl,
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
    var pendingGeoCallback by remember { mutableStateOf<Pair<String, GeolocationPermissions.Callback>?>(null) }
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val granted = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        pendingGeoCallback?.let { (geoOrigin, geoCb) ->
            geoCb.invoke(geoOrigin, granted, false)
            pendingGeoCallback = null
        }
        controllerRef?.onLocationPermissionResult(granted)
    }

    var pendingFilePathCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    val fileChooserLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { activityResult ->
        val callback = pendingFilePathCallback
        pendingFilePathCallback = null
        if (callback == null) return@rememberLauncherForActivityResult
        val data = activityResult.data
        val uris = if (activityResult.resultCode == Activity.RESULT_OK && data != null) {
            val clip = data.clipData
            if (clip != null && clip.itemCount > 0) {
                Array(clip.itemCount) { idx -> clip.getItemAt(idx).uri }
            } else {
                WebChromeClient.FileChooserParams.parseResult(activityResult.resultCode, data)
            }
        } else {
            null
        }
        callback.onReceiveValue(uris)
    }

    var pendingWebPermissionRequest by remember { mutableStateOf<PermissionRequest?>(null) }
    var pendingWebGrantedResources by remember { mutableStateOf<List<String>>(emptyList()) }
    val webMediaPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val req = pendingWebPermissionRequest
        val readyResources = pendingWebGrantedResources
        pendingWebPermissionRequest = null
        pendingWebGrantedResources = emptyList()
        if (req == null) return@rememberLauncherForActivityResult
        val grantedResources = buildList {
            addAll(readyResources)
            if (PermissionRequest.RESOURCE_VIDEO_CAPTURE in req.resources &&
                perms[Manifest.permission.CAMERA] == true
            ) {
                add(PermissionRequest.RESOURCE_VIDEO_CAPTURE)
            }
            if (PermissionRequest.RESOURCE_AUDIO_CAPTURE in req.resources &&
                perms[Manifest.permission.RECORD_AUDIO] == true
            ) {
                add(PermissionRequest.RESOURCE_AUDIO_CAPTURE)
            }
        }.distinct().toTypedArray()
        if (grantedResources.isNotEmpty()) req.grant(grantedResources) else req.deny()
    }

    val submitScore by rememberUpdatedState(onGameScore)
    val currentOpenTelegramLink by rememberUpdatedState(onOpenTelegramLink)
    val controller = remember(effectiveUrl, candidateBotId, activeAccount?.id, gameContext) {
        MiniAppRuntimeController(
            context = context,
            storage = storageManager,
            initialLaunchMode = initialLaunchMode,
            defaultTheme = defaultTheme,
            onClose = onClose,
            onSendData = onSendData,
            onOpenTelegramLink = { link -> currentOpenTelegramLink(link) },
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
                effectiveUrl
            } else if (InternalMiniAppTemplates.isInternalUrl(effectiveUrl) || resolvedApp?.isInternal == true) {
                internalBaseUrl
            } else {
                directLink?.targetUrl ?: effectiveUrl
            },
            sameOriginRestriction = miniAppConfig?.sameOriginRestriction ?: true,
            onValidateOidcRequest = { req ->
                val oidc = resolvedBot?.ensureOidcConfig()
                if (oidc == null || !oidc.enabled) {
                    false
                } else {
                    val originToCheck = req.pageOrigin.ifBlank { effectiveUrl }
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

    DisposableEffect(controller.isOrientationLocked, isMinimized) {
        val activity = context.findActivity()
        val prevOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        if (controller.isOrientationLocked && !isMinimized && activity != null) {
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
    val allowedOrigins = controller.allowedOrigins
    val (sdkScript, protectedSdkScript) = remember(
        initBundle, allowedOrigins, isDark, defaultTheme, viewportCssHeight, controller.launchMode, safeArea, contentSafeArea, gameContext
    ) {
        fun buildScript(bundle: MiniAppInitBundle?) = TelegramWebAppSdkScript.buildSdkScript(
            allowedOrigins = allowedOrigins,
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
        if (allowedOrigins == null) protectedScript to protectedScript else buildScript(null) to protectedScript
    }
    val currentPublicSdkScript by rememberUpdatedState(sdkScript)
    val currentProtectedSdkScript by rememberUpdatedState(protectedSdkScript)
    val currentSafeArea by rememberUpdatedState(safeArea)
    val currentContentSafeArea by rememberUpdatedState(contentSafeArea)

    val launchUrl = remember(effectiveUrl, initBundle, defaultTheme, controller) {
        if (InternalMiniAppTemplates.isInternalUrl(effectiveUrl)) {
            effectiveUrl
        } else {
            MiniAppInitDataBuilder.buildLaunchUrlWithFragment(
                baseUrl = effectiveUrl,
                initBundle = initBundle,
                themeParams = defaultTheme,
                version = "8.0",
                platform = "android",
                includeInitData = controller.isOriginAllowed(effectiveUrl)
            )
        }
    }

    var reloadNonce by remember(controller) { mutableIntStateOf(0) }
    var showSplash by remember(controller) { mutableStateOf(true) }
    var loadingProgress by remember(controller) { mutableIntStateOf(0) }
    var isPageLoading by remember(controller) { mutableStateOf(true) }
    var pageError by remember(controller) { mutableStateOf<MiniAppLoadError?>(null) }
    var jsDialog by remember { mutableStateOf<MiniAppJsDialog?>(null) }
    var webViewRef by remember(controller) { mutableStateOf<WebView?>(null) }

    LaunchedEffect(controller.isReady) {
        if (controller.isReady) showSplash = false
    }

    LaunchedEffect(reloadNonce, effectiveUrl) {
        delay(3000L)
        showSplash = false
    }

    var containerHeightPx by remember { mutableIntStateOf(0) }
    var entered by remember(controller) { mutableStateOf(false) }
    LaunchedEffect(controller) { entered = true }

    val expandProgress by animateFloatAsState(
        targetValue = if (!entered || isMinimized) 0f else 1f,
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "webapp_expand_progress"
    )

    LaunchedEffect(isMinimized, expandProgress, webViewRef) {
        webViewRef?.visibility = if (isMinimized && expandProgress <= 0.02f) View.INVISIBLE else View.VISIBLE
    }

    if (controller.showGameScoreShareConfirmation && !isMinimized) {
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

    jsDialog?.takeIf { !isMinimized }?.let { activeDialog ->
        var promptValue by remember(activeDialog) {
            mutableStateOf((activeDialog as? MiniAppJsDialog.Prompt)?.defaultValue.orEmpty())
        }
        AlertDialog(
            onDismissRequest = {
                when (activeDialog) {
                    is MiniAppJsDialog.Alert -> activeDialog.result.confirm()
                    is MiniAppJsDialog.Confirm -> activeDialog.result.cancel()
                    is MiniAppJsDialog.Prompt -> activeDialog.result.cancel()
                }
                jsDialog = null
            },
            title = { Text(appTitle, fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(activeDialog.message)
                    if (activeDialog is MiniAppJsDialog.Prompt) {
                        OutlinedTextField(
                            value = promptValue,
                            onValueChange = { promptValue = it },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    when (activeDialog) {
                        is MiniAppJsDialog.Alert -> activeDialog.result.confirm()
                        is MiniAppJsDialog.Confirm -> activeDialog.result.confirm()
                        is MiniAppJsDialog.Prompt -> activeDialog.result.confirm(promptValue)
                    }
                    jsDialog = null
                }) {
                    Text("OK")
                }
            },
            dismissButton = if (activeDialog !is MiniAppJsDialog.Alert) {
                {
                    TextButton(onClick = {
                        when (activeDialog) {
                            is MiniAppJsDialog.Confirm -> activeDialog.result.cancel()
                            is MiniAppJsDialog.Prompt -> activeDialog.result.cancel()
                            is MiniAppJsDialog.Alert -> activeDialog.result.confirm()
                        }
                        jsDialog = null
                    }) {
                        Text("Отмена")
                    }
                }
            } else null
        )
    }

    LaunchedEffect(safeArea, contentSafeArea) {
        controller.emitSafeAreas(safeArea, contentSafeArea)
    }
    LaunchedEffect(viewportCssHeight, controller.launchMode) {
        controller.emitViewportChanged(viewportCssHeight, isStable = true)
    }
    LaunchedEffect(isDark, defaultTheme) {
        controller.emitThemeChanged(isDark)
    }

    BackHandler(enabled = !isMinimized) {
        controller.handleHardwareBack()
    }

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

    val scrimAlpha = (if (isFullscreen) 1f else 0.54f) * expandProgress
    val scrimInteractionSource = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { containerHeightPx = it.height }
            .then(
                if (scrimAlpha > 0.001f) {
                    Modifier.background(Color.Black.copy(alpha = scrimAlpha))
                } else Modifier
            )
            .then(
                if (!isMinimized && !isFullscreen && controller.isVerticalSwipesEnabled) {
                    Modifier.clickable(
                        interactionSource = scrimInteractionSource,
                        indication = null
                    ) {
                        onMinimize?.invoke() ?: controller.requestCloseAttempt()
                    }
                } else Modifier
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        val slideOffsetPx = (1f - expandProgress) * containerHeightPx.coerceAtLeast(1)
        val sheetInteractionSource = remember { MutableInteractionSource() }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(containerFraction)
                .graphicsLayer {
                    translationY = slideOffsetPx
                    alpha = if (expandProgress >= 0.999f) 1f else expandProgress.coerceIn(0f, 1f)
                }
                .then(
                    if (!isMinimized) {
                        Modifier.clickable(
                            interactionSource = sheetInteractionSource,
                            indication = null,
                            enabled = false
                        ) {}
                    } else Modifier
                ),
            shape = if (isFullscreen) RoundedCornerShape(0.dp) else RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            color = if (showSplash) splashBgColor else bgColor
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (isFullscreen) Modifier else Modifier.navigationBarsPadding())
            ) {
                if (!isFullscreen) {
                    val customHeaderApplied = !controller.headerColorHex.equals(defaultTheme.headerBgColor, ignoreCase = true)
                    MiniAppHeaderBar(
                        appTitle = appTitle,
                        appHandle = appHandle,
                        isInternal = resolvedApp?.isInternal == true,
                        isFullscreen = false,
                        headerColor = if (showSplash && !customHeaderApplied) splashHeaderColor else headerColor,
                        backButtonVisible = controller.backButtonVisible,
                        settingsButtonVisible = controller.settingsButtonVisible,
                        hasBotProfile = candidateBotId.isNotBlank(),
                        onBackClick = { controller.dispatchEventToJs("backButtonClicked") },
                        onCloseClick = { controller.requestCloseAttempt() },
                        onMinimizeClick = { onMinimize?.invoke() ?: controller.requestCloseAttempt() },
                        onSettingsClick = { controller.dispatchEventToJs("settingsButtonClicked") },
                        onOpenBotProfile = onOpenBotProfile,
                        onReload = {
                            pageError = null
                            isPageLoading = true
                            loadingProgress = 10
                            reloadNonce++
                        },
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
                                else -> effectiveUrl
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
                    val internalHtml = remember(effectiveUrl, resolvedApp, reloadNonce) {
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
                            InternalMiniAppTemplates.isInternalUrl(effectiveUrl) -> {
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
                                    val webViewInstance = this
                                    webViewRef = webViewInstance
                                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
                                    isFocusable = true
                                    isFocusableInTouchMode = true
                                    overScrollMode = View.OVER_SCROLL_NEVER
                                    isHorizontalScrollBarEnabled = false
                                    CookieManager.getInstance().apply {
                                        setAcceptCookie(true)
                                        setAcceptThirdPartyCookies(webViewInstance, true)
                                    }
                                    settings.apply {
                                        javaScriptEnabled = true
                                        domStorageEnabled = true
                                        databaseEnabled = true
                                        useWideViewPort = true
                                        loadWithOverviewMode = true
                                        mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                        javaScriptCanOpenWindowsAutomatically = true
                                        setSupportMultipleWindows(false)
                                        mediaPlaybackRequiresUserGesture = false
                                        loadsImagesAutomatically = true
                                        cacheMode = WebSettings.LOAD_DEFAULT
                                        allowFileAccess = true
                                        allowContentAccess = true
                                        val cleanUa = userAgentString
                                            .replace("; wv)", ")")
                                            .replace("; wv;", ";")
                                        val tgUa = "KuoteX-Android/1.0 Telegram-Android/11.3.3 " +
                                            "(Android ${Build.VERSION.RELEASE}; SDK ${Build.VERSION.SDK_INT}; HIGH)"
                                        userAgentString = "$cleanUa $tgUa"
                                    }
                                    controller.attachToWebView(this, protectedSdkScript, initBundle)
                                    webChromeClient = object : WebChromeClient() {
                                        override fun onCreateWindow(
                                            view: WebView?,
                                            isDialog: Boolean,
                                            isUserGesture: Boolean,
                                            resultMsg: android.os.Message?
                                        ): Boolean {
                                            // Keep popup requests in the existing WebView instead of creating a blank window.
                                            return false
                                        }

                                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                            loadingProgress = newProgress
                                            if (newProgress >= 95 || controller.isReady) showSplash = false
                                            if (newProgress >= 100) isPageLoading = false
                                        }

                                        override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                                            if (consoleMessage != null) {
                                                val msg = "[${consoleMessage.sourceId()}:${consoleMessage.lineNumber()}] " +
                                                    consoleMessage.message()
                                                when (consoleMessage.messageLevel()) {
                                                    ConsoleMessage.MessageLevel.ERROR -> Log.e("MiniAppWebView", msg)
                                                    ConsoleMessage.MessageLevel.WARNING -> Log.w("MiniAppWebView", msg)
                                                    else -> Log.d("MiniAppWebView", msg)
                                                }
                                            }
                                            return true
                                        }

                                        override fun onJsAlert(
                                            view: WebView?,
                                            url: String?,
                                            message: String?,
                                            result: JsResult?
                                        ): Boolean {
                                            if (result == null) return false
                                            jsDialog = MiniAppJsDialog.Alert(message.orEmpty(), result)
                                            return true
                                        }

                                        override fun onJsConfirm(
                                            view: WebView?,
                                            url: String?,
                                            message: String?,
                                            result: JsResult?
                                        ): Boolean {
                                            if (result == null) return false
                                            jsDialog = MiniAppJsDialog.Confirm(message.orEmpty(), result)
                                            return true
                                        }

                                        override fun onJsPrompt(
                                            view: WebView?,
                                            url: String?,
                                            message: String?,
                                            defaultValue: String?,
                                            result: JsPromptResult?
                                        ): Boolean {
                                            if (result == null) return false
                                            jsDialog = MiniAppJsDialog.Prompt(message.orEmpty(), defaultValue.orEmpty(), result)
                                            return true
                                        }

                                        override fun onGeolocationPermissionsShowPrompt(
                                            origin: String?,
                                            callback: GeolocationPermissions.Callback?
                                        ) {
                                            if (origin == null || callback == null) return
                                            if (controller.hardware.isLocationPermissionGranted()) {
                                                callback.invoke(origin, true, false)
                                            } else {
                                                pendingGeoCallback?.let { (oldOrigin, oldCb) ->
                                                    oldCb.invoke(oldOrigin, false, false)
                                                }
                                                pendingGeoCallback = origin to callback
                                                locationPermissionLauncher.launch(
                                                    arrayOf(
                                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                                    )
                                                )
                                            }
                                        }

                                        override fun onPermissionRequest(request: PermissionRequest?) {
                                            if (request == null) return
                                            val resources = request.resources ?: emptyArray()
                                            val neededPerms = mutableListOf<String>()
                                            val readyResources = mutableListOf<String>()
                                            for (res in resources) {
                                                when (res) {
                                                    PermissionRequest.RESOURCE_VIDEO_CAPTURE -> {
                                                        if (ContextCompat.checkSelfPermission(
                                                                context,
                                                                Manifest.permission.CAMERA
                                                            ) == PackageManager.PERMISSION_GRANTED
                                                        ) {
                                                            readyResources.add(res)
                                                        } else {
                                                            neededPerms.add(Manifest.permission.CAMERA)
                                                        }
                                                    }
                                                    PermissionRequest.RESOURCE_AUDIO_CAPTURE -> {
                                                        if (ContextCompat.checkSelfPermission(
                                                                context,
                                                                Manifest.permission.RECORD_AUDIO
                                                            ) == PackageManager.PERMISSION_GRANTED
                                                        ) {
                                                            readyResources.add(res)
                                                        } else {
                                                            neededPerms.add(Manifest.permission.RECORD_AUDIO)
                                                        }
                                                    }
                                                    else -> readyResources.add(res)
                                                }
                                            }
                                            if (neededPerms.isEmpty()) {
                                                if (readyResources.isNotEmpty()) {
                                                    request.grant(readyResources.toTypedArray())
                                                } else {
                                                    request.deny()
                                                }
                                            } else {
                                                pendingWebPermissionRequest?.deny()
                                                pendingWebPermissionRequest = request
                                                pendingWebGrantedResources = readyResources
                                                webMediaPermissionLauncher.launch(neededPerms.distinct().toTypedArray())
                                            }
                                        }

                                        override fun onShowFileChooser(
                                            webView: WebView?,
                                            filePathCallback: ValueCallback<Array<Uri>>?,
                                            fileChooserParams: FileChooserParams?
                                        ): Boolean {
                                            pendingFilePathCallback?.onReceiveValue(null)
                                            pendingFilePathCallback = filePathCallback
                                            val intent = runCatching { fileChooserParams?.createIntent() }.getOrNull()
                                                ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                                                    addCategory(Intent.CATEGORY_OPENABLE)
                                                    type = fileChooserParams?.acceptTypes
                                                        ?.firstOrNull { it.isNotBlank() } ?: "*/*"
                                                    if (fileChooserParams?.mode == FileChooserParams.MODE_OPEN_MULTIPLE) {
                                                        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                                                    }
                                                }
                                            return runCatching {
                                                fileChooserLauncher.launch(intent)
                                                true
                                            }.getOrElse {
                                                pendingFilePathCallback?.onReceiveValue(null)
                                                pendingFilePathCallback = null
                                                false
                                            }
                                        }
                                    }
                                    webViewClient = object : WebViewClient() {
                                        override fun shouldInterceptRequest(
                                            view: WebView?,
                                            request: WebResourceRequest?
                                        ): WebResourceResponse? {
                                            val requestUrl = request?.url
                                            val scheme = requestUrl?.scheme?.lowercase()
                                            val host = requestUrl?.host?.lowercase()
                                            val isTelegramSdkScript = (scheme == "https" || scheme == "http") && (
                                                ((host == "telegram.org" || host == "www.telegram.org" || host == "core.telegram.org") &&
                                                    (requestUrl.path == "/js/telegram-web-app.js" ||
                                                        requestUrl.path == "/js/telegram-widget.js" ||
                                                        (gameContext != null && requestUrl.path == "/js/games.js"))) ||
                                                    (host == "oauth.telegram.org" &&
                                                        requestUrl.path == "/js/telegram-login.js")
                                                )
                                            if (isTelegramSdkScript) {
                                                return WebResourceResponse(
                                                    "application/javascript",
                                                    "utf-8",
                                                    ByteArrayInputStream(currentPublicSdkScript.toByteArray(Charsets.UTF_8))
                                                ).apply {
                                                    responseHeaders = mapOf(
                                                        "Cache-Control" to "no-store",
                                                        "Access-Control-Allow-Origin" to "*"
                                                    )
                                                }
                                            }
                                            return super.shouldInterceptRequest(view, request)
                                        }

                                        override fun shouldOverrideUrlLoading(
                                            view: WebView?,
                                            request: WebResourceRequest?
                                        ): Boolean {
                                            val targetUri = request?.url ?: return false
                                            val targetStr = targetUri.toString()
                                            val scheme = targetUri.scheme?.lowercase().orEmpty()
                                            val host = targetUri.host?.lowercase().orEmpty()
                                            if (scheme == "tg" || scheme == "kuotex" ||
                                                host in setOf("t.me", "telegram.me", "kuotex.me")
                                            ) {
                                                currentOpenTelegramLink(targetStr)
                                                return true
                                            }
                                            if (scheme in setOf("http", "https", "about", "data", "blob")) {
                                                if (isOAuthUrl(targetUri) && request.hasGesture() &&
                                                    openOAuthCustomTab(context, targetUri, headerColor.toArgb())
                                                ) {
                                                    return true
                                                }
                                                return false
                                            }
                                            if (scheme == "intent") {
                                                val parsedIntent = runCatching {
                                                    Intent.parseUri(targetStr, Intent.URI_INTENT_SCHEME)
                                                }.getOrNull()
                                                if (parsedIntent != null) {
                                                    parsedIntent.addCategory(Intent.CATEGORY_BROWSABLE)
                                                    parsedIntent.component = null
                                                    parsedIntent.selector = null
                                                    val launched = runCatching {
                                                        context.startActivity(parsedIntent)
                                                        true
                                                    }.getOrDefault(false)
                                                    if (!launched) {
                                                        val fallbackUrl = parsedIntent.getStringExtra("browser_fallback_url")
                                                        if (!fallbackUrl.isNullOrBlank()) {
                                                            val fallbackUri = Uri.parse(fallbackUrl)
                                                            if (fallbackUri.scheme?.lowercase() in setOf("http", "https")) {
                                                                view?.loadUrl(fallbackUrl)
                                                            }
                                                        }
                                                    }
                                                }
                                                return true
                                            }
                                            runCatching {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, targetUri))
                                            }
                                            return true
                                        }

                                        override fun onPageStarted(
                                            view: WebView?,
                                            startedUrl: String?,
                                            favicon: android.graphics.Bitmap?
                                        ) {
                                            super.onPageStarted(view, startedUrl, favicon)
                                            pageError = null
                                            isPageLoading = true
                                            if (view != null) {
                                                controller.onNavigationStarted(view)
                                                controller.injectSdk(
                                                    view = view,
                                                    pageUrl = startedUrl ?: view.url,
                                                    protectedSdkScript = currentProtectedSdkScript,
                                                    publicSdkScript = currentPublicSdkScript,
                                                    initBundle = initBundle
                                                )
                                            }
                                        }

                                        override fun onPageCommitVisible(view: WebView?, pageUrl: String?) {
                                            super.onPageCommitVisible(view, pageUrl)
                                            if (view != null) {
                                                controller.injectSdk(
                                                    view = view,
                                                    pageUrl = pageUrl ?: view.url,
                                                    protectedSdkScript = currentProtectedSdkScript,
                                                    publicSdkScript = currentPublicSdkScript,
                                                    initBundle = initBundle
                                                )
                                            }
                                        }

                                        override fun onPageFinished(view: WebView?, finishedUrl: String?) {
                                            super.onPageFinished(view, finishedUrl)
                                            if (view != null) {
                                                controller.injectSdk(
                                                    view = view,
                                                    pageUrl = finishedUrl ?: view.url,
                                                    protectedSdkScript = currentProtectedSdkScript,
                                                    publicSdkScript = currentPublicSdkScript,
                                                    initBundle = initBundle
                                                )
                                            }
                                            runCatching { CookieManager.getInstance().flush() }
                                            showSplash = false
                                            isPageLoading = false
                                            loadingProgress = 100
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
                                            if (request?.isForMainFrame == true) {
                                                val desc = error?.description?.toString().orEmpty()
                                                if (desc.contains("ERR_ABORTED", ignoreCase = true)) return
                                                showSplash = false
                                                isPageLoading = false
                                                pageError = MiniAppLoadError(
                                                    title = "Сайт не отвечает",
                                                    message = buildErrorExplanation(desc, request.url?.toString() ?: effectiveUrl),
                                                    failingUrl = request.url?.toString() ?: effectiveUrl
                                                )
                                            }
                                        }

                                        override fun onReceivedSslError(
                                            view: WebView?,
                                            handler: SslErrorHandler?,
                                            error: SslError?
                                        ) {
                                            handler?.cancel()
                                            val failingUrl = error?.url.orEmpty()
                                            val pageUrl = view?.url ?: effectiveUrl
                                            val failingHost = Uri.parse(failingUrl).host
                                            val pageHost = Uri.parse(pageUrl).host
                                            val isMainDocumentError = failingUrl == pageUrl ||
                                                (!failingHost.isNullOrBlank() &&
                                                    failingHost.equals(pageHost, ignoreCase = true))
                                            if (!isMainDocumentError) return
                                            showSplash = false
                                            isPageLoading = false
                                            pageError = MiniAppLoadError(
                                                title = "Ошибка защищённого соединения",
                                                message = "Сервер вернул некорректный SSL-сертификат. Можно повторить или открыть страницу во внешнем браузере.",
                                                failingUrl = failingUrl.ifBlank { effectiveUrl }
                                            )
                                        }
                                    }
                                }
                            },
                            onReset = null,
                            onRelease = { webView ->
                                pendingFilePathCallback?.onReceiveValue(null)
                                pendingFilePathCallback = null
                                pendingWebPermissionRequest?.deny()
                                pendingWebPermissionRequest = null
                                pendingGeoCallback?.let { (origin, cb) -> cb.invoke(origin, false, false) }
                                pendingGeoCallback = null
                                runCatching { CookieManager.getInstance().flush() }
                                if (webViewRef === webView) webViewRef = null
                                controller.detachFromWebView()
                                webView.destroy()
                            },
                            update = { webView ->
                                val nextLoad = reloadNonce to (internalHtml ?: launchUrl)
                                if (webView.tag != nextLoad) {
                                    webView.tag = nextLoad
                                    pageError = null
                                    showSplash = true
                                    isPageLoading = true
                                    loadingProgress = 10
                                    webView.stopLoading()
                                    if (internalHtml != null) {
                                        webView.loadDataWithBaseURL(internalBaseUrl, internalHtml, "text/html", "UTF-8", null)
                                    } else {
                                        webView.loadUrl(launchUrl)
                                    }
                                }
                            }
                        )
                    }

                    pageError?.let { error ->
                        val textPrimary = if (bgColor.luminance() < 0.5f) Color.White else Color(0xFF111827)
                        val textSecondary = textPrimary.copy(alpha = 0.68f)
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(bgColor)
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                modifier = Modifier.widthIn(max = 340.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = accentColor.copy(alpha = 0.14f),
                                    modifier = Modifier.size(64.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Filled.WifiOff,
                                            contentDescription = null,
                                            tint = accentColor,
                                            modifier = Modifier.size(30.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = error.title,
                                    color = textPrimary,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = error.message,
                                    color = textSecondary,
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = error.failingUrl,
                                    color = textSecondary.copy(alpha = 0.72f),
                                    fontSize = 11.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(4.dp))
                                Button(
                                    onClick = {
                                        pageError = null
                                        isPageLoading = true
                                        loadingProgress = 10
                                        reloadNonce++
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = accentColor),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("webapp_retry_button")
                                ) {
                                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Повторить", fontWeight = FontWeight.SemiBold)
                                }
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(error.failingUrl)))
                                        }.onFailure {
                                            Toast.makeText(context, "Не удалось открыть браузер", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                ) {
                                    Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Открыть в браузере")
                                }
                            }
                        }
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

                    if (isPageLoading && pageError == null && loadingProgress in 1..99) {
                        LinearProgressIndicator(
                            progress = { loadingProgress / 100f },
                            color = accentColor,
                            trackColor = Color.Transparent,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .height(3.dp)
                        )
                    }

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
                                    modifier = Modifier
                                        .size(38.dp)
                                        .testTag("webapp_fullscreen_collapse_button")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Выйти из полноэкранного режима", tint = Color.White, modifier = Modifier.size(20.dp))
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

    if (!isMinimized) {
        MiniAppSystemDialogs(
            controller = controller,
            userPhone = activeAccount?.phoneNumber,
            onForceClose = onClose
        )
    }
}

private const val internalBaseUrl = "https://kuotex.local/"

private fun buildErrorExplanation(rawDescription: String, url: String): String {
    val normalized = rawDescription.uppercase()
    return when {
        "NAME_NOT_RESOLVED" in normalized -> "Не удалось найти адрес сервера ($url). Проверьте домен или подключение к интернету."
        "CONNECTION_REFUSED" in normalized -> "Сервер отклонил подключение. Убедитесь, что HTTP/HTTPS сервис запущен и доступен."
        "TIMED_OUT" in normalized -> "Превышено время ожидания ответа от сервера."
        "CLEARTEXT" in normalized -> "HTTP-соединение заблокировано политикой сети."
        "INTERNET_DISCONNECTED" in normalized -> "Отсутствует подключение к интернету."
        rawDescription.isNotBlank() -> "Код ошибки: $rawDescription"
        else -> "Не удалось загрузить страницу Mini App."
    }
}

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
