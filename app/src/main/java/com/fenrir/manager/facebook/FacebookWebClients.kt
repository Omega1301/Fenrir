package com.fenrir.manager.facebook

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Message
import android.view.View
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Error metadata for main-frame load failures surfaced inside the Facebook WebView UI.
 */
data class FacebookPageError(
    val code: Int,
    val description: String,
    val failingUrl: String
)

/**
 * JavaScript-to-Kotlin bridge for the isolated Facebook Ad Shield.
 * Reports filtered client-side ad requests and handled ad-break overlays back to FENRIR.
 */
class FenrirShieldBridge(
    private val onBlockedEvent: (kind: String) -> Unit
) {
    @JavascriptInterface
    fun onBlocked(kind: String?) {
        val normalized = if (kind == "overlay") "overlay" else "request"
        onBlockedEvent(normalized)
    }
}

/**
 * Configures an Android WebView instance specifically for Facebook mobile web with:
 * - Persistent cookies (including third-party auth/CDN cookies)
 * - JavaScript + DOM storage + inline media playback
 * - Safe content access for file uploads without exposing raw file:// paths
 * - Normalized mobile Chrome-compatible User-Agent
 */
object FacebookWebViewConfigurator {
    fun configure(
        webView: WebView,
        backgroundColorArgb: Int,
        shieldBridge: FenrirShieldBridge
    ) {
        webView.setBackgroundColor(backgroundColorArgb)
        webView.isVerticalScrollBarEnabled = false
        webView.isHorizontalScrollBarEnabled = false
        webView.overScrollMode = View.OVER_SCROLL_NEVER

        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            cookieManager.setAcceptThirdPartyCookies(webView, true)
        }

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            @Suppress("DEPRECATION")
            databaseEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(true)
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            mediaPlaybackRequiresUserGesture = false
            allowContentAccess = true
            allowFileAccess = false
            @Suppress("DEPRECATION")
            allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION")
            allowUniversalAccessFromFileURLs = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                safeBrowsingEnabled = true
            }
            userAgentString = FacebookUrlPolicy.normalizeUserAgent(userAgentString.orEmpty())
        }

        webView.addJavascriptInterface(shieldBridge, "FenrirShieldBridge")
    }

    fun flushCookies() {
        runCatching { CookieManager.getInstance().flush() }
    }
}

/**
 * Strict in-app WebViewClient that keeps Facebook navigation inside FENRIR,
 * persists cookies on page transitions, applies experimental Video Ad Shield filtering,
 * and surfaces clean loading/error states.
 */
