package com.karrar.downloadmanager.feature.browser

import android.content.Context
import android.content.Intent
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import com.karrar.downloadmanager.R
import com.karrar.downloadmanager.core.designsystem.AppNoticeBar
import com.karrar.downloadmanager.core.designsystem.ExpressiveMenu
import com.karrar.downloadmanager.core.designsystem.ExpressiveMenuItem
import com.karrar.downloadmanager.core.designsystem.FetchingPill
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
    // The address bar is 56dp tall with a tight 3dp air gap above and below it
    // (62dp total). Reserve exactly that plus the device's real status-bar
    // inset, so the first page pixels sit directly beneath the bar.
    val browserBarHeight = 62.dp
    val browserTopInset = statusBarsTop() + browserBarHeight
    var pageScrollY by remember { mutableIntStateOf(0) }
    var lastScrollY by remember { mutableIntStateOf(0) }
    var topInsetCollapsed by remember { mutableStateOf(false) }
    val animatedTopInset by androidx.compose.animation.core.animateDpAsState(
        targetValue = if (topInsetCollapsed) 0.dp else browserTopInset,
        animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.86f, stiffness = 320f),
        label = "browserTopInset",
    )
    // A spring with damping < 1 overshoots past the 0dp target on the way in,
    // and Modifier.padding() rejects negative values with a hard crash
    // ("Padding must be non-negative"). Clamp before it reaches layout.
    val dynamicTopInset = animatedTopInset.coerceAtLeast(0.dp)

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
    val siteOnBar = if (siteChrome?.lightStatusIcons == true) Color(0xFF1B1B1B) else Color.White
    // While the tint is visible the single rounded header band owns the colour
    // and the floating bar rides on it transparently: one surface, one colour.
    val tintActive = statusTint.alpha > 0.01f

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

        Box(Modifier.fillMaxSize()) {
        androidx.compose.runtime.key(rendererRecovery) {
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = dynamicTopInset)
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
                    setOnScrollChangeListener { _, _, scrollY, _, _ ->
                        topInsetCollapsed = scrollY > 24
                    }
                    // Reload is only triggered from the three-dot menu; a vertical
                    // swipe must never overscroll or reload the page.
                    overScrollMode = android.view.View.OVER_SCROLL_NEVER
                    webViewClient = object : WebViewClient() {
                        /**
                         * Keep http(s) navigation inside the in-app browser;
                         * hand external schemes (mailto:, tel:, market:, app
                         * links…) to their installed app instead of showing
                         * WebView's ERR_UNKNOWN_URL_SCHEME page.
                         */
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: android.webkit.WebResourceRequest?,
                        ): Boolean {
                            val uri = request?.url ?: return false
                            val scheme = uri.scheme?.lowercase().orEmpty()
                            if (scheme == "http" || scheme == "https" ||
                                scheme == "about" || scheme == "javascript"
                            ) return false
                            return runCatching {
                                val intent = if (scheme == "intent") {
                                    Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME).apply {
                                        addCategory(Intent.CATEGORY_BROWSABLE)
                                        component = null
                                        selector = null
                                    }
                                } else {
                                    Intent(Intent.ACTION_VIEW, uri)
                                }
                                context.startActivity(intent)
                                true
                            }.getOrDefault(true)
                        }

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
                            refreshing = false
                            val target = finishedUrl ?: currentUrl
                            currentUrl = target
                            sniff.pageUrl = target
                            view?.evaluateJavascript(SITE_CHROME_SCRIPT, null)
                            CookieManager.getInstance().flush()
                            viewModel.onPageFinished(target, view?.title)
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
                            sniff.pageTitle = title?.takeIf { it.isNotBlank() }
                        }
                    }
                    // The bridge only receives three short strings (theme/top/scheme),
                    // so a hostile page has no path to app data through it.
                    addJavascriptInterface(
                        SiteThemeBridge(this) { chrome -> siteChrome = chrome },
                        "KarrarTheme",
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

        // Site-coloured band under the address bar with softly rounded bottom
        // corners; the loading progress rides inside its bottom edge where it is
        // clearly visible instead of hiding behind the bar.
        val loading = refreshing || pageProgress in 1..99
        val bandAccent = if (tintActive) siteOnBar else MaterialTheme.colorScheme.primary
        androidx.compose.material3.Surface(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(top = statusBarsTop() + browserBarHeight - 2.dp),
            shape = RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp),
            color = if (tintActive) statusTint.copy(alpha = 0.96f)
                else MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.96f),
        ) {
            Column {
                if (loading) {
                    LinearWavyProgressIndicator(
                        progress = { if (pageProgress in 1..99) pageProgress / 100f else 0.35f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp),
                        color = bandAccent,
                        trackColor = bandAccent.copy(alpha = 0.18f),
                    )
                }
                Spacer(Modifier.height(if (loading) 8.dp else 10.dp))
            }
        }

        FloatingTopBar(
            title = runCatching { android.net.Uri.parse(currentUrl).host }.getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: stringResource(R.string.home_open_browser),
            subtitle = currentUrl,
            pill = true,
            navigationIcon = {
                com.karrar.downloadmanager.core.designsystem.TooltipIconButton(
                    tooltip = stringResource(R.string.close),
                    onClick = onBack,
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.close),
                    )
                }
            },
            actions = {
                BrowserActionsMenu(
                    currentUrl = currentUrl,
                    title = sniff.pageTitle ?: runCatching { android.net.Uri.parse(currentUrl).host }.getOrNull().orEmpty(),
                    onReload = {
                        refreshing = true
                        webViewHolder[0]?.reload()
                    },
                    onOpenHistory = onOpenHistory,
                    onNotice = { menuNotice = it },
                    linkCopiedText = linkCopiedText,
                    noSourceLinkText = stringResource(R.string.no_source_link),
                )
            },
            modifier = Modifier.align(Alignment.TopCenter),
            containerColor = if (tintActive) statusTint.copy(alpha = 0.96f) else null,
            onContainerColor = if (tintActive) siteOnBar else null,
            seamlessTint = false,
        )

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
                    val videos = m.formats.count { it.kind == com.karrar.downloadmanager.core.model.MediaKind.VIDEO }
                    val images = m.formats.count { it.kind == com.karrar.downloadmanager.core.model.MediaKind.IMAGE }
                    val audios = m.formats.count { it.kind == com.karrar.downloadmanager.core.model.MediaKind.AUDIO }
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
            ExtendedFloatingActionButton(
                onClick = {
                    onRequestNotifications()
                    if (media != null) viewModel.openSheet() else viewModel.detectNow(currentUrl)
                },
                icon = { Icon(Icons.Filled.Download, contentDescription = null) },
                text = {
                    Text(
                        text = downloadLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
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
    onReload: () -> Unit,
    onOpenHistory: () -> Unit,
    onNotice: (String) -> Unit,
    linkCopiedText: String,
    noSourceLinkText: String,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    val hasSource = currentUrl.isNotBlank() && currentUrl.startsWith("http")

    androidx.compose.foundation.layout.Box {
        com.karrar.downloadmanager.core.designsystem.TooltipIconButton(
            tooltip = stringResource(R.string.download_actions),
            onClick = { expanded = true },
        ) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.download_actions))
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
                text = stringResource(R.string.open_source_link),
                icon = Icons.AutoMirrored.Filled.OpenInNew,
                enabled = hasSource,
                onClick = {
                    expanded = false
                    if (hasSource) {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(currentUrl)))
                        }.onFailure {
                            onNotice(noSourceLinkText)
                        }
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


