package com.example.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ui.bot.InternalMiniAppTemplates
import com.example.ui.bot.TelegramVerifiedBadge
import com.example.ui.botapi.BotRegistry
import com.example.ui.botapi.CustomBot
import kotlinx.coroutines.delay

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebAppScreen(
    url: String,
    initData: String,
    botId: String = "",
    onSendData: (String) -> Unit = {},
    onOpenBotProfile: () -> Unit = {},
    onClose: () -> Unit = {}
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val isDark = isSystemInDarkTheme()

    val resolvedBot = remember(botId, url) {
        val candidateBotId = botId.ifBlank {
            if (InternalMiniAppTemplates.isInternalUrl(url)) {
                url.removePrefix("internal://").substringBefore("/")
            } else {
                ""
            }
        }
        BotRegistry.getBot(candidateBotId) as? CustomBot
    }
    val resolvedApp = remember(botId, url, resolvedBot) {
        InternalMiniAppTemplates.resolveWebAppByUrl(botId, url)
    }

    val appTitle = resolvedApp?.title?.takeIf { it.isNotBlank() }
        ?: resolvedBot?.menuButtonText?.takeIf { it.isNotBlank() }
        ?: resolvedBot?.name
        ?: "Mini App"
    val appHandle = resolvedBot?.id?.let { "@$it" } ?: "Mini App"
    val launchMode = resolvedApp?.launchMode
        ?: resolvedBot?.readExtendedConfig()?.mainAppMode
        ?: "FULLSIZE"

    val bgColor = parseHexColor(
        if (isDark) resolvedApp?.darkBgColorHex ?: "#141C26" else resolvedApp?.lightBgColorHex ?: "#FFFFFF",
        fallback = if (isDark) Color(0xFF141C26) else Color.White
    )
    val headerColor = parseHexColor(
        if (isDark) resolvedApp?.darkHeaderColorHex ?: "#18212D" else resolvedApp?.lightHeaderColorHex ?: "#F4F6F9",
        fallback = if (isDark) Color(0xFF18212D) else Color(0xFFF4F6F9)
    )
    val accentColor = parseHexColor(resolvedApp?.accentColorHex ?: "#2AABEE", fallback = Color(0xFF2AABEE))
    val headerContentColor = if (headerColor.luminance() < 0.5f) Color.White else Color(0xFF111827)

    var showSplash by remember(url) { mutableStateOf(true) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var showMenu by remember { mutableStateOf(false) }

    LaunchedEffect(url, reloadNonce) {
        showSplash = true
        delay(320L)
        showSplash = false
    }

    BackHandler(onBack = onClose)

    val containerFraction = when (launchMode.uppercase()) {
        "COMPACT" -> 0.78f
        "FULLSCREEN" -> 1.0f
        else -> 0.96f
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = if (launchMode == "FULLSCREEN") 1f else 0.52f))
            .clickable(enabled = launchMode != "FULLSCREEN") { onClose() },
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(containerFraction)
                .then(
                    if (launchMode == "FULLSCREEN") Modifier else Modifier.statusBarsPadding()
                )
                .clickable(enabled = false) {},
            shape = if (launchMode == "FULLSCREEN") RoundedCornerShape(0.dp) else RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            color = bgColor
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
            ) {
                if (launchMode != "FULLSCREEN") {
                    Surface(
                        color = headerColor,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Surface(
                                    onClick = onClose,
                                    shape = CircleShape,
                                    color = headerContentColor.copy(alpha = 0.08f),
                                    modifier = Modifier
                                        .size(34.dp)
                                        .testTag("webapp_close_button")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Filled.Close,
                                            contentDescription = "Закрыть Mini App",
                                            tint = headerContentColor,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = appTitle,
                                            color = headerContentColor,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 15.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (resolvedApp?.isInternal == true) {
                                            Spacer(Modifier.width(4.dp))
                                            TelegramVerifiedBadge(size = 14.dp)
                                        }
                                    }
                                    Text(
                                        text = if (resolvedApp?.isInternal == true) "$appHandle • Внутреннее Mini App" else appHandle,
                                        color = headerContentColor.copy(alpha = 0.65f),
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Box {
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = headerContentColor.copy(alpha = 0.08f)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = onClose,
                                            modifier = Modifier.size(34.dp)
                                        ) {
                                            Icon(
                                                Icons.Filled.KeyboardArrowDown,
                                                contentDescription = "Свернуть",
                                                tint = headerContentColor,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { showMenu = true },
                                            modifier = Modifier.size(34.dp)
                                        ) {
                                            Icon(
                                                Icons.Filled.MoreVert,
                                                contentDescription = "Меню Mini App",
                                                tint = headerContentColor,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                                DropdownMenu(
                                    expanded = showMenu,
                                    onDismissRequest = { showMenu = false }
                                ) {
                                    if (botId.isNotBlank()) {
                                        DropdownMenuItem(
                                            text = { Text("Профиль бота") },
                                            onClick = {
                                                showMenu = false
                                                onOpenBotProfile()
                                            }
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text("Обновить") },
                                        onClick = {
                                            showMenu = false
                                            reloadNonce++
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Копировать ссылку") },
                                        onClick = {
                                            showMenu = false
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
                            }
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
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
                                        botUsername = resolvedBot?.id ?: botId
                                    )
                            }
                            InternalMiniAppTemplates.isInternalUrl(url) -> {
                                InternalMiniAppTemplates.buildTemplateHtml(
                                    templateId = "custom_html",
                                    title = appTitle,
                                    subtitle = "Внутреннее Mini App • $appHandle",
                                    accentHex = "#2AABEE",
                                    ctaText = "Отправить",
                                    itemsRaw = "",
                                    botUsername = resolvedBot?.id ?: botId
                                )
                            }
                            else -> null
                        }
                    }

                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.cacheMode = WebSettings.LOAD_DEFAULT
                                settings.allowFileAccess = false
                                settings.allowContentAccess = false
                                addJavascriptInterface(
                                    KuoteXWebAppBridge(
                                        context = ctx,
                                        onClose = onClose,
                                        onSendData = { payload ->
                                            onSendData(payload)
                                        }
                                    ),
                                    "Android"
                                )
                                webViewClient = object : WebViewClient() {
                                    override fun onPageFinished(view: WebView?, finishedUrl: String?) {
                                        super.onPageFinished(view, finishedUrl)
                                        val escapedInitData = org.json.JSONObject.quote(initData)
                                        val jsBridge = """
                                            window.KuoteX = {
                                                WebApp: {
                                                    initData: $escapedInitData,
                                                    isExpanded: true,
                                                    close: function() { Android.closeWebApp(); },
                                                    expand: function() {},
                                                    sendData: function(data) { Android.sendData(String(data)); },
                                                    showAlert: function(msg) { Android.showAlert(String(msg)); },
                                                    openLink: function(u) { Android.openLink(u); },
                                                    openInvoice: function(u) { Android.openInvoice(u); },
                                                    HapticFeedback: { impactOccurred: function() {}, notificationOccurred: function() {}, selectionChanged: function() {} },
                                                    MainButton: { show: function(){}, hide: function(){}, setText: function(){} },
                                                    BackButton: { show: function(){}, hide: function(){} },
                                                    themeParams: {
                                                        bg_color: ${org.json.JSONObject.quote(if (isDark) "#141c26" else "#ffffff")},
                                                        text_color: ${org.json.JSONObject.quote(if (isDark) "#f3f6fa" else "#000000")},
                                                        hint_color: '#8ea1b8',
                                                        link_color: '#2aabee',
                                                        button_color: '#2aabee',
                                                        button_text_color: '#ffffff'
                                                    }
                                                }
                                            };
                                            window.Telegram = window.KuoteX;
                                        """.trimIndent()
                                        evaluateJavascript(jsBridge, null)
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
                            if (internalHtml != null) {
                                if (webView.tag != reloadNonce to internalHtml.hashCode()) {
                                    webView.tag = reloadNonce to internalHtml.hashCode()
                                    webView.loadDataWithBaseURL("https://kuotex.local/", internalHtml, "text/html", "UTF-8", null)
                                }
                            } else if (webView.tag != reloadNonce to url) {
                                webView.tag = reloadNonce to url
                                webView.loadUrl(url)
                            }
                        }
                    )

                    if (launchMode == "FULLSCREEN") {
                        Surface(
                            onClick = onClose,
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.55f),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .statusBarsPadding()
                                .padding(12.dp)
                                .size(38.dp)
                                .testTag("webapp_fullscreen_close_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Filled.Close, contentDescription = "Закрыть", tint = Color.White, modifier = Modifier.size(20.dp))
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
            }
        }
    }
}

private fun splashIconForId(id: String) = when (id) {
    "rocket" -> Icons.Filled.RocketLaunch
    "bolt" -> Icons.Filled.Bolt
    "shop" -> Icons.Filled.ShoppingBag
    "game" -> Icons.Filled.SportsEsports
    "code" -> Icons.Filled.Code
    else -> Icons.Filled.AutoAwesome
}

private fun parseHexColor(hex: String, fallback: Color): Color {
    return runCatching {
        Color(android.graphics.Color.parseColor(hex.trim()))
    }.getOrDefault(fallback)
}

private class KuoteXWebAppBridge(
    private val context: Context,
    private val onClose: () -> Unit,
    private val onSendData: (String) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun closeWebApp() {
        mainHandler.post(onClose)
    }

    @JavascriptInterface
    fun sendData(data: String) {
        mainHandler.post {
            onSendData(data)
            Toast.makeText(context, "Данные отправлены боту", Toast.LENGTH_SHORT).show()
        }
    }

    @JavascriptInterface
    fun showAlert(message: String) {
        mainHandler.post {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    @JavascriptInterface
    fun openLink(url: String) {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return
        if (uri.scheme !in setOf("https", "http")) return
        mainHandler.post {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
        }
    }

    @JavascriptInterface
    fun openInvoice(url: String) {
        openLink(url)
    }
}
