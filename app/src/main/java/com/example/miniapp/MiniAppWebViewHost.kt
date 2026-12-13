package com.example.miniapp

import android.annotation.SuppressLint
import android.content.Context
import android.os.Message
import android.view.View
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast

/** Owns the opener and at most one script-created window in the same WebView cookie store. */
internal class MiniAppWebViewHost(context: Context) : FrameLayout(context) {
    val main = createWebView().also { addView(it) }
    private var popup: WebView? = null
    val current: WebView get() = popup?.takeIf { it.visibility == View.VISIBLE } ?: main
    var onPopupVisibilityChanged: (Boolean) -> Unit = {}

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView() = WebView(context).apply {
        isFocusableInTouchMode = true
        isHorizontalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            useWideViewPort = true
            loadWithOverviewMode = true
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(true)
            allowFileAccess = false
            allowContentAccess = false
        }
    }

    private val expireBlankPopup = Runnable {
        if (popup?.visibility == View.INVISIBLE) closePopup()
    }

    fun openPopup(message: Message?, userGesture: Boolean, navigation: MiniAppNavigation): Boolean {
        val transport = message?.obj as? WebView.WebViewTransport ?: return false
        if (!userGesture || message.target == null || popup?.visibility == View.VISIBLE) return false
        closePopup()
        val child = createWebView()
        popup = child
        child.visibility = View.INVISIBLE
        child.webChromeClient = object : WebChromeClient() {
            override fun onCloseWindow(window: WebView) {
                if (window === popup) closePopup()
            }
        }
        child.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (view !== popup) return true
                return navigation.shouldOverride(view, request, fromPopup = true)
            }

            override fun onPageCommitVisible(view: WebView, url: String?) {
                if (view !== popup || !isWebPage(url)) return
                removeCallbacks(expireBlankPopup)
                child.visibility = View.VISIBLE
                child.requestFocus()
                onPopupVisibilityChanged(true)
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (view !== popup || !request.isForMainFrame || error.description.contains("ERR_ABORTED")) return
                closePopup()
                Toast.makeText(context, "Не удалось открыть страницу", Toast.LENGTH_SHORT).show()
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                if (view === popup) closePopup()
                return true
            }
        }
        // Keep Chromium's real opener relationship for postMessage, form POST and window.close().
        // The child has no bot SDK or native bridge and covers the opener only after a commit.
        addView(child)
        postDelayed(expireBlankPopup, 30_000L)
        transport.webView = child
        message.sendToTarget()
        return true
    }

    fun closePopup() {
        val child = popup ?: return
        popup = null
        removeCallbacks(expireBlankPopup)
        removeView(child)
        child.destroy()
        onPopupVisibilityChanged(false)
    }

    fun release() {
        closePopup()
        removeView(main)
        main.destroy()
    }
}
