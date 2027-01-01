package com.fenrir.manager.facebook

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebStorage
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.fenrir.manager.ui.components.FenrirWolfLogo
import com.fenrir.manager.ui.components.NordicCard
import com.fenrir.manager.ui.components.PrimaryRunicButton
import com.fenrir.manager.ui.components.RuneDivider
import com.fenrir.manager.ui.components.RunicProgressBar
import com.fenrir.manager.ui.components.SecondaryRunicButton
import com.fenrir.manager.ui.components.StatusPill
import com.fenrir.manager.ui.theme.FenrirThemeDefaults

/**
 * Isolated Facebook Mobile WebView module integrated seamlessly into FENRIR's Nordic UI.
 *
 * Features:
 * - Runs Facebook mobile web (`m.facebook.com`) entirely inside FENRIR (no external browser redirects)
 * - Persistent login sessions via CookieManager + DOM storage
 * - Quick switcher for Feed, Reels, Videos, Messenger, and Marketplace
 * - Experimental Video Ad Shield with live ON/OFF toggle and honest SSAI disclosure
 * - Fullscreen video support with immersive system bars
 * - Single & multi-file upload picker wired to WebChromeClient.onShowFileChooser
 * - Internal back navigation, loading bar, offline state, and error recovery
 */
@Composable
fun FacebookScreen(
    onExitModule: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val palette = FenrirThemeDefaults.palette

    val settingsStore = remember(context) { FacebookSettingsStore(context) }
    val connectivityObserver = remember(context) { FacebookConnectivityObserver(context) }
    val isOnline by connectivityObserver.isOnline.collectAsState()

    var adShieldEnabled by remember { mutableStateOf(settingsStore.isAdShieldEnabled()) }
    var blockedRequests by remember { mutableLongStateOf(settingsStore.getBlockedRequestsTotal()) }
    var blockedOverlays by remember { mutableLongStateOf(settingsStore.getBlockedOverlaysTotal()) }

    val initialUrl = remember { settingsStore.getLastVisitedUrl() }
    var currentUrl by remember { mutableStateOf(initialUrl) }
    var activeSection by remember { mutableStateOf(FacebookUrlPolicy.classifySection(initialUrl)) }
    var canGoBack by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(true) }
    var progress by remember { mutableIntStateOf(0) }
    var pageError by remember { mutableStateOf<FacebookPageError?>(null) }
    var offlineDismissed by remember { mutableStateOf(false) }

    var showMenu by remember { mutableStateOf(false) }
    var showShieldDialog by remember { mutableStateOf(false) }
    var showClearSessionDialog by remember { mutableStateOf(false) }

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var fullscreenView by remember { mutableStateOf<View?>(null) }
    var fullscreenCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }
    var savedOrientation by remember { mutableStateOf<Int?>(null) }

    var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    val currentAdShieldEnabled by rememberUpdatedState(adShieldEnabled)

    // File upload launcher supporting single & multi-select responses.
    val fileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val callback = pendingFileCallback
        pendingFileCallback = null
        if (callback == null) return@rememberLauncherForActivityResult

        val uris: Array<Uri>? = if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data
            val clipData: ClipData? = data?.clipData
            when {
                clipData != null && clipData.itemCount > 0 -> {
                    Array(clipData.itemCount) { i -> clipData.getItemAt(i).uri }
                }
                data?.data != null -> arrayOf(data.data!!)
                else -> null
            }
        } else {
            null
        }
        callback.onReceiveValue(uris)
    }

    fun exitFullscreen() {
        val cb = fullscreenCallback
        fullscreenCallback = null
        fullscreenView = null
        runCatching { cb?.onCustomViewHidden() }
        activity?.let { act ->
            val controller = WindowCompat.getInsetsController(act.window, act.window.decorView)
            controller.show(WindowInsetsCompat.Type.systemBars())
            savedOrientation?.let { prev ->
                act.requestedOrientation = prev
                savedOrientation = null
            }
        }
    }

    fun enterFullscreen(view: View, callback: WebChromeClient.CustomViewCallback) {
        if (fullscreenView != null) {
            runCatching { callback.onCustomViewHidden() }
            return
        }
        fullscreenView = view
        fullscreenCallback = callback
        activity?.let { act ->
            if (savedOrientation == null) {
                savedOrientation = act.requestedOrientation
            }
            act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR
            val controller = WindowCompat.getInsetsController(act.window, act.window.decorView)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    fun toggleAdShield(next: Boolean) {
        adShieldEnabled = next
        settingsStore.setAdShieldEnabled(next)
        webViewRef?.evaluateJavascript(FacebookAdShield.buildToggleScript(next), null)
        onShowMessage(
            if (next) "Video Ad Shield enabled (experimental)." else "Video Ad Shield turned OFF."
        )
    }

    fun navigateToSection(section: FacebookSection) {
        pageError = null
        offlineDismissed = false
        activeSection = section
        webViewRef?.loadUrl(section.url)
    }

    fun reloadPage() {
        pageError = null
        offlineDismissed = false
        connectivityObserver.refresh()
        val wv = webViewRef ?: return
        val target = wv.url?.takeIf { it.isNotBlank() } ?: currentUrl
        if (wv.url.isNullOrBlank()) {
            wv.loadUrl(target)
        } else {
            wv.reload()
        }
    }

    fun clearSession() {
        val wv = webViewRef
        runCatching {
            val cm = CookieManager.getInstance()
            cm.removeAllCookies(null)
            cm.flush()
            WebStorage.getInstance().deleteAllData()
            wv?.clearCache(true)
            wv?.clearHistory()
        }
        settingsStore.resetLastUrl()
        pageError = null
        wv?.loadUrl(FacebookUrlPolicy.HOME_URL)
        onShowMessage("Facebook session and cookies cleared.")
    }

    fun handleBackAction() {
        when {
            fullscreenView != null -> exitFullscreen()
            webViewRef?.canGoBack() == true -> {
                pageError = null
                webViewRef?.goBack()
            }
            else -> onExitModule()
        }
    }

    BackHandler(enabled = true) { handleBackAction() }

    // Manage connectivity observer and WebView lifecycle cleanly.
    DisposableEffect(lifecycleOwner) {
        connectivityObserver.start()
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    connectivityObserver.refresh()
                    webViewRef?.onResume()
                }
                Lifecycle.Event.ON_PAUSE -> {
                    FacebookWebViewConfigurator.flushCookies()
                    webViewRef?.onPause()
                }
                Lifecycle.Event.ON_STOP -> {
                    FacebookWebViewConfigurator.flushCookies()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            connectivityObserver.stop()
            pendingFileCallback?.onReceiveValue(null)
            pendingFileCallback = null
            if (fullscreenView != null) {
                exitFullscreen()
            }
            FacebookWebViewConfigurator.flushCookies()
            webViewRef?.let { wv ->
                wv.stopLoading()
                wv.destroy()
            }
            webViewRef = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Compact Nordic Header Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.surface.copy(alpha = 0.97f))
                    .border(width = 1.dp, color = palette.border)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { handleBackAction() }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = if (canGoBack) "Back" else "Exit Facebook",
                        tint = palette.textPrimary
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (palette.showRunes) "ᛉ FACEBOOK" else "FACEBOOK",
                            style = MaterialTheme.typography.labelLarge,
                            color = palette.textPrimary,
                            letterSpacing = 1.3.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.width(6.dp))
                        StatusPill(
                            text = activeSection.label.uppercase(),
                            color = palette.accent
                        )
                    }
                    Text(
                        text = when {
                            !isOnline -> "Offline • Check connection"
                            isLoading -> "Loading mobile web ($progress%)..."
                            else -> "In-app WebView • Session persisted"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (!isOnline) palette.warning else palette.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Live Experimental Video Ad Shield ON/OFF Pill
                val shieldColor = if (adShieldEnabled) palette.success else palette.textMuted
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(shieldColor.copy(alpha = if (adShieldEnabled) 0.16f else 0.10f))
                        .border(
                            width = 1.dp,
                            color = shieldColor.copy(alpha = if (adShieldEnabled) 0.55f else 0.30f),
                            shape = RoundedCornerShape(999.dp)
                        )
                        .clickable { toggleAdShield(!adShieldEnabled) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = "Toggle Video Ad Shield",
                        tint = shieldColor,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (adShieldEnabled) "ON" else "OFF",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = shieldColor
                    )
                }

                Box {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "Facebook Options",
                            tint = palette.textPrimary
                        )
                    }
                    DropdownMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false },
                        modifier = Modifier.background(palette.surface)
                    ) {
                        DropdownMenuItem(
                            text = { Text("Reload page", color = palette.textPrimary) },
                            leadingIcon = { Icon(Icons.Default.Refresh, null, tint = palette.accent) },
                            onClick = {
                                showMenu = false
                                reloadPage()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Go to Feed", color = palette.textPrimary) },
                            leadingIcon = { Icon(Icons.Default.Home, null, tint = palette.accent) },
                            onClick = {
                                showMenu = false
                                navigateToSection(FacebookSection.FEED)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Ad Shield stats & info", color = palette.textPrimary) },
                            leadingIcon = { Icon(Icons.Default.Info, null, tint = palette.success) },
                            onClick = {
                                showMenu = false
                                showShieldDialog = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Clear FB session", color = palette.danger) },
                            leadingIcon = { Icon(Icons.Default.DeleteSweep, null, tint = palette.danger) },
                            onClick = {
                                showMenu = false
                                showClearSessionDialog = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Exit to FENRIR", color = palette.textPrimary) },
                            leadingIcon = { Icon(Icons.Default.Close, null, tint = palette.textMuted) },
                            onClick = {
                                showMenu = false
                                onExitModule()
                            }
                        )
                    }
                }
            }

            // Thin Runic Loading Bar
            if (isLoading && progress in 1..99) {
                RunicProgressBar(
                    progress = progress / 100f,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // WebView + State Overlays
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(palette.background)
            ) {
                val bgArgb = palette.background.toArgb()
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )

                            val shieldBridge = FenrirShieldBridge { kind ->
                                post {
                                    if (kind == "overlay") {
                                        blockedOverlays = settingsStore.incrementBlockedOverlays(1L)
                                    } else {
                                        blockedRequests = settingsStore.incrementBlockedRequests(1L)
                                    }
                                }
                            }

                            FacebookWebViewConfigurator.configure(
                                webView = this,
                                backgroundColorArgb = bgArgb,
                                shieldBridge = shieldBridge
                            )

                            webViewClient = FacebookWebViewClient(
                                isAdShieldEnabled = { currentAdShieldEnabled },
                                onRequestBlocked = {
                                    post {
                                        blockedRequests = settingsStore.incrementBlockedRequests(1L)
                                    }
                                },
                                onNavigationChanged = { url, back, _ ->
                                    currentUrl = url
                                    canGoBack = back
                                    activeSection = FacebookUrlPolicy.classifySection(url)
                                    settingsStore.setLastVisitedUrl(url)
                                },
                                onLoadingChanged = { loading ->
                                    isLoading = loading
                                    if (!loading) progress = 100
                                },
                                onPageError = { err ->
                                    pageError = err
                                }
                            )

                            webChromeClient = FacebookWebChromeClient(
                                onProgressChangedCallback = { p ->
                                    progress = p
                                    if (p >= 100) isLoading = false
                                },
                                onShowFullscreen = { view, cb ->
                                    enterFullscreen(view, cb)
                                },
                                onHideFullscreen = {
                                    exitFullscreen()
                                },
                                onShowFileChooserCallback = { callback, intent, _ ->
                                    pendingFileCallback?.onReceiveValue(null)
                                    pendingFileCallback = callback
                                    runCatching {
                                        fileChooserLauncher.launch(intent)
                                    }.onFailure {
                                        pendingFileCallback = null
                                        callback.onReceiveValue(null)
                                        onShowMessage("Unable to open file picker.")
                                    }.isSuccess
                                },
                                onPopupUrl = { url ->
                                    loadUrl(url)
                                }
                            )

                            webViewRef = this
                            loadUrl(initialUrl)
                        }
                    }
                )

                // Offline State Overlay
                androidx.compose.animation.AnimatedVisibility(
                    visible = !isOnline && !offlineDismissed,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(palette.background.copy(alpha = 0.94f))
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        NordicCard(
                            modifier = Modifier.fillMaxWidth(),
                            borderColor = palette.warning.copy(alpha = 0.45f),
                            contentPadding = PaddingValues(24.dp)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(CircleShape)
                                        .background(palette.warning.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.WifiOff,
                                        contentDescription = null,
                                        tint = palette.warning,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                                Spacer(Modifier.height(14.dp))
                                Text(
                                    text = "No Network Connection",
                                    style = MaterialTheme.typography.titleLarge,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = "Your Facebook login session stays preserved inside FENRIR. Reconnect to the internet and retry.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(18.dp))
                                PrimaryRunicButton(
                                    text = "Retry",
                                    onClick = { reloadPage() },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(10.dp))
                                SecondaryRunicButton(
                                    text = "Show Cached Page",
                                    onClick = { offlineDismissed = true },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }

                // Error State Overlay (only when online or explicit main-frame error)
                val currentError = pageError
                androidx.compose.animation.AnimatedVisibility(
                    visible = currentError != null && isOnline,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(palette.background.copy(alpha = 0.94f))
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        NordicCard(
                            modifier = Modifier.fillMaxWidth(),
                            borderColor = palette.danger.copy(alpha = 0.45f),
                            contentPadding = PaddingValues(24.dp)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(CircleShape)
                                        .background(palette.danger.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ErrorOutline,
                                        contentDescription = null,
                                        tint = palette.danger,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                                Spacer(Modifier.height(14.dp))
                                Text(
                                    text = "Could Not Load Page",
                                    style = MaterialTheme.typography.titleLarge,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = currentError?.description.orEmpty().ifBlank {
                                        "Facebook mobile web failed to respond."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    textAlign = TextAlign.Center
                                )
                                if (currentError != null && currentError.code != -1) {
                                    Spacer(Modifier.height(6.dp))
                                    StatusPill(
                                        text = "CODE ${currentError.code}",
                                        color = palette.danger
                                    )
                                }
                                Spacer(Modifier.height(18.dp))
                                PrimaryRunicButton(
                                    text = "Retry",
                                    onClick = { reloadPage() },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(10.dp))
                                SecondaryRunicButton(
                                    text = "Return to Feed",
                                    onClick = { navigateToSection(FacebookSection.FEED) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }

            // Bottom Quick Section Bar matching FENRIR's NordicBottomBar language
            FacebookSectionBar(
                activeSection = activeSection,
                onSelect = { navigateToSection(it) }
            )
        }

        // Fullscreen Video CustomView Overlay
        fullscreenView?.let { customView ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        FrameLayout(ctx).apply {
                            (customView.parent as? ViewGroup)?.removeView(customView)
                            addView(
                                customView,
                                FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                            )
                        }
                    }
                )
            }
        }
    }

    // Ad Shield Details & Honest SSAI Notice Dialog
    if (showShieldDialog) {
        AlertDialog(
            onDismissRequest = { showShieldDialog = false },
            containerColor = palette.surface,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = null,
                        tint = if (adShieldEnabled) palette.success else palette.textMuted,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Video Ad Shield", color = palette.textPrimary)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Experimental Filtering",
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.textPrimary
                            )
                            Text(
                                text = if (adShieldEnabled) "Active" else "Paused",
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (adShieldEnabled) palette.success else palette.textMuted
                            )
                        }
                        Switch(
                            checked = adShieldEnabled,
                            onCheckedChange = { toggleAdShield(it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = palette.background,
                                checkedTrackColor = palette.success
                            )
                        )
                    }

                    RuneDivider(runeText = "ᛉ")

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "$blockedRequests",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = palette.accent
                            )
                            Text(
                                text = "REQUESTS",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textMuted
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "$blockedOverlays",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = palette.accent
                            )
                            Text(
                                text = "AD BREAKS",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textMuted
                            )
                        }
                    }

                    Text(
                        text = "Attempts to filter third-party ad networks, tracking beacons, and client-side pre-roll / mid-roll interruptions while keeping normal playback intact. Server-side stitched ads (SSAI) delivered inside Meta's video stream cannot be 100% blocked.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textMuted
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showShieldDialog = false }) {
                    Text("Close", color = palette.accent)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        settingsStore.resetCounters()
                        blockedRequests = 0L
                        blockedOverlays = 0L
                    }
                ) {
                    Text("Reset Counts", color = palette.textMuted)
                }
            }
        )
    }

    // Clear Session Confirmation Dialog
    if (showClearSessionDialog) {
        AlertDialog(
            onDismissRequest = { showClearSessionDialog = false },
            containerColor = palette.surface,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FenrirWolfLogo(size = 24.dp, tint = palette.danger)
                    Spacer(Modifier.width(8.dp))
                    Text("Clear Facebook Session?", color = palette.textPrimary)
                }
            },
            text = {
                Text(
                    "This signs you out of Facebook inside FENRIR and removes Facebook cookies, site storage, and cache. Other FENRIR vault data is untouched.",
                    color = palette.textMuted
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearSessionDialog = false
                        clearSession()
                    }
                ) {
                    Text("Clear Session", color = palette.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearSessionDialog = false }) {
                    Text("Cancel", color = palette.textMuted)
                }
            }
        )
    }
}

@Composable
private fun FacebookSectionBar(
    activeSection: FacebookSection,
    onSelect: (FacebookSection) -> Unit
) {
    val palette = FenrirThemeDefaults.palette
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.surface.copy(alpha = 0.97f))
            .border(width = 1.dp, color = palette.border)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        FacebookSection.entries.forEach { section ->
            val selected = activeSection == section
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) palette.accentDim else Color.Transparent)
                    .clickable { onSelect(section) }
                    .padding(vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = section.icon(),
                        contentDescription = section.label,
                        tint = if (selected) palette.accent else palette.textMuted,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = section.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) palette.accent else palette.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private fun FacebookSection.icon(): ImageVector = when (this) {
    FacebookSection.FEED -> Icons.Default.Public
    FacebookSection.REELS -> Icons.Default.PlayCircle
    FacebookSection.VIDEOS -> Icons.Default.OndemandVideo
    FacebookSection.MESSENGER -> Icons.Default.Chat
    FacebookSection.MARKETPLACE -> Icons.Default.Storefront
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
