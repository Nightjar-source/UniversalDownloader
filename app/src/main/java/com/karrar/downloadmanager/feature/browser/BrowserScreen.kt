package com.karrar.downloadmanager.feature.browser

import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.unit.Dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.karrar.downloadmanager.R
import com.karrar.downloadmanager.core.designsystem.FloatingTopBar
import com.karrar.downloadmanager.core.designsystem.errorLabel
import com.karrar.downloadmanager.core.designsystem.navigationBarsBottom
import com.karrar.downloadmanager.core.designsystem.statusBarsTop
import com.karrar.downloadmanager.feature.home.FormatPickerSheet

/**
 * In-app browser with live content detection. The WebView is intentionally the
 * only View: everything around it is Compose, including the floating top bar,
 * the detection progress, the download FAB and the shared format sheet.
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
    var pageProgress by remember { mutableIntStateOf(0) }
    val webViewHolder = remember { arrayOfNulls<WebView>(1) }
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val browserTopInset: Dp = statusBarsTop() + 80.dp
    val browserBottomInset: Dp = navigationBarsBottom() + 24.dp +
        (if (media != null) 88.dp else 0.dp) +
        (if (detecting) 44.dp else 0.dp)
    val detectedMessage = if (media != null) {
        stringResource(R.string.browser_media_found)
    } else {
        ""
    }
    val errorMessage = error?.let { errorLabel(it) } ?: ""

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
                .padding(top = browserTopInset, bottom = browserBottomInset),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = true
                    settings.loadsImagesAutomatically = true
                    webViewClient = object : WebViewClient() {
                        override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                            pageProgress = 4
                        }

                        override fun onPageFinished(view: WebView?, finishedUrl: String?) {
                            pageProgress = 100
                            val target = finishedUrl ?: currentUrl
                            currentUrl = target
                            viewModel.onPageFinished(target)
                        }
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            pageProgress = newProgress
                        }
                    }
                    loadUrl(url)
                    webViewHolder[0] = this
                }
            },
            update = { /* navigation is driven by the WebView itself */ },
            onRelease = { view ->
                view.stopLoading()
                view.loadUrl("about:blank")
                view.clearHistory()
                view.removeAllViews()
                view.destroy()
                webViewHolder[0] = null
            },
        )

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
        )

        if (media != null) {
            ExtendedFloatingActionButton(
                onClick = {
                    onRequestNotifications()
                    viewModel.openSheet()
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
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(16.dp),
            )
        }

        if (detecting) {
            PageStatusChip(
                text = stringResource(R.string.browser_detecting),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 24.dp),
            )
        } else if (media != null && detectedMessage.isNotBlank()) {
            PageStatusChip(
                text = detectedMessage,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 24.dp),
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

@Composable
private fun PageStatusChip(text: String, modifier: Modifier = Modifier) {
    androidx.compose.material3.Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 3.dp,
        shadowElevation = 3.dp,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}
