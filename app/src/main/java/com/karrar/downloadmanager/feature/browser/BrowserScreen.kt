package com.karrar.downloadmanager.feature.browser

import android.content.Context
import android.content.Intent
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import com.karrar.downloadmanager.R
import com.karrar.downloadmanager.core.designsystem.AppNoticeBar
import com.karrar.downloadmanager.core.designsystem.ExpressiveMenu
import com.karrar.downloadmanager.core.designsystem.ExpressiveMenuItem
import com.karrar.downloadmanager.core.designsystem.FetchingPill
import com.karrar.downloadmanager.core.designsystem.LiquidMotion
import com.karrar.downloadmanager.core.designsystem.MaterialGlassDefaults
import com.karrar.downloadmanager.core.designsystem.materialGlassSheen
import androidx.compose.foundation.border
import com.karrar.downloadmanager.core.designsystem.errorLabel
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
    onOpenHistory: () -> Unit,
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
    // Pull-to-refresh state: the WebView lives in AndroidView, so the gesture is
    // detected from its own touch stream at scrollY == 0 instead of a Compose
    // nested-scroll container that never sees WebView scroll.
    var refreshing by remember { mutableStateOf(false) }

    // Android's CookieManager keeps cookies in memory and flushes lazily.
    // Flush whenever the browser leaves the foreground so a login survives a
    // later process kill, not only a clean navigation or WebView release.
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_PAUSE) {
        runCatching { CookieManager.getInstance().flush() }
    }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) {
        runCatching { CookieManager.getInstance().flush() }
    }
    val webViewHolder = remember { arrayOfNulls<WebView>(1) }
    val resources = LocalResources.current
    val context = androidx.compose.ui.platform.LocalContext.current
    var rendererRecovery by remember { mutableIntStateOf(0) }
    var recoverUrl by remember { mutableStateOf<String?>(null) }
    var menuNotice by remember { mutableStateOf<String?>(null) }
    val linkCopiedText = stringResource(R.string.link_copied)
    // Solid connected chrome (status strip + 56 dp toolbar + 4 dp progress).
    // It stays put: the page starts exactly below it so site content is never
    // hidden under the status bar and the bar never returns half-clipped.
    val statusBarInset = statusBarsTop()
    val toolbarHeight = 60.dp
    val density = LocalDensity.current
    val statusPx = with(density) { statusBarInset.toPx() }
    val toolbarPx = with(density) { toolbarHeight.toPx() }
    val pageShift = statusPx + toolbarPx
    // The page reports its own title; SPA sites rename it per video without a
    // page load (YouTube Shorts), and the chrome follows instantly.
    var pageTitle by remember { mutableStateOf<String?>(null) }
    var pageFavicon by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var chromeHidden by remember { mutableStateOf(false) }
    val chromeCollapse by animateFloatAsState(
        targetValue = if (chromeHidden) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 360f),
        label = "browserChromeCollapse",
    )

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
    // painted under the status bar). The chrome uses the page's colour when it
    // declares one; a photo header keeps a page-informed neutral strip instead
    // of drawing a mismatched band.
    var siteChrome by remember { mutableStateOf<SiteChrome?>(null) }
    LaunchedEffect(url) { siteChrome = null }

    val activity = LocalActivity.current
    // Icon contrast defaults to the app surface, then follows the site.
    val appLightIcons = MaterialTheme.colorScheme.background.luminance() > 0.5f
    // One connected surface colour: the site's own colour when it declares
    // one, a page-informed neutral when it only declares light/dark, and the
    // app surface until the page reports anything.
    val chromeBacking by animateColorAsState(
        targetValue = siteChrome?.barColor?.let { Color(it) }
            ?: when (siteChrome?.lightStatusIcons) {
                true -> Color(0xFFFAFAFA)
                false -> Color(0xFF101010)
                null -> MaterialTheme.colorScheme.surfaceContainerLow
            },
        animationSpec = spring(dampingRatio = 0.9f, stiffness = 420f),
        label = "browserChromeBacking",
    )
    // Derive icon/text ink directly from the actual live backing luminance so
    // dark/black sites in light mode ALWAYS get crisp white icons (back arrow,
    // title, three-dots menu, progress bar) even mid-animation.
    val isLightChrome = chromeBacking.luminance() > 0.179f
    val chromeOn = if (isLightChrome) Color(0xFF1B1B1B) else Color.White

    val insetsController = remember(activity) {
        activity?.let { WindowCompat.getInsetsController(it.window, it.window.decorView) }
    }
    LaunchedEffect(insetsController, isLightChrome, appLightIcons) {
        insetsController?.isAppearanceLightStatusBars = isLightChrome
        insetsController?.isAppearanceLightNavigationBars = appLightIcons
    }
    DisposableEffect(insetsController, appLightIcons) {
        // Leaving the browser returns the bars to the app theme, so a dark site
        // never leaves white icons on a light screen.
        onDispose {
            insetsController?.isAppearanceLightStatusBars = appLightIcons
            insetsController?.isAppearanceLightNavigationBars = appLightIcons
        }
    }

    // All browser feedback uses the app's own top bar: it floats above the page
    // and above the format picker, and it can be swiped away. The old bottom
    // snackbar sat under the sheet and was easy to miss.
    val noticeText = notice?.let { resources.getString(it) }
    val foundText = stringResource(R.string.browser_media_found)
    val activeNoticeText = menuNotice
        ?: noticeText
        ?: errorMessage.takeIf { it.isNotBlank() && media == null }
        ?: foundText.takeIf { foundToastVisible }
    // One global notice bus for the whole app: the format sheet hosts the
    // notice in its own window, so it is never buried beneath the sheet.
    LaunchedEffect(activeNoticeText) {
        val text = activeNoticeText ?: return@LaunchedEffect
        com.karrar.downloadmanager.core.designsystem.AppNotices.show(text)
        menuNotice = null
        if (noticeText != null) viewModel.consumeNotice()
        if (foundToastVisible) foundToastVisible = false
    }

    // SPA route change (Shorts/Reels/TikTok swipe): switch the page and clear
    // the previous video's formats immediately, then debounce re-detection.
    fun syncSpaNavigation(target: String, tabTitle: String? = null) {
        if (!target.startsWith("http://") && !target.startsWith("https://")) return
        val titleNow = tabTitle?.takeIf { it.isNotBlank() }
        if (titleNow != null) {
            sniff.pageTitle = titleNow
            pageTitle = titleNow
            viewModel.recordTitle(target, titleNow)
        }
        if (target == currentUrl) return
        currentUrl = target
        sniff.pageUrl = target
        if (titleNow == null) {
            sniff.pageTitle = null
            pageTitle = null
        }
        val oldHost = runCatching { android.net.Uri.parse(currentUrl).host }.getOrNull()
        val newHost = runCatching { android.net.Uri.parse(target).host }.getOrNull()
        if (oldHost != newHost) pageFavicon = null
        siteChrome = null
        chromeHidden = false
        webViewHolder[0]?.evaluateJavascript(SITE_CHROME_SCRIPT, null)
        viewModel.onSpaUrlChanged(target)
    }

        Box(Modifier.fillMaxSize().clipToBounds()) {
        androidx.compose.runtime.key(rendererRecovery) {
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                // The page is a layer: it slides under the connected chrome
                // with the same spring the chrome hides with, so no padding
                // band and no background gap can appear mid-animation.
                .graphicsLayer { translationY = pageShift - (toolbarPx * chromeCollapse) }
                .imePadding(),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = true
                    settings.loadsImagesAutomatically = true
                    settings.databaseEnabled = true
                    // Modern page rendering + pinch zoom with no on-screen
                    // zoom buttons (wide-viewport sites render readable).
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    settings.setSupportZoom(true)
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                    // Keep https pages working when only passive http media
                    // is embedded; active mixed content stays blocked.
                    settings.mixedContentMode =
                        android.webkit.WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                        settings.safeBrowsingEnabled = true
                    }
                    // Let Android system password/autofill providers
                    // (Samsung, Google, Chrome-style keystores) offer saved
                    // logins and field suggestions inside the page.
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                        importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_YES
                    }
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
                    viewModel.browserUserAgent = browserUserAgent
                    // Reload is only triggered from the three-dot menu; a vertical
                    // swipe must never overscroll or reload the page.
                    overScrollMode = android.view.View.OVER_SCROLL_NEVER
                    webViewClient = object : WebViewClient() {
                        /**
                         * Keep navigation inside the in-app browser. External app
                         * schemes (intent://, fb://, instagram://, market://, mailto:,
                         * tel: ...) are blocked here; the user can open the current page
                         * in an external app explicitly from the three-dot menu.
                         */
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: android.webkit.WebResourceRequest?,
                        ): Boolean {
                            val uri = request?.url ?: return false
                            val scheme = uri.scheme?.lowercase().orEmpty()
                            if (scheme == "http" || scheme == "https" ||
                                scheme == "about" || scheme == "javascript" ||
                                scheme == "blob" || scheme == "data"
                            ) return false
                            // Block automatic app handoff. Returning true keeps the
                            // WebView on the current page instead of launching Facebook/
                            // Instagram/etc. unexpectedly.
                            return true
                        }

                        override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                            pageProgress = 0
                            // A new page starts on the app's M3 Expressive bars
                            // again; only that page's own colour may tint it.
                            siteChrome = null
                            chromeHidden = false
                            if (favicon != null) pageFavicon = favicon
                            if (url != null && url.startsWith("http")) {
                                val oldHost = runCatching { android.net.Uri.parse(currentUrl).host }.getOrNull()
                                val newHost = runCatching { android.net.Uri.parse(url).host }.getOrNull()
                                if (oldHost != newHost && favicon == null) pageFavicon = null
                                currentUrl = url
                                sniff.pageUrl = url
                                sniff.pageTitle = null
                                pageTitle = null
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
                            // before the full load finishes, and install the
                            // SPA URL watcher so route flips are instant.
                            view?.evaluateJavascript(SITE_CHROME_SCRIPT, null)
                            view?.evaluateJavascript(SITE_NAV_SCRIPT, null)
                        }

                        override fun onPageFinished(view: WebView?, finishedUrl: String?) {
                            pageProgress = 100
                            refreshing = false
                            val target = finishedUrl ?: currentUrl
                            currentUrl = target
                            sniff.pageUrl = target
                            view?.evaluateJavascript(SITE_CHROME_SCRIPT, null)
                            view?.evaluateJavascript(SITE_NAV_SCRIPT, null)
                            CookieManager.getInstance().flush()
                            viewModel.onPageFinished(target, view?.title)
                        }

                        override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                            val target = url ?: return
                            // SPA route updates after the page finished; the
                            // injected KarrarNav bridge also catches flips
                            // while a progress indicator is still running.
                            if (pageProgress < 100) return
                            syncSpaNavigation(target)
                        }

                        /**
                         * A dead renderer process must never take the app
                         * down. Handled: destroy the broken instance and let
                         * Compose recreate a fresh WebView restored to the
                         * current page. Returning true means we own recovery.
                         */
                        override fun onRenderProcessGone(
                            view: WebView?,
                            detail: android.webkit.RenderProcessGoneDetail?,
                        ): Boolean {
                            val restore = currentUrl.takeIf { it.startsWith("http") } ?: url
                            try { view?.stopLoading() } catch (_: Throwable) {}
                            runCatching { CookieManager.getInstance().flush() }
                            if (webViewHolder[0] === view) webViewHolder[0] = null
                            recoverUrl = restore
                            rendererRecovery++
                            return true
                        }
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            pageProgress = newProgress
                        }

                        override fun onReceivedTitle(view: WebView?, title: String?) {
                            // Fires on SPA renames too, so every Shorts video
                            // retitles the chrome the moment it flips.
                            sniff.pageTitle = title?.takeIf { it.isNotBlank() }
                            pageTitle = sniff.pageTitle
                            if (pageTitle != null) viewModel.recordTitle(currentUrl, pageTitle)
                        }

                        override fun onReceivedIcon(view: WebView?, icon: android.graphics.Bitmap?) {
                            if (icon != null) pageFavicon = icon
                        }
                    }
                    setOnScrollChangeListener { _, _, scrollY, _, oldScrollY ->
                        val dy = scrollY - oldScrollY
                        if (scrollY <= 8) {
                            chromeHidden = false
                        } else if (dy > 14 && scrollY > toolbarPx) {
                            chromeHidden = true
                        } else if (dy < -10) {
                            chromeHidden = false
                        }
                    }
                    // The bridge only receives three short strings (theme/top/scheme),
                    // so a hostile page has no path to app data through it.
                    addJavascriptInterface(
                        SiteThemeBridge(this) { chrome -> siteChrome = chrome },
                        "KarrarTheme",
                    )
                    addJavascriptInterface(
                        BrowserNavBridge(this) { target, title ->
                            syncSpaNavigation(target, title)
                        },
                        "KarrarNav",
                    )
                    loadUrl(recoverUrl?.takeIf { it.startsWith("http") } ?: url)
                    webViewHolder[0] = this
                }
            },
            update = { /* navigation is driven by the WebView itself */ },
            onRelease = { view ->
                CookieManager.getInstance().flush()
                // The renderer-recovery path may already have destroyed the
                // instance; every call here is individually safe.
                runCatching { view.stopLoading() }
                runCatching { view.loadUrl("about:blank") }
                runCatching { view.clearHistory() }
                runCatching { view.removeAllViews() }
                runCatching { view.destroy() }
                webViewHolder[0] = null
            },
        )
        } // key(rendererRecovery)

        // Loading rides flush on the connected chrome's bottom edge.
        val loading = refreshing || pageProgress in 1..99

        // Frosted/blurred status-bar scrim: when scrolling down and the toolbar
        // slides away, content passes smoothly underneath a translucent gradient
        // strip instead of colliding with raw status icons.
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(statusBarInset + 22.dp)
                .zIndex(3f)
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to chromeBacking.copy(alpha = if (chromeHidden) 0.90f else 1f),
                            0.65f to chromeBacking.copy(alpha = if (chromeHidden) 0.62f else 1f),
                            1f to if (chromeHidden) Color.Transparent else chromeBacking,
                        ),
                    ),
                ),
        )

        // Adaptive toolbar with soft rounded bottom corners. Stays pinned above
        // the page at scrollY == 0 so the site's own header is never hidden,
        // slides away smoothly on downward scroll, and returns on any upward scroll.
        val toolbarShape = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp)
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .zIndex(4f)
                .graphicsLayer {
                    translationY = -toolbarPx * chromeCollapse
                    alpha = 1f - (chromeCollapse * 0.2f)
                }
                .clip(toolbarShape)
                .background(chromeBacking, toolbarShape),
        ) {
            Spacer(Modifier.height(statusBarInset).fillMaxWidth())
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(start = 6.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                com.karrar.downloadmanager.core.designsystem.TooltipIconButton(
                    tooltip = stringResource(R.string.close),
                    onClick = onBack,
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.close),
                        tint = chromeOn,
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 4.dp),
                ) {
                    AnimatedContent(
                        targetState = pageTitle?.takeIf { it.isNotBlank() }
                            ?: runCatching { android.net.Uri.parse(currentUrl).host }.getOrNull()
                            ?: stringResource(R.string.home_open_browser),
                        transitionSpec = {
                            (slideInVertically(
                                spring(dampingRatio = 0.9f, stiffness = 420f),
                            ) { it / 4 } + fadeIn(spring(stiffness = 480f))) togetherWith
                                (slideOutVertically(
                                    spring(dampingRatio = 0.94f, stiffness = 520f),
                                ) { -it / 4 } + fadeOut(spring(stiffness = 620f)))
                        },
                        label = "browserTitle",
                    ) { title ->
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            color = chromeOn,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = runCatching { android.net.Uri.parse(currentUrl).host }
                            .getOrNull().orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = chromeOn.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BrowserActionsMenu(
                    currentUrl = currentUrl,
                    title = pageTitle
                        ?: runCatching { android.net.Uri.parse(currentUrl).host }.getOrNull().orEmpty(),
                    iconTint = chromeOn,
                    favicon = pageFavicon,
                    onReload = {
                        refreshing = true
                        webViewHolder[0]?.reload()
                    },
                    onOpenHistory = onOpenHistory,
                    onNotice = { menuNotice = it },
                    linkCopiedText = linkCopiedText,
                    noSourceLinkText = stringResource(R.string.no_source_link),
                )
            }
            Spacer(Modifier.height(4.dp))
            if (loading) {
                LinearWavyProgressIndicator(
                    progress = { if (pageProgress in 1..99) pageProgress / 100f else 0.35f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp),
                    color = chromeOn,
                    trackColor = chromeOn.copy(alpha = 0.18f),
                )
            } else {
                Spacer(Modifier.height(4.dp).fillMaxWidth())
            }
        }

        // "Media found" is shown in the shared top bar (AppNoticeBar) so it sits
        // above the format sheet instead of behind it.

        AnimatedVisibility(
            visible = detecting && media == null,
            enter = LiquidMotion.popEnter(),
            exit = LiquidMotion.popExit(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 108.dp),
        ) {
            FetchingPill(title = stringResource(R.string.fetching_formats_title))
        }

        AnimatedVisibility(
            visible = !detecting || media != null,
            enter = LiquidMotion.popEnter(),
            exit = LiquidMotion.popExit(),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(16.dp),
        ) {
            val m = media
            val downloadLabel = when {
                m == null -> stringResource(R.string.browser_download_this_page)
                else -> {
                    val g = com.karrar.downloadmanager.core.model.FormatClassifier.group(m.formats)
                    val videos = g.videoItemCount
                    val images = g.imageItemCount
                    val audios = g.audioItemCount
                    when {
                        images > 0 && videos == 0 && audios == 0 && images > 1 -> stringResource(R.string.browser_download_images, images)
                        images > 0 && videos == 0 && audios == 0 -> stringResource(R.string.browser_download_image)
                        audios > 0 && videos == 0 && images == 0 -> stringResource(R.string.browser_download_audio)
                        videos > 1 -> stringResource(R.string.browser_download_videos, videos)
                        videos > 0 -> stringResource(R.string.browser_download_video)
                        images > 1 -> stringResource(R.string.browser_download_images, images)
                        images == 1 -> stringResource(R.string.browser_download_image)
                        else -> stringResource(R.string.browser_download_this_page)
                    }
                }
            }
            val fabShape = androidx.compose.foundation.shape.RoundedCornerShape(50)
            val isDark = MaterialGlassDefaults.isDarkTheme()
            val accent = MaterialTheme.colorScheme.primary
            ExtendedFloatingActionButton(
                onClick = {
                    onRequestNotifications()
                    if (media != null) viewModel.openSheet() else viewModel.detectNow(currentUrl)
                },
                shape = fabShape,
                modifier = Modifier
                    .clip(fabShape)
                    .border(
                        com.karrar.downloadmanager.core.designsystem.MaterialGlassDefaults.noticeBorder(
                            accent = accent,
                            dark = isDark,
                            width = 1.2.dp,
                        ),
                        fabShape,
                    )
                    .materialGlassSheen(
                        shape = fabShape,
                        accent = accent,
                        dark = isDark,
                        strokeWidth = 0.75.dp,
                    ),
                icon = {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .background(
                                MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.24f else 0.16f),
                                androidx.compose.foundation.shape.CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = androidx.compose.ui.res.painterResource(R.drawable.ic_browser_download_custom),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                },
                text = {
                    androidx.compose.animation.AnimatedContent(
                        targetState = downloadLabel,
                        label = "fab-download-label",
                    ) { label ->
                        Text(
                            text = label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(
                    alpha = if (isDark) 0.90f else 0.95f,
                ),
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                elevation = androidx.compose.material3.FloatingActionButtonDefaults.elevation(
                    defaultElevation = 10.dp,
                    pressedElevation = 4.dp,
                ),
            )
        }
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
            onOpenBrowser = {
                viewModel.closeSheet()
                webViewHolder[0]?.reload()
            },
            notice = notice?.let { resources.getString(it) },
            onDismissNotice = viewModel::consumeNotice,
        )
    }
}

