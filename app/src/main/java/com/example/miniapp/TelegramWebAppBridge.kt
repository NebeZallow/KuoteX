package com.example.miniapp

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebMessage
import android.webkit.WebMessagePort
import android.webkit.WebView
import android.widget.Toast
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject

/**
 * Coordinates two-way communication between the WebView (Telegram.WebView.postEvent / receiveEvent)
 * and the native KuoteX Compose Mini App container.
 */
@Stable
class MiniAppRuntimeController(
    private val context: Context,
    private val storage: MiniAppStorageManager,
    initialLaunchMode: MiniAppLaunchMode,
    val defaultTheme: MiniAppThemeParams,
    private val onClose: () -> Unit,
    private val onSendData: (String) -> Unit,
    private val onOpenTelegramLink: (String) -> Unit,
    private val onSwitchInlineQuery: (String) -> Unit,
    private val onRequestLocationPermission: () -> Unit,
    allowedPageUrl: String,
    sameOriginRestriction: Boolean = true,
    private val onValidateOidcRequest: ((MiniAppOidcAuthRequest) -> Boolean)? = null,
    private val onIssueOidcToken: ((MiniAppOidcAuthRequest) -> JSONObject?)? = null,
    private val gameContext: MiniAppGameContext? = null,
    private val onGameScore: (MiniAppGameContext, Int) -> Unit = { _, _ -> }
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    var webView: WebView? = null
    val allowedOrigins: List<String>? = buildAllowedOrigins(allowedPageUrl, sameOriginRestriction, gameContext)
    val sdkOrigin: String? = allowedOrigins?.firstOrNull()
    private var hasScopedBridge = false
    private var hasDocumentStartScript = false
    private var replyProxy: JavaScriptReplyProxy? = null
    private var fallbackPort: WebMessagePort? = null
    private var navigationVersion = 0

    var launchMode by mutableStateOf(initialLaunchMode)
    var isClosingConfirmationEnabled by mutableStateOf(false)
    var isVerticalSwipesEnabled by mutableStateOf(true)
    var isOrientationLocked by mutableStateOf(false)
    var isReady by mutableStateOf(false)

    var headerColorHex by mutableStateOf(defaultTheme.headerBgColor)
    var backgroundColorHex by mutableStateOf(defaultTheme.bgColor)
    var bottomBarColorHex by mutableStateOf(defaultTheme.bottomBarBgColor)

    var mainButton by mutableStateOf(MiniAppBottomButtonState(type = "main"))
    var secondaryButton by mutableStateOf(MiniAppBottomButtonState(type = "secondary"))
    var backButtonVisible by mutableStateOf(false)
    var settingsButtonVisible by mutableStateOf(false)

    var activePopup by mutableStateOf<MiniAppPopupRequest?>(null)
    var activeQrScan by mutableStateOf<MiniAppQrScanRequest?>(null)
    var activePermissionPrompt by mutableStateOf<MiniAppPermissionPrompt?>(null)
    var activeOidcRequest by mutableStateOf<MiniAppOidcAuthRequest?>(null)
    var activeDownloadRequest by mutableStateOf<MiniAppDownloadRequest?>(null)
    var showCloseConfirmDialog by mutableStateOf(false)
    var showGameScoreShareConfirmation by mutableStateOf(false)
        private set

    private var latestSafeArea = MiniAppSafeAreaInset()
    private var latestContentSafeArea = MiniAppSafeAreaInset()
    private var latestViewportHeightPx = 640
    private var latestIsDark = true

    val hardware = MiniAppHardwareBridge(
        context = context,
        storage = storage,
        dispatchEvent = { type, payload -> dispatchEventToJs(type, payload) }
    )

    fun attachToWebView(view: WebView, protectedSdkScript: String, initBundle: MiniAppInitBundle) {
        webView = view
        hasScopedBridge = false
        hasDocumentStartScript = false
        runCatching { view.removeJavascriptInterface("Android") }
        runCatching { view.removeJavascriptInterface("TelegramWebviewProxy") }
        view.addJavascriptInterface(createJsInterface(), "Android")
        view.addJavascriptInterface(createTelegramProxyInterface(), "TelegramWebviewProxy")

        val originRules = allowedOrigins?.toSet()?.takeIf { it.isNotEmpty() } ?: setOf("*")
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            val initMessage = initBundle.toBridgeMessage(gameContext)
            val attached = runCatching {
                WebViewCompat.addWebMessageListener(view, "KuoteXNative", originRules) { sender, message, sourceOrigin, isMainFrame, reply ->
                    if (sender !== webView || !isMainFrame || !isOriginAllowed(sourceOrigin.toString()) ||
                        message.type != WebMessageCompat.TYPE_STRING
                    ) {
                        return@addWebMessageListener
                    }
                    if (message.data == BRIDGE_READY) {
                        replyProxy = reply
                        reply.postMessage(initMessage)
                    } else {
                        handleBridgeMessage(message.data)
                    }
                }
            }.isSuccess
            hasScopedBridge = attached
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            hasDocumentStartScript = runCatching {
                WebViewCompat.addDocumentStartJavaScript(view, protectedSdkScript, originRules)
            }.isSuccess
        }
    }

    fun onNavigationStarted(view: WebView) {
        if (webView !== view) return
        navigationVersion++
        replyProxy = null
        // A scoped reply proxy stays bound to the document that created it. A new
        // document's handshake replaces it without depending on callback order.
        closeFallbackPort()
        showGameScoreShareConfirmation = false
    }

    fun injectSdk(
        view: WebView,
        pageUrl: String?,
        protectedSdkScript: String,
        publicSdkScript: String,
        initBundle: MiniAppInitBundle
    ) {
        if (view !== webView) return
        val candidateUrl = pageUrl ?: view.url
        val allowedForOrigin = isOriginAllowed(candidateUrl)
        val scriptToInject = if (allowedForOrigin) protectedSdkScript else publicSdkScript

        val currentNavigation = navigationVersion
        view.evaluateJavascript(scriptToInject) {
            if (!allowedForOrigin) return@evaluateJavascript
            val targetOrigin = webOrigin(view.url ?: candidateUrl)
            // WebMessage targets the current main frame using WebView's actual origin.
            if (targetOrigin == null || hasScopedBridge || fallbackPort != null || view !== webView ||
                currentNavigation != navigationVersion || !isOriginAllowed(targetOrigin)
            ) {
                return@evaluateJavascript
            }
            runCatching {
                val (localPort, pagePort) = view.createWebMessageChannel()
                fallbackPort = localPort
                localPort.setWebMessageCallback(object : WebMessagePort.WebMessageCallback() {
                    override fun onMessage(port: WebMessagePort?, message: WebMessage?) {
                        if (port === fallbackPort && webView === view && isOriginAllowed(view.url)) {
                            handleBridgeMessage(message?.data)
                        }
                    }
                })
                view.postWebMessage(WebMessage(initBundle.toBridgeMessage(gameContext), arrayOf(pagePort)), Uri.parse(targetOrigin))
            }
        }
    }

    fun detachFromWebView() {
        replyProxy = null
        closeFallbackPort()
        webView = null
    }

    fun resolveGameScoreSharing(confirmed: Boolean, share: (MiniAppGameContext) -> Unit) {
        if (!showGameScoreShareConfirmation) return
        showGameScoreShareConfirmation = false
        val game = gameContext ?: return
        val result = if (confirmed && isOnGameOrigin()) {
            share(game)
            "share_started"
        } else {
            "cancelled"
        }
        dispatchEventToJs("share_score", JSONObject().put("status", result))
    }

    fun requestGameScoreSharing() {
        if (gameContext != null && isOnGameOrigin()) showGameScoreShareConfirmation = true
    }

    private fun isOnGameOrigin(): Boolean = allowedOrigins != null && isOriginAllowed(webView?.url)

    fun isOriginAllowed(urlOrOrigin: String?): Boolean {
        val origins = allowedOrigins ?: return true
        val resolved = webOrigin(urlOrOrigin) ?: return false
        return resolved in origins
    }

    private fun isEventAllowedForCurrentPage(eventType: String): Boolean {
        if (isOriginAllowed(webView?.url)) return true
        return eventType in SAFE_UI_ONLY_EVENTS
    }

    private fun closeFallbackPort() {
        fallbackPort?.close()
        fallbackPort = null
    }

    fun dispatchEventToJs(eventType: String, payload: JSONObject = JSONObject()) {
        mainHandler.post {
            val view = webView ?: return@post
            if (!isOriginAllowed(view.url)) return@post
            val message = JSONObject().put("type", "event").put("eventType", eventType).put("payload", payload).toString()
            val activeReply = replyProxy
            if (activeReply != null) {
                activeReply.postMessage(message)
                return@post
            }
            val activePort = fallbackPort
            if (activePort != null) {
                activePort.postMessage(WebMessage(message))
                return@post
            }
            val js = "window.Telegram && window.Telegram.WebView && window.Telegram.WebView.receiveEvent(" +
                "${JSONObject.quote(eventType)}, ${payload});"
            view.evaluateJavascript(js, null)
        }
    }

    fun requestCloseAttempt() {
        if (isClosingConfirmationEnabled) {
            showCloseConfirmDialog = true
        } else {
            onClose()
        }
    }

    fun handleHardwareBack(): Boolean {
        return if (backButtonVisible) {
            dispatchEventToJs("backButtonClicked")
            true
        } else {
            requestCloseAttempt()
            true
        }
    }

    fun updateThemeMode(isDark: Boolean) {
        latestIsDark = isDark
    }

    fun emitThemeChanged(isDark: Boolean = latestIsDark) {
        latestIsDark = isDark
        dispatchEventToJs(
            "themeChanged",
            JSONObject()
                .put("color_scheme", if (isDark) "dark" else "light")
                .put("theme_params", defaultTheme.toJson())
        )
    }

    fun emitViewportChanged(heightPx: Int, isStable: Boolean = true) {
        latestViewportHeightPx = heightPx
        dispatchEventToJs(
            "viewportChanged",
            JSONObject().apply {
                put("height", heightPx)
                put("is_state_stable", isStable)
                put("is_expanded", launchMode != MiniAppLaunchMode.COMPACT)
            }
        )
    }

    fun emitSafeAreas(safe: MiniAppSafeAreaInset, contentSafe: MiniAppSafeAreaInset) {
        latestSafeArea = safe
        latestContentSafeArea = contentSafe
        dispatchEventToJs("safeAreaChanged", safe.toJson())
        dispatchEventToJs("contentSafeAreaChanged", contentSafe.toJson())
    }

    fun onPopupButtonClicked(buttonId: String?) {
        activePopup = null
        dispatchEventToJs(
            "popupClosed",
            JSONObject().apply {
                if (buttonId != null) put("button_id", buttonId)
            }
        )
    }

    fun onQrScanned(text: String) {
        dispatchEventToJs("qrTextReceived", JSONObject().put("data", text))
    }

    fun onQrClosed() {
        activeQrScan = null
        dispatchEventToJs("scanQrPopupClosed", JSONObject())
    }

    fun onPermissionResolved(type: MiniAppPermissionType, granted: Boolean, userPhone: String? = null) {
        activePermissionPrompt = null
        when (type) {
            MiniAppPermissionType.WRITE_ACCESS -> {
                dispatchEventToJs("writeAccessRequested", JSONObject().put("status", if (granted) "allowed" else "cancelled"))
            }
            MiniAppPermissionType.CONTACT -> {
                val payload = JSONObject().put("status", if (granted) "sent" else "cancelled")
                if (granted && !userPhone.isNullOrBlank()) payload.put("phone", userPhone)
                dispatchEventToJs("contactRequested", payload)
            }
            MiniAppPermissionType.EMOJI_STATUS -> {
                dispatchEventToJs("emojiStatusAccessRequested", JSONObject().put("status", if (granted) "allowed" else "cancelled"))
            }
            MiniAppPermissionType.OIDC_AUTH -> {
                val oidcReq = activeOidcRequest
                activeOidcRequest = null
                if (oidcReq != null) {
                    if (granted) {
                        val issued = onIssueOidcToken?.invoke(oidcReq)
                        if (issued != null) {
                            dispatchEventToJs("oidcAuthCompleted", issued)
                        } else {
                            dispatchEventToJs(
                                "oidcAuthCompleted",
                                JSONObject()
                                    .put("req_id", oidcReq.reqId)
                                    .put("ok", false)
                                    .put("error", "oidc_not_configured")
                            )
                        }
                    } else {
                        dispatchEventToJs(
                            "oidcAuthCompleted",
                            JSONObject()
                                .put("req_id", oidcReq.reqId)
                                .put("ok", false)
                                .put("error", "access_denied")
                        )
                    }
                }
            }
        }
    }

    fun onLocationPermissionResult(granted: Boolean) {
        hardware.emitLocationManagerStatus()
        if (granted) {
            hardware.emitCurrentLocation()
        } else {
            dispatchEventToJs("locationRequested", JSONObject().put("available", false))
        }
    }

    fun onDownloadResolved(accepted: Boolean) {
        val req = activeDownloadRequest
        activeDownloadRequest = null
        if (accepted && req != null) {
            val uri = runCatching { Uri.parse(req.url) }.getOrNull()
            if (uri != null && uri.scheme in setOf("https", "http")) {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
            }
        }
        dispatchEventToJs("fileDownloadRequested", JSONObject().put("status", if (accepted) "downloading" else "cancelled"))
    }

    fun resolveColor(raw: String?, fallback: Color): Color {
        if (raw.isNullOrBlank()) return fallback
        return runCatching { Color(android.graphics.Color.parseColor(raw.trim())) }.getOrDefault(fallback)
    }

    private fun createTelegramProxyInterface(): Any = object {
        @JavascriptInterface
        fun postEvent(eventType: String, eventData: String?) {
            val json = eventData?.takeIf { it.isNotBlank() }?.let {
                runCatching { JSONObject(it) }.getOrNull()
            } ?: JSONObject()
            mainHandler.post {
                if (isEventAllowedForCurrentPage(eventType)) {
                    handlePostEvent(eventType, json)
                }
            }
        }
    }

    private fun createJsInterface(): Any = object {
        @JavascriptInterface
        fun postEvent(eventType: String, payloadJson: String) {
            val json = runCatching { JSONObject(payloadJson) }.getOrElse { JSONObject() }
            mainHandler.post {
                if (isEventAllowedForCurrentPage(eventType)) {
                    handlePostEvent(eventType, json)
                }
            }
        }

        @JavascriptInterface
        fun closeWebApp() {
            mainHandler.post { onClose() }
        }

        @JavascriptInterface
        fun sendData(data: String) {
            mainHandler.post {
                if (!isOriginAllowed(webView?.url)) return@post
                onSendData(data)
                Toast.makeText(context, "Данные отправлены боту", Toast.LENGTH_SHORT).show()
            }
        }

        @JavascriptInterface
        fun showAlert(message: String) {
            mainHandler.post {
                activePopup = MiniAppPopupRequest(
                    title = null,
                    message = message,
                    buttons = listOf(MiniAppPopupButton("ok", "ok", "OK"))
                )
            }
        }

        @JavascriptInterface
        fun openLink(url: String) {
            mainHandler.post { openExternalUrl(url) }
        }

        @JavascriptInterface
        fun openInvoice(url: String) {
            mainHandler.post { openExternalUrl(url) }
        }
    }

    private fun handleBridgeMessage(message: String?) {
        val packet = message?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return
        val eventType = packet.optString("eventType")
        val payload = packet.optJSONObject("payload") ?: JSONObject()
        handlePostEvent(eventType, payload)
    }

    private fun handlePostEvent(eventType: String, data: JSONObject) {
        when (eventType) {
            "share_score" -> requestGameScoreSharing()
            "set_game_score" -> {
                val game = gameContext ?: return
                if (!isOnGameOrigin()) return
                val score = (data.opt("score") as? Number)?.toDouble() ?: return
                if (score in 0.0..Int.MAX_VALUE.toDouble() && score.toInt().toDouble() == score) {
                    onGameScore(game, score.toInt())
                }
            }
            "web_app_ready", "iframe_ready" -> isReady = true
            "web_app_request_theme" -> emitThemeChanged()
            "web_app_request_viewport" -> emitViewportChanged(latestViewportHeightPx, isStable = true)
            "web_app_request_safe_area" -> dispatchEventToJs("safeAreaChanged", latestSafeArea.toJson())
            "web_app_request_content_safe_area" -> dispatchEventToJs("contentSafeAreaChanged", latestContentSafeArea.toJson())
            "web_app_expand" -> {
                if (launchMode == MiniAppLaunchMode.COMPACT) {
                    launchMode = MiniAppLaunchMode.FULLSIZE
                } else {
                    emitViewportChanged(latestViewportHeightPx, isStable = true)
                }
            }
            "web_app_close" -> onClose()
            "web_app_request_fullscreen" -> {
                launchMode = MiniAppLaunchMode.FULLSCREEN
                dispatchEventToJs("fullscreenChanged", JSONObject().put("is_fullscreen", true))
            }
            "web_app_exit_fullscreen" -> {
                launchMode = MiniAppLaunchMode.FULLSIZE
                dispatchEventToJs("fullscreenChanged", JSONObject().put("is_fullscreen", false))
            }
            "web_app_toggle_orientation_lock" -> {
                isOrientationLocked = data.optBoolean("locked", false)
            }
            "web_app_setup_closing_behavior" -> {
                isClosingConfirmationEnabled = data.optBoolean("need_confirmation", false)
            }
            "web_app_setup_swipe_behavior" -> {
                isVerticalSwipesEnabled = data.optBoolean("allow_vertical_swipe", true)
            }
            "web_app_set_header_color" -> {
                resolveThemeColorInput(data)?.let { headerColorHex = it }
            }
            "web_app_set_background_color" -> {
                resolveThemeColorInput(data)?.let { backgroundColorHex = it }
            }
            "web_app_set_bottom_bar_color" -> {
                resolveThemeColorInput(data)?.let { bottomBarColorHex = it }
            }
            "web_app_setup_main_button" -> {
                val newText = if (data.has("text") && !data.isNull("text")) data.optString("text", mainButton.text) else mainButton.text
                val newColor = if (data.has("color") && !data.isNull("color")) {
                    data.optString("color").takeIf { MiniAppThemeParams.isValidHex(it) }
                } else {
                    mainButton.colorHex
                }
                val newTextColor = if (data.has("text_color") && !data.isNull("text_color")) {
                    data.optString("text_color").takeIf { MiniAppThemeParams.isValidHex(it) }
                } else {
                    mainButton.textColorHex
                }
                mainButton = mainButton.copy(
                    isVisible = data.optBoolean("is_visible", mainButton.isVisible),
                    isActive = data.optBoolean("is_active", mainButton.isActive),
                    isProgressVisible = data.optBoolean("is_progress_visible", mainButton.isProgressVisible),
                    text = newText,
                    colorHex = newColor,
                    textColorHex = newTextColor,
                    hasShineEffect = data.optBoolean("has_shine_effect", mainButton.hasShineEffect)
                )
            }
            "web_app_setup_secondary_button" -> {
                val newText = if (data.has("text") && !data.isNull("text")) data.optString("text", secondaryButton.text) else secondaryButton.text
                val newColor = if (data.has("color") && !data.isNull("color")) {
                    data.optString("color").takeIf { MiniAppThemeParams.isValidHex(it) }
                } else {
                    secondaryButton.colorHex
                }
                val newTextColor = if (data.has("text_color") && !data.isNull("text_color")) {
                    data.optString("text_color").takeIf { MiniAppThemeParams.isValidHex(it) }
                } else {
                    secondaryButton.textColorHex
                }
                val newPosition = if (data.has("position") && !data.isNull("position")) data.optString("position", secondaryButton.position) else secondaryButton.position
                secondaryButton = secondaryButton.copy(
                    isVisible = data.optBoolean("is_visible", secondaryButton.isVisible),
                    isActive = data.optBoolean("is_active", secondaryButton.isActive),
                    isProgressVisible = data.optBoolean("is_progress_visible", secondaryButton.isProgressVisible),
                    text = newText,
                    colorHex = newColor,
                    textColorHex = newTextColor,
                    hasShineEffect = data.optBoolean("has_shine_effect", secondaryButton.hasShineEffect),
                    position = newPosition
                )
            }
            "web_app_setup_back_button" -> {
                backButtonVisible = data.optBoolean("is_visible", false)
            }
            "web_app_setup_settings_button" -> {
                settingsButtonVisible = data.optBoolean("is_visible", false)
            }
            "web_app_trigger_haptic_feedback" -> {
                when (data.optString("type")) {
                    "impact" -> hardware.triggerImpactHaptic(data.optString("impact_style", "medium"))
                    "notification" -> hardware.triggerNotificationHaptic(data.optString("notification_type", "success"))
                    "selection_change" -> hardware.triggerSelectionHaptic()
                }
            }
            "web_app_data_send" -> {
                val payload = data.optString("data")
                if (payload.isNotEmpty()) {
                    onSendData(payload)
                    Toast.makeText(context, "Данные отправлены боту", Toast.LENGTH_SHORT).show()
                }
            }
            "web_app_switch_inline_query" -> {
                val query = data.optString("query")
                onSwitchInlineQuery(query)
                onClose()
            }
            "web_app_open_link" -> openExternalUrl(data.optString("url"))
            "web_app_open_tg_link" -> {
                val pathFull = data.optString("path_full")
                if (pathFull.isNotBlank()) {
                    onOpenTelegramLink(pathFull)
                }
            }
            "web_app_open_invoice" -> {
                val invoiceUrl = data.optString("url")
                openExternalUrl(invoiceUrl)
                dispatchEventToJs("invoiceClosed", JSONObject().put("url", invoiceUrl).put("status", "pending"))
            }
            "web_app_open_popup" -> {
                val title = data.optString("title").takeIf { it.isNotBlank() }
                val message = data.optString("message")
                val btnsArr = data.optJSONArray("buttons") ?: JSONArray()
                val buttons = (0 until btnsArr.length()).mapNotNull { idx ->
                    val b = btnsArr.optJSONObject(idx) ?: return@mapNotNull null
                    val bType = b.optString("type", "default")
                    val bId = b.optString("id").ifBlank { bType }
                    val bText = b.optString("text").ifBlank {
                        when (bType) {
                            "ok" -> "OK"
                            "close" -> "Закрыть"
                            "cancel" -> "Отмена"
                            "destructive" -> "Удалить"
                            else -> "OK"
                        }
                    }
                    MiniAppPopupButton(id = bId, type = bType, text = bText)
                }.ifEmpty { listOf(MiniAppPopupButton("ok", "ok", "OK")) }
                activePopup = MiniAppPopupRequest(title = title, message = message, buttons = buttons)
            }
            "web_app_open_scan_qr_popup" -> {
                activeQrScan = MiniAppQrScanRequest(text = data.optString("text").takeIf { it.isNotBlank() })
            }
            "web_app_close_scan_qr_popup" -> activeQrScan = null
            "web_app_read_text_from_clipboard" -> {
                val reqId = data.optString("req_id")
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                val clipText = cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                dispatchEventToJs("clipboardTextReceived", JSONObject().put("req_id", reqId).put("data", clipText))
            }
            "web_app_request_write_access" -> {
                activePermissionPrompt = MiniAppPermissionPrompt(
                    type = MiniAppPermissionType.WRITE_ACCESS,
                    title = "Разрешить сообщения",
                    message = "Этот Mini App запрашивает разрешение отправлять вам сообщения от имени бота."
                )
            }
            "web_app_request_phone" -> {
                activePermissionPrompt = MiniAppPermissionPrompt(
                    type = MiniAppPermissionType.CONTACT,
                    title = "Поделиться контактом",
                    message = "Mini App запрашивает ваш номер телефона для продолжения."
                )
            }
            "web_app_request_emoji_status_access" -> {
                activePermissionPrompt = MiniAppPermissionPrompt(
                    type = MiniAppPermissionType.EMOJI_STATUS,
                    title = "Доступ к эмодзи-статусу",
                    message = "Разрешить этому Mini App изменять ваш эмодзи-статус?"
                )
            }
            "web_app_set_emoji_status" -> {
                dispatchEventToJs("emojiStatusSet", JSONObject())
                Toast.makeText(context, "Эмодзи-статус обновлён", Toast.LENGTH_SHORT).show()
            }
            "web_app_request_file_download" -> {
                val url = data.optString("url")
                val fileName = data.optString("file_name").ifBlank { "download" }
                activeDownloadRequest = MiniAppDownloadRequest(url = url, fileName = fileName)
            }
            "web_app_add_to_home_screen" -> {
                storage.markAddedToHomeScreen()
                dispatchEventToJs("homeScreenAdded", JSONObject())
                Toast.makeText(context, "Mini App добавлено на главный экран", Toast.LENGTH_SHORT).show()
            }
            "web_app_check_home_screen" -> {
                dispatchEventToJs("homeScreenChecked", JSONObject().put("status", storage.checkHomeScreenStatus()))
            }
            "web_app_invoke_custom_method" -> handleStorageMethod(data)
            "web_app_biometry_get_info" -> hardware.initBiometrics()
            "web_app_biometry_request_access" -> hardware.requestBiometricAccess(data.optString("reason"))
            "web_app_biometry_request_auth" -> hardware.authenticateBiometrics(data.optString("reason"))
            "web_app_biometry_update_token" -> hardware.updateBiometricToken(data.optString("token"))
            "web_app_start_accelerometer" -> hardware.startAccelerometer(data.optInt("refresh_rate", 1000))
            "web_app_stop_accelerometer" -> hardware.stopAccelerometer()
            "web_app_start_gyroscope" -> hardware.startGyroscope(data.optInt("refresh_rate", 1000))
            "web_app_stop_gyroscope" -> hardware.stopGyroscope()
            "web_app_start_device_orientation" -> hardware.startDeviceOrientation(
                data.optInt("refresh_rate", 1000),
                data.optBoolean("need_absolute", false)
            )
            "web_app_stop_device_orientation" -> hardware.stopDeviceOrientation()
            "web_app_check_location" -> hardware.emitLocationManagerStatus()
            "web_app_request_location" -> {
                if (hardware.isLocationPermissionGranted()) {
                    hardware.emitCurrentLocation()
                } else {
                    onRequestLocationPermission()
                }
            }
            "web_app_request_oidc_auth" -> {
                val req = MiniAppOidcAuthRequest(
                    reqId = data.optString("req_id"),
                    scope = data.optString("scope", "openid profile").ifBlank { "openid profile" },
                    nonce = data.optString("nonce"),
                    state = data.optString("state"),
                    redirectUri = data.optString("redirect_uri"),
                    pageOrigin = data.optString("origin").ifBlank { sdkOrigin.orEmpty() },
                    requestWriteAccess = data.optBoolean("request_access", false)
                )
                val allowed = onValidateOidcRequest?.invoke(req) ?: true
                if (!allowed) {
                    dispatchEventToJs(
                        "oidcAuthCompleted",
                        JSONObject()
                            .put("req_id", req.reqId)
                            .put("ok", false)
                            .put("error", "unauthorized_origin_or_redirect")
                    )
                } else {
                    activeOidcRequest = req
                    val originDisplay = req.pageOrigin.ifBlank { "kuotex.local" }
                    activePermissionPrompt = MiniAppPermissionPrompt(
                        type = MiniAppPermissionType.OIDC_AUTH,
                        title = "Войти через KuoteX",
                        message = "Mini App запрашивает OpenID Connect авторизацию (ID-токен) вашего аккаунта.",
                        summary = "Scope: ${req.scope}\nOrigin: $originDisplay"
                    )
                }
            }
        }
    }

    private fun handleStorageMethod(data: JSONObject) {
        val reqId = data.optString("req_id")
        val method = data.optString("method")
        val params = data.optJSONObject("params") ?: JSONObject()
        val response = JSONObject().put("req_id", reqId)

        when (method) {
            "saveStorageValue" -> {
                val (ok, err) = storage.cloudSetItem(params.optString("key"), params.optString("value"))
                if (err != null) response.put("error", err) else response.put("result", ok)
            }
            "getStorageValues" -> {
                val keys = MiniAppStorageManager.jsonArrayToStrings(params.optJSONArray("keys")?.toString() ?: "[]")
                val (map, err) = storage.cloudGetItems(keys)
                if (err != null) response.put("error", err) else response.put("result", MiniAppStorageManager.mapToJson(map))
            }
            "deleteStorageValues" -> {
                val keys = MiniAppStorageManager.jsonArrayToStrings(params.optJSONArray("keys")?.toString() ?: "[]")
                val (ok, err) = storage.cloudRemoveItems(keys)
                if (err != null) response.put("error", err) else response.put("result", ok)
            }
            "getStorageKeys" -> {
                response.put("result", JSONArray(storage.cloudGetKeys()))
            }
            "saveDeviceStorageValue" -> {
                val (ok, err) = storage.deviceSetItem(params.optString("key"), params.optString("value"))
                if (err != null) response.put("error", err) else response.put("result", ok)
            }
            "getDeviceStorageValue" -> {
                val v = storage.deviceGetItem(params.optString("key"))
                response.put("result", v ?: JSONObject.NULL)
            }
            "deleteDeviceStorageValue" -> {
                response.put("result", storage.deviceRemoveItem(params.optString("key")))
            }
            "clearDeviceStorage" -> {
                response.put("result", storage.deviceClear())
            }
            "saveSecureStorageValue" -> {
                val (ok, err) = storage.secureSetItem(params.optString("key"), params.optString("value"))
                if (err != null) response.put("error", err) else response.put("result", ok)
            }
            "getSecureStorageValue" -> {
                val (v, restored) = storage.secureGetItem(params.optString("key"))
                response.put("result", if (v != null) JSONObject().put("value", v).put("canRestore", restored) else JSONObject.NULL)
            }
            "restoreSecureStorageValue" -> {
                val (v, _) = storage.secureRestoreItem(params.optString("key"))
                response.put("result", v ?: JSONObject.NULL)
            }
            "deleteSecureStorageValue" -> {
                response.put("result", storage.secureRemoveItem(params.optString("key")))
            }
            "clearSecureStorage" -> {
                response.put("result", storage.secureClear())
            }
            else -> response.put("error", "UNSUPPORTED_METHOD")
        }
        dispatchEventToJs("customMethodInvoked", response)
    }

    private fun resolveThemeColorInput(data: JSONObject): String? {
        val rawColor = data.optString("color").trim()
        val rawKey = data.optString("color_key").trim()
        val candidate = rawColor.ifBlank { rawKey }
        return when (candidate) {
            "bg_color" -> defaultTheme.bgColor
            "secondary_bg_color" -> defaultTheme.secondaryBgColor
            "header_bg_color" -> defaultTheme.headerBgColor
            "bottom_bar_bg_color" -> defaultTheme.bottomBarBgColor
            else -> candidate.takeIf { MiniAppThemeParams.isValidHex(it) }
        }
    }

    private fun openExternalUrl(raw: String) {
        val uri = runCatching { Uri.parse(raw) }.getOrNull() ?: return
        if (uri.scheme !in setOf("https", "http")) return
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
    }

    private companion object {
        const val BRIDGE_READY = "kuotex_bridge_ready"
        val SAFE_UI_ONLY_EVENTS = setOf(
            "web_app_ready",
            "iframe_ready",
            "web_app_expand",
            "web_app_close",
            "web_app_request_fullscreen",
            "web_app_exit_fullscreen",
            "web_app_request_theme",
            "web_app_request_viewport",
            "web_app_request_safe_area",
            "web_app_request_content_safe_area",
            "web_app_set_header_color",
            "web_app_set_background_color",
            "web_app_set_bottom_bar_color",
            "web_app_setup_main_button",
            "web_app_setup_secondary_button",
            "web_app_setup_back_button",
            "web_app_setup_settings_button",
            "web_app_setup_closing_behavior",
            "web_app_setup_swipe_behavior",
            "web_app_toggle_orientation_lock",
            "web_app_trigger_haptic_feedback",
            "web_app_open_link",
            "web_app_open_tg_link"
        )

        fun buildAllowedOrigins(
            allowedPageUrl: String,
            sameOriginRestriction: Boolean,
            gameContext: MiniAppGameContext?
        ): List<String>? {
            if (!sameOriginRestriction && gameContext == null) return null
            val parsed = allowedPageUrl.toHttpUrlOrNull() ?: return null
            val host = parsed.host
            val formattedHost = if (':' in host) "[$host]" else host
            val defaultPort = if (parsed.isHttps) 443 else 80
            val portSuffix = if (parsed.port == defaultPort) "" else ":${parsed.port}"
            val result = linkedSetOf("${parsed.scheme}://$formattedHost$portSuffix")
            if (!parsed.isHttps) {
                val httpsDefaultSuffix = if (parsed.port == 80 || parsed.port == 443) "" else ":${parsed.port}"
                result.add("https://$formattedHost$httpsDefaultSuffix")
            }
            if (':' !in host && '.' in host && !Regex("^\\d{1,3}(\\.\\d{1,3}){3}$").matches(host)) {
                val altHost = if (host.startsWith("www.", ignoreCase = true)) {
                    host.substring(4)
                } else {
                    "www.$host"
                }
                result.add("${parsed.scheme}://$altHost$portSuffix")
                if (!parsed.isHttps) {
                    val httpsDefaultSuffix = if (parsed.port == 80 || parsed.port == 443) "" else ":${parsed.port}"
                    result.add("https://$altHost$httpsDefaultSuffix")
                }
            }
            return result.toList()
        }

        fun webOrigin(url: String?): String? = url?.toHttpUrlOrNull()?.let {
            val host = if (':' in it.host) "[${it.host}]" else it.host
            val defaultPort = if (it.isHttps) 443 else 80
            "${it.scheme}://$host" + if (it.port == defaultPort) "" else ":${it.port}"
        }

        fun MiniAppInitBundle.toBridgeMessage(game: MiniAppGameContext?): String = JSONObject()
            .put("type", "init")
            .put("initData", rawInitData)
            .put("initDataUnsafe", JSONObject(initDataUnsafeJson))
            .put("gameContext", game?.toJsJson())
            .toString()
    }
}