class FacebookWebViewClient(
    private val isAdShieldEnabled: () -> Boolean,
    private val onRequestBlocked: (reason: String) -> Unit,
    private val onNavigationChanged: (url: String, canGoBack: Boolean, canGoForward: Boolean) -> Unit,
    private val onLoadingChanged: (isLoading: Boolean) -> Unit,
    private val onPageError: (FacebookPageError?) -> Unit
) : WebViewClient() {

    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
        val raw = request?.url?.toString() ?: return false
        return handleNavigation(view, raw)
    }

    @Deprecated("Required for API 23 support")
    override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
        return handleNavigation(view, url)
    }

    private fun handleNavigation(view: WebView?, rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val lower = rawUrl.trim().lowercase()

        // Allow standard HTTP/HTTPS links inside this WebView (never open Chrome).
        if (lower.startsWith("https://")) {
            return false
        }
        if (lower.startsWith("http://")) {
            val upgraded = FacebookUrlPolicy.resolveInAppUrl(rawUrl)
            if (upgraded != null && upgraded != rawUrl) {
                view?.loadUrl(upgraded)
                return true
            }
            return false
        }
        if (lower == "about:blank" || lower.startsWith("blob:") || lower.startsWith("data:")) {
            return false
        }

        // Rewrite fb://, fb-messenger://, and intent:// back into Facebook mobile web inside FENRIR.
        val resolved = FacebookUrlPolicy.resolveInAppUrl(rawUrl)
        if (resolved != null && view != null) {
            view.loadUrl(resolved)
        }
        // Always return true so Android never launches Chrome or an external app.
        return true
    }

    override fun shouldInterceptRequest(
        view: WebView?,
        request: WebResourceRequest?
    ): WebResourceResponse? {
        val url = request?.url?.toString() ?: return null
        val decision = FacebookAdShield.evaluateRequest(url, isAdShieldEnabled())
        if (decision.shouldBlock) {
            onRequestBlocked(decision.reason)
            return FacebookAdShield.createEmptyResponse(decision)
        }
        return super.shouldInterceptRequest(view, request)
    }

    @Deprecated("Required for API 23 compatibility")
    override fun shouldInterceptRequest(view: WebView?, url: String?): WebResourceResponse? {
        val decision = FacebookAdShield.evaluateRequest(url, isAdShieldEnabled())
        if (decision.shouldBlock) {
            onRequestBlocked(decision.reason)
            return FacebookAdShield.createEmptyResponse(decision)
        }
        return super.shouldInterceptRequest(view, url)
    }

    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
        super.onPageStarted(view, url, favicon)
        onLoadingChanged(true)
        onPageError(null)
        if (view != null) {
            val currentUrl = url ?: view.url.orEmpty()
            onNavigationChanged(currentUrl, view.canGoBack(), view.canGoForward())
            view.evaluateJavascript(FacebookAdShield.buildShieldScript(isAdShieldEnabled()), null)
        }
    }

    override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
        super.doUpdateVisitedHistory(view, url, isReload)
        if (view != null && !url.isNullOrBlank()) {
            onNavigationChanged(url, view.canGoBack(), view.canGoForward())
        }
    }

    override fun onPageFinished(view: WebView?, url: String?) {
        super.onPageFinished(view, url)
        onLoadingChanged(false)
        FacebookWebViewConfigurator.flushCookies()
        if (view != null) {
            val currentUrl = url ?: view.url.orEmpty()
            onNavigationChanged(currentUrl, view.canGoBack(), view.canGoForward())
            view.evaluateJavascript(FacebookAdShield.buildShieldScript(isAdShieldEnabled()), null)
        }
    }

    override fun onReceivedError(
        view: WebView?,
        request: WebResourceRequest?,
        error: WebResourceError?
    ) {
        super.onReceivedError(view, request, error)
        if (request?.isForMainFrame == true) {
            onLoadingChanged(false)
            val description = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                error?.description?.toString().orEmpty().ifBlank { "Unable to load Facebook." }
            } else {
                "Unable to load Facebook."
            }
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) error?.errorCode ?: -1 else -1
            onPageError(
                FacebookPageError(
                    code = code,
                    description = description,
                    failingUrl = request.url?.toString().orEmpty()
                )
            )
        }
    }

    override fun onReceivedSslError(
        view: WebView?,
        handler: SslErrorHandler?,
        error: SslError?
    ) {
        // Never bypass TLS errors. Cancel and present a clear error state.
        handler?.cancel()
        onLoadingChanged(false)
        onPageError(
            FacebookPageError(
                code = error?.primaryError ?: -1,
                description = "Secure connection verification failed (SSL error).",
                failingUrl = error?.url.orEmpty()
            )
        )
    }
}

/**
 * WebChromeClient supporting progress updates, fullscreen video playback, file uploads,
 * in-WebView popup routing (preventing Chrome escapes), and trusted media permissions.
 */