/**
 * Title-bar overflow for the browser. Same soft-rounded M3 Expressive menu
 * used across the app. Current-page actions first, history last-neutral,
 * nothing destructive; feedback uses the shared [AppNoticeBar].
 */
@Composable
private fun BrowserActionsMenu(
    currentUrl: String,
    title: String,
    iconTint: Color,
    favicon: android.graphics.Bitmap?,
    onReload: () -> Unit,
    onOpenHistory: () -> Unit,
    onNotice: (String) -> Unit,
    linkCopiedText: String,
    noSourceLinkText: String,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    val hasSource = currentUrl.isNotBlank() && currentUrl.startsWith("http")
    val domain = remember(currentUrl) {
        runCatching { android.net.Uri.parse(currentUrl).host?.removePrefix("www.") }.getOrNull()
    }

    androidx.compose.foundation.layout.Box {
        com.karrar.downloadmanager.core.designsystem.TooltipIconButton(
            tooltip = stringResource(R.string.download_actions),
            onClick = { expanded = true },
        ) {
            Icon(
                Icons.Rounded.MoreHoriz,
                contentDescription = stringResource(R.string.download_actions),
                tint = iconTint,
            )
        }
        ExpressiveMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            ExpressiveMenuItem(
                text = stringResource(R.string.copy_link),
                icon = Icons.Filled.ContentCopy,
                enabled = hasSource,
                onClick = {
                    expanded = false
                    if (hasSource) {
                        val clipboard =
                            context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                        clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("link", currentUrl))
                        onNotice(linkCopiedText)
                    }
                },
            )
            ExpressiveMenuItem(
                text = stringResource(R.string.share_link),
                icon = Icons.Filled.Share,
                enabled = hasSource,
                onClick = {
                    expanded = false
                    if (hasSource) {
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, currentUrl)
                            putExtra(Intent.EXTRA_SUBJECT, title)
                        }
                        runCatching { context.startActivity(Intent.createChooser(send, null)) }
                    }
                },
            )
            ExpressiveMenuItem(
                text = stringResource(R.string.browser_open_in_app),
                icon = Icons.AutoMirrored.Filled.OpenInNew,
                leadingContent = when {
                    favicon != null -> {
                        {
                            Image(
                                bitmap = favicon.asImageBitmap(),
                                contentDescription = null,
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(RoundedCornerShape(6.dp)),
                            )
                        }
                    }
                    !domain.isNullOrBlank() -> {
                        {
                            coil.compose.SubcomposeAsyncImage(
                                model = "https://www.google.com/s2/favicons?sz=128&domain=$domain",
                                contentDescription = null,
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(RoundedCornerShape(6.dp)),
                                error = {
                                    Icon(
                                        Icons.AutoMirrored.Filled.OpenInNew,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                    )
                                },
                                loading = {
                                    Icon(
                                        Icons.AutoMirrored.Filled.OpenInNew,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                    )
                                },
                            )
                        }
                    }
                    else -> null
                },
                enabled = hasSource,
                onClick = {
                    expanded = false
                    if (hasSource) {
                        val opened = runCatching {
                            val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(currentUrl)).apply {
                                addCategory(Intent.CATEGORY_BROWSABLE)
                            }
                            context.startActivity(intent)
                        }.isSuccess
                        if (!opened) onNotice(noSourceLinkText)
                    }
                },
            )
            ExpressiveMenuItem(
                text = stringResource(R.string.browser_reload),
                icon = Icons.Filled.Refresh,
                onClick = {
                    expanded = false
                    onReload()
                },
            )
            ExpressiveMenuItem(
                text = stringResource(R.string.browser_history),
                icon = Icons.Filled.History,
                onClick = {
                    expanded = false
                    onOpenHistory()
                },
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


