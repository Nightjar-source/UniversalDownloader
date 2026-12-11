package com.karrar.downloadmanager.feature.browser

import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import com.karrar.downloadmanager.R
import com.karrar.downloadmanager.core.designsystem.FetchingSheet
import com.karrar.downloadmanager.core.designsystem.FloatingTopBar
import com.karrar.downloadmanager.core.designsystem.LiquidMotion
import com.karrar.downloadmanager.core.designsystem.errorLabel
import com.karrar.downloadmanager.core.designsystem.navigationBarsBottom
import com.karrar.downloadmanager.core.designsystem.statusBarsTop
import com.karrar.downloadmanager.core.network.RequestIdentities
import com.karrar.downloadmanager.feature.home.FormatPickerSheet
import kotlinx.coroutines.delay

/**
 * In-app browser with live content detection. The WebView is intentionally the
 * only View: everything around it is Compose.
 *
 * Edge-to-edge surfaces and safe-drawing insets: page content starts below
 * the status bar and floating title bar, while app/browser chrome owns its
 * contrast. The bar itself floats above other content, never an opaque band.
 */
@Composable
fun BrowserScreen(
    url: String,
    viewModel: BrowserViewModel,
    onBack: () -> Unit,
    onRequestNotifications: () -> Unit,
) {
    val media by viewModel.media.collectAsState()
    val detecting by viewModel.detecting.collectAsState()
    val error by viewModel.error.collectAsState()
    val sheetOpen by viewModel.sheetOpen.collectAsState()
    val notice by viewModel.notice.collectAsState()

    var currentUrl by remember(url) { mutableStateOf(url) }
    // Sniffing runs on a WebView worker thread: only plain volatile strings are
    // read there, never WebView methods (which are main-thread only) and never
    // Compose snapshot state.
    val sniff = remember(url) { BrowserSniffState(url) }
    var pageProgress by remember { mutableIntStateOf(0) }
    val webViewHolder = remember { arrayOfNulls<WebView>(1) }
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    // The floating title bar is 56dp tall with 8dp above and below it. Reserve
    // that plus the device's real status-bar inset, so the first page pixels
    // are visible instead of hidden underneath system or app chrome.
    val browserTopInset = statusBarsTop() + 72.dp

    // "Media found" is a real toast: it appears for two seconds and disappears.
    // It sits under the title bar, so it can never cover the download button.
    var foundToastVisible by remember { mutableStateOf(false) }
    LaunchedEffect(media?.sourceUrl) {
        if (media == null) {
            foundToastVisible = false
        } else {
            foundToastVisible = true
            delay(2_000L)
            foundToastVisible = false
        }
    }

    val errorMessage = error?.let { errorLabel(it) } ?: ""

    // The page reports its own chrome colour (theme-color, or the solid colour
    // painted under the status bar). The app never invents one: a photo header
    // leaves the strip transparent instead of drawing a mismatched band.
    var siteChrome by remember { mutableStateOf<SiteChrome?>(null) }
    LaunchedEffect(url) { siteChrome = null }

    val activity = LocalActivity.current
    // Icon contrast defaults to the app surface, then follows the site.
    val appLightIcons = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val insetsController = remember(activity) {
        activity?.let { WindowCompat.getInsetsController(it.window, it.window.decorView) }
    }
    LaunchedEffect(insetsController, siteChrome?.lightStatusIcons, appLightIcons) {
        insetsController?.isAppearanceLightStatusBars =
            siteChrome?.lightStatusIcons ?: appLightIcons
    }
    DisposableEffect(insetsController, appLightIcons) {
        // Leaving the browser returns the bars to the app theme, so a dark site
        // never leaves white icons on a light screen.
        onDispose { insetsController?.isAppearanceLightStatusBars = appLightIcons }
    }
    val statusTint by animateColorAsState(
        targetValue = siteChrome?.barColor?.let { Color(it) } ?: Color.Transparent,
        animationSpec = spring(dampingRatio = 0.9f, stiffness = 420f),
        label = "site-status-tint",
    )
    val siteBar = siteChrome?.barColor?.let { Color(it) }
    val siteOnBar = if (siteChrome?.lightStatusIcons == true) Color(0xFF1B1B1B) else Color.White

    LaunchedEffect(notice) {
        val message = notice ?: return@LaunchedEffect
        snackbar.showSnackbar(resources.getString(message))
        viewModel.consumeNotice()
    }
    LaunchedEffect(errorMessage) {
        if (errorMessage.isNotBlank() && media == null) {
            snackbar.showSnackbar(errorMessage)
        }
    }

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .padding(top = browserTopInset),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = true
                    settings.loadsImagesAutomatically = true
                    settings.databaseEnabled = true
                    // Keep the site signed in: cookies and localStorage persist
                    // across browser sessions instead of asking for login again.
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    // The page sees the browser identity the destination expects
                    // (Chinese locale sites get a Chinese-speaking Chrome), not
                    // the bare WebView agent sites usually downgrade. The same
                    // string is kept outside the WebView so the interception
                    // thread never calls a WebView method.
                    val browserUserAgent = RequestIdentities
                        .browserForHost(runCatching { android.net.Uri.parse(url).host }.getOrNull())
                        .userAgent
                    settings.userAgentString = browserUserAgent
                    sniff.userAgent = browserUserAgent
                    webViewClient = object : WebViewClient() {
                        override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                            pageProgress = 0
                            // A new page starts on the app's M3 Expressive bars
                            // again; only that page's own colour may tint it.
                            siteChrome = null
                            if (url != null && url.startsWith("http")) {
                                currentUrl = url
                                sniff.pageUrl = url
                                sniff.pageTitle = null
                                viewModel.onPageStarted(url)
                            }
                        }

                        /**
                         * The page's own player requests the real media file, so
                         * that request is the most reliable direct link — no
                         * signature or extractor needed. Returning null keeps the
                         * load untouched; the URL is only observed and offered.
                         *
                         * Runs on a WebView worker thread: only the volatile
                         * snapshot is read here, never `view.settings`.
                         */
                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: android.webkit.WebResourceRequest?,
                        ): android.webkit.WebResourceResponse? {
                            val req = request ?: return null
                            if (!req.isForMainFrame && req.method == "GET") {
                                viewModel.onMediaRequest(
                                    rawUrl = req.url.toString(),
                                    mimeType = null,
                                    pageUrl = sniff.pageUrl,
                                    pageTitle = sniff.pageTitle,
                                    userAgent = sniff.userAgent,
                                )
                            }
                            return null
                        }

                        override fun onPageCommitVisible(view: WebView?, url: String?) {
                            // First paint: ask the page for its chrome colour
                            // before the full load finishes.
                            view?.evaluateJavascript(SITE_CHROME_SCRIPT, null)
                        }

                        override fun onPageFinished(view: WebView?, finishedUrl: String?) {
                            pageProgress = 100
                            val target = finishedUrl ?: currentUrl
                            currentUrl = target
                            sniff.pageUrl = target
                            view?.evaluateJavascript(SITE_CHROME_SCRIPT, null)
                            CookieManager.getInstance().flush()
                            viewModel.onPageFinished(target)
                        }

                        override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                            val target = url ?: return
                            if (!target.startsWith("http")) return
                            // Only SPA history updates happen after the page has
                            // finished; a normal navigation is handled by
                            // onPageFinished. This keeps YouTube/Instagram
                            // detection in sync without double work.
                            if (pageProgress < 100) return
                            if (target == currentUrl) return
                            currentUrl = target
                            sniff.pageUrl = target
                            sniff.pageTitle = null
                            siteChrome = null
                            view?.evaluateJavascript(SITE_CHROME_SCRIPT, null)
                            viewModel.onSpaUrlChanged(target)
                        }
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            pageProgress = newProgress
                        }

                        override fun onReceivedTitle(view: WebView?, title: String?) {
                            sniff.pageTitle = title?.takeIf { it.isNotBlank() }
                        }
                    }
                    // The bridge only receives three short strings (theme/top/scheme),
                    // so a hostile page has no path to app data through it.
                    addJavascriptInterface(
                        SiteThemeBridge(this) { chrome -> siteChrome = chrome },
                        "KarrarTheme",
                    )
                    loadUrl(url)
                    webViewHolder[0] = this
                }
            },
            update = { /* navigation is driven by the WebView itself */ },
            onRelease = { view ->
                CookieManager.getInstance().flush()
                view.stopLoading()
                view.loadUrl("about:blank")
                view.clearHistory()
                view.removeAllViews()
                view.destroy()
                webViewHolder[0] = null
            },
        )

        // Site-tinted band from the very top through the title bar, exactly the
        // height the device gives the status bar plus the floating bar. The app
        // never invents a colour: a page without a solid colour leaves the app
        // theme in charge.
        if (statusTint.alpha > 0.01f) {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(statusBarsTop() + 72.dp)
                    .background(statusTint),
            )
        }

        if (pageProgress in 1..99) {
            LinearWavyProgressIndicator(
                progress = { pageProgress / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .statusBarsPadding(),
            )
        }

        FloatingTopBar(
            title = runCatching { android.net.Uri.parse(currentUrl).host }.getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: stringResource(R.string.home_open_browser),
            subtitle = currentUrl,
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.close),
                    )
                }
            },
            actions = {
                IconButton(onClick = { webViewHolder[0]?.reload() }) {
                    Icon(
                        Icons.Filled.Refresh,
                        contentDescription = stringResource(R.string.browser_reload),
                    )
                }
            },
            modifier = Modifier.align(Alignment.TopCenter),
            containerColor = siteBar,
            onContainerColor = if (siteBar != null) siteOnBar else null,
        )

        // The transient "media found" toast only. Detection itself is the
        // bottom-quarter fetching sheet, so the two never fight for the same
        // corner and the download button is never covered.
        val toastVisible = foundToastVisible
        AnimatedVisibility(
            visible = toastVisible,
            enter = LiquidMotion.noticeEnter(),
            exit = LiquidMotion.noticeExit(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 76.dp, start = 16.dp, end = 16.dp),
        ) {
            FloatingNotice(
                text = stringResource(R.string.browser_media_found),
                showSpinner = false,
            )
        }

        AnimatedVisibility(
            visible = detecting && media == null,
            enter = LiquidMotion.popEnter(),
            exit = LiquidMotion.popExit(),
            modifier = Modifier.align(Alignment.Center),
        ) {
            FetchingSheet(
                title = stringResource(R.string.fetching_formats_title),
                subtitle = stringResource(R.string.fetching_formats_subtitle),
            )
        }

        AnimatedVisibility(
            // Keep a download button on screen even before media is detected:
            // one tap runs a fresh detection of the video currently showing.
            visible = media != null || !detecting,
            enter = LiquidMotion.popEnter(),
            exit = LiquidMotion.popExit(),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(16.dp),
        ) {
            ExtendedFloatingActionButton(
                onClick = {
                    onRequestNotifications()
                    if (media != null) viewModel.openSheet() else viewModel.detectNow(currentUrl)
                },
                icon = { Icon(Icons.Filled.Download, contentDescription = null) },
                text = {
                    Text(
                        text = stringResource(R.string.browser_download_this_page),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }

        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 84.dp, start = 16.dp, end = 16.dp),
        )
    }

    if (sheetOpen && media != null) {
        FormatPickerSheet(
            info = media!!,
            onDismiss = viewModel::closeSheet,
            onDownload = { format ->
                onRequestNotifications()
                viewModel.download(format)
            },
            onDownloadAll = { formats ->
                onRequestNotifications()
                viewModel.downloadAll(formats)
            },
        )
    }
}

/** Compact translucent toast pill used for transient browser status messages. */
@Composable
private fun FloatingNotice(
    text: String,
    showSpinner: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        tonalElevation = 6.dp,
        shadowElevation = 10.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (showSpinner) {
                LoadingIndicator(modifier = Modifier.size(18.dp))
            } else {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Main-thread writes, worker-thread reads: the WebView interception thread gets
 * plain volatile strings instead of WebView objects or Compose snapshot state.
 */
private class BrowserSniffState(initialUrl: String) {
    @Volatile var pageUrl: String = initialUrl
    @Volatile var pageTitle: String? = null
    @Volatile var userAgent: String = ""
}