class FacebookWebChromeClient(
    private val onProgressChangedCallback: (Int) -> Unit,
    private val onShowFullscreen: (View, CustomViewCallback) -> Unit,
    private val onHideFullscreen: () -> Unit,
    private val onShowFileChooserCallback: (
        callback: ValueCallback<Array<Uri>>,
        intent: Intent,
        allowMultiple: Boolean
    ) -> Boolean,
    private val onPopupUrl: (String) -> Unit
) : WebChromeClient() {

    override fun onProgressChanged(view: WebView?, newProgress: Int) {
        super.onProgressChanged(view, newProgress)
        onProgressChangedCallback(newProgress.coerceIn(0, 100))
    }

    override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
        if (view != null && callback != null) {
            onShowFullscreen(view, callback)
        } else {
            super.onShowCustomView(view, callback)
        }
    }

    override fun onHideCustomView() {
        onHideFullscreen()
        super.onHideCustomView()
    }

    override fun onShowFileChooser(
        webView: WebView?,
        filePathCallback: ValueCallback<Array<Uri>>?,
        fileChooserParams: FileChooserParams?
    ): Boolean {
        if (filePathCallback == null) return false
        val allowMultiple = fileChooserParams?.mode == FileChooserParams.MODE_OPEN_MULTIPLE
        val acceptTypes = fileChooserParams?.acceptTypes
            ?.filter { it.isNotBlank() }
            .orEmpty()

        val pickerIntent = runCatching {
            fileChooserParams?.createIntent()
        }.getOrNull() ?: Intent(Intent.ACTION_GET_CONTENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }

        if (acceptTypes.size > 1) {
            pickerIntent.type = "*/*"
            pickerIntent.putExtra(Intent.EXTRA_MIME_TYPES, acceptTypes.toTypedArray())
        } else if (acceptTypes.size == 1 && pickerIntent.type.isNullOrBlank()) {
            pickerIntent.type = acceptTypes.first()
        }
        if (allowMultiple) {
            pickerIntent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }

        return onShowFileChooserCallback(filePathCallback, pickerIntent, allowMultiple)
    }

    override fun onCreateWindow(
        view: WebView?,
        isDialog: Boolean,
        isUserGesture: Boolean,
        resultMsg: Message?
    ): Boolean {
        val context = view?.context ?: return false
        val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false

        // Route popup windows / target="_blank" links back into the main FENRIR WebView
        // so Facebook auth dialogs or links never escape to Chrome.
        val tempWebView = WebView(context).apply {
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    popupView: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val target = request?.url?.toString()
                    if (!target.isNullOrBlank()) {
                        val resolved = FacebookUrlPolicy.resolveInAppUrl(target) ?: target
                        onPopupUrl(resolved)
                    }
                    popupView?.destroy()
                    return true
                }

                @Deprecated("Required for API 23 support")
                override fun shouldOverrideUrlLoading(popupView: WebView?, url: String?): Boolean {
                    if (!url.isNullOrBlank()) {
                        val resolved = FacebookUrlPolicy.resolveInAppUrl(url) ?: url
                        onPopupUrl(resolved)
                    }
                    popupView?.destroy()
                    return true
                }
            }
        }
        transport.webView = tempWebView
        resultMsg.sendToTarget()
        return true
    }

    override fun onPermissionRequest(request: PermissionRequest?) {
        val originHost = request?.origin?.host.orEmpty()
        if (request != null && FacebookUrlPolicy.isFacebookOrMetaHost(originHost)) {
            val allowed = request.resources.filter {
                it == PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID ||
                    it == PermissionRequest.RESOURCE_AUDIO_CAPTURE ||
                    it == PermissionRequest.RESOURCE_VIDEO_CAPTURE
            }.toTypedArray()
            if (allowed.isNotEmpty()) {
                request.grant(allowed)
                return
            }
        }
        request?.deny()
    }
}

/**
 * Lightweight connectivity monitor dedicated to the Facebook WebView module.
 */
class FacebookConnectivityObserver(context: Context) {
    private val connectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val _isOnline = MutableStateFlow(checkCurrentlyOnline())
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            _isOnline.value = true
        }

        override fun onLost(network: Network) {
            _isOnline.value = checkCurrentlyOnline()
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            _isOnline.value = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }
    }

    fun start() {
        _isOnline.value = checkCurrentlyOnline()
        runCatching {
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            connectivityManager.registerNetworkCallback(request, callback)
        }
    }

    fun stop() {
        runCatching { connectivityManager.unregisterNetworkCallback(callback) }
    }

    fun refresh(): Boolean {
        val online = checkCurrentlyOnline()
        _isOnline.value = online
        return online
    }

    private fun checkCurrentlyOnline(): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val active = connectivityManager.activeNetwork ?: return false
                val caps = connectivityManager.getNetworkCapabilities(active) ?: return false
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            } else {
                @Suppress("DEPRECATION")
                connectivityManager.activeNetworkInfo?.isConnected == true
            }
        }.getOrDefault(true)
    }
}
