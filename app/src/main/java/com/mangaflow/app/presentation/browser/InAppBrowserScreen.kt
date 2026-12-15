package com.mangaflow.app.presentation.browser

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.security.UrlSecurityPolicy
import kotlinx.coroutines.launch

/**
 * Validates navigation targets inside [InAppBrowserScreen], blocking `file://`, `content://`,
 * `javascript:`, `intent://`, and disallowed private/cleartext destinations.
 */
internal fun isAllowedInAppBrowserUrl(
    rawUrl: String?,
    allowLocalCleartextHttp: Boolean
): Boolean {
    val trimmed = rawUrl?.trim().orEmpty()
    if (trimmed.isEmpty()) return false
    val scheme = runCatching { Uri.parse(trimmed).scheme?.lowercase() }.getOrNull() ?: return false
    if (scheme != "https" && scheme != "http") return false
    return UrlSecurityPolicy.validateRemoteEndpointUrl(
        rawUrl = trimmed,
        allowLocalCleartextHttp = allowLocalCleartextHttp
    ) is AppResult.Success
}

/**
 * Standard interactive Android WebView screen allowing users to browse a source website or sign
 * in manually with their own account while keeping cookies synced via [CookieManager] / [WebCookieBridge].
 *
 * Security hardening:
 * - Visible interactive UI only (never hidden/backgrounded, no CAPTCHA/anti-bot bypass).
 * - Disables `allowFileAccess`, `allowContentAccess`, geolocation, and any `@JavascriptInterface`.
 * - Intercepts non-HTTP(S) schemes (`file://`, `content://`, `javascript:`, `intent://`).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InAppBrowserScreen(
    sourceId: String,
    initialUrl: String,
    title: String,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    allowLocalCleartextHttp: Boolean = false,
    onClearCookiesForUrl: (String) -> Unit = {},
    onFlushCookies: () -> Unit = {},
    onSyncCookiesForUrl: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val safeInitialUrl = remember(initialUrl, allowLocalCleartextHttp) {
        if (isAllowedInAppBrowserUrl(initialUrl, allowLocalCleartextHttp)) {
            initialUrl.trim()
        } else {
            null
        }
    }

    var currentUrl by remember(safeInitialUrl) { mutableStateOf(safeInitialUrl ?: initialUrl) }
    var pageProgress by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(safeInitialUrl != null) }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var blockedUrlNotice by remember { mutableStateOf<String?>(null) }

    val webViewHolder = remember { mutableStateOf<WebView?>(null) }

    LaunchedEffect(blockedUrlNotice) {
        val msg = blockedUrlNotice ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        blockedUrlNotice = null
    }

    DisposableEffect(Unit) {
        onDispose {
            onSyncCookiesForUrl(currentUrl)
            onFlushCookies()
            webViewHolder.value?.let { wv ->
                wv.stopLoading()
                wv.destroy()
            }
            webViewHolder.value = null
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("in_app_browser_screen"),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = title.ifBlank {
                                    androidx.compose.ui.res.stringResource(com.mangaflow.app.R.string.browser_screen_title)
                                },
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                val isHttps = currentUrl.startsWith("https://", ignoreCase = true)
                                Icon(
                                    imageVector = if (isHttps) Icons.Outlined.Lock else Icons.Outlined.WarningAmber,
                                    contentDescription = if (isHttps) "HTTPS" else "HTTP",
                                    tint = if (isHttps) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.tertiary
                                    },
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = currentUrl,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("in_app_browser_url")
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = {
                                onSyncCookiesForUrl(currentUrl)
                                onFlushCookies()
                                onNavigateBack()
                            },
                            modifier = Modifier.testTag("in_app_browser_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Close browser"
                            )
                        }
                    },
                    actions = {
                        FilledTonalButton(
                            onClick = {
                                onSyncCookiesForUrl(currentUrl)
                                onFlushCookies()
                                onNavigateBack()
                            },
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .testTag("in_app_browser_done_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Check,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Done",
                                modifier = Modifier.padding(start = 4.dp)
                            )
                        }
                    }
                )
                if (isLoading && pageProgress in 1..99) {
                    LinearProgressIndicator(
                        progress = { pageProgress / 100f },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        bottomBar = {
            BottomAppBar {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { webViewHolder.value?.goBack() },
                        enabled = canGoBack,
                        modifier = Modifier.testTag("in_app_browser_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                    IconButton(
                        onClick = { webViewHolder.value?.goForward() },
                        enabled = canGoForward,
                        modifier = Modifier.testTag("in_app_browser_forward_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                            contentDescription = "Forward"
                        )
                    }
                    IconButton(
                        onClick = { webViewHolder.value?.reload() },
                        enabled = safeInitialUrl != null,
                        modifier = Modifier.testTag("in_app_browser_refresh_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Refresh"
                        )
                    }
                    IconButton(
                        onClick = {
                            onClearCookiesForUrl(currentUrl)
                            scope.launch {
                                snackbarHostState.showSnackbar("Cleared browser cookies for $sourceId")
                            }
                        },
                        modifier = Modifier.testTag("in_app_browser_clear_cookies_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteSweep,
                            contentDescription = "Clear cookies"
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (safeInitialUrl == null) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp)
                        .testTag("in_app_browser_blocked_url_banner")
                ) {
                    Text(
                        text = "Blocked unsafe source URL: only valid HTTPS (or opt-in LAN HTTP) pages can be opened.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                HardenedBrowserAndroidView(
                    initialUrl = safeInitialUrl,
                    allowLocalCleartextHttp = allowLocalCleartextHttp,
                    onWebViewCreated = { webView -> webViewHolder.value = webView },
                    onUrlChanged = { url, back, forward ->
                        currentUrl = url
                        canGoBack = back
                        canGoForward = forward
                    },
                    onProgressChanged = { progress ->
                        pageProgress = progress
                        isLoading = progress in 0..99
                    },
                    onPageFinished = { url, back, forward ->
                        currentUrl = url
                        canGoBack = back
                        canGoForward = forward
                        isLoading = false
                        onSyncCookiesForUrl(url)
                        onFlushCookies()
                    },
                    onBlockedNavigation = { blocked ->
                        blockedUrlNotice = "Blocked restricted URL scheme: ${blocked.take(64)}"
                    }
                )
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun HardenedBrowserAndroidView(
    initialUrl: String,
    allowLocalCleartextHttp: Boolean,
    onWebViewCreated: (WebView) -> Unit,
    onUrlChanged: (url: String, canGoBack: Boolean, canGoForward: Boolean) -> Unit,
    onProgressChanged: (Int) -> Unit,
    onPageFinished: (url: String, canGoBack: Boolean, canGoForward: Boolean) -> Unit,
    onBlockedNavigation: (String) -> Unit
) {
    AndroidView(
        factory = { viewContext ->
            WebView(viewContext).apply {
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    allowFileAccess = false
                    allowContentAccess = false
                    @Suppress("DEPRECATION")
                    allowFileAccessFromFileURLs = false
                    @Suppress("DEPRECATION")
                    allowUniversalAccessFromFileURLs = false
                    @Suppress("DEPRECATION")
                    setGeolocationEnabled(false)
                    setSupportZoom(true)
                    builtInZoomControls = true
                    displayZoomControls = false
                    userAgentString = eu.kanade.tachiyomi.network.NetworkHelper
                        .resolveDefaultWebViewUserAgent(viewContext)
                }
                runCatching {
                    val cookieManager = CookieManager.getInstance()
                    cookieManager.setAcceptCookie(true)
                    cookieManager.setAcceptThirdPartyCookies(this, false)
                }
                webChromeClient = object : WebChromeClient() {
                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                        onProgressChanged(newProgress)
                    }
                }
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): Boolean {
                        val candidate = request?.url?.toString().orEmpty()
                        return if (!isAllowedInAppBrowserUrl(candidate, allowLocalCleartextHttp)) {
                            onBlockedNavigation(candidate)
                            true
                        } else {
                            onUrlChanged(candidate, view?.canGoBack() == true, view?.canGoForward() == true)
                            false
                        }
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        runCatching { CookieManager.getInstance().flush() }
                        onPageFinished(
                            url ?: initialUrl,
                            view?.canGoBack() == true,
                            view?.canGoForward() == true
                        )
                    }
                }
                onWebViewCreated(this)
                loadUrl(initialUrl)
            }
        },
        modifier = Modifier
            .fillMaxSize()
            .testTag("in_app_browser_webview")
    )
}
