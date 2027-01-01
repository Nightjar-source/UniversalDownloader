package com.karrar.downloadmanager

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.karrar.downloadmanager.core.download.FastMediaResolver
import com.karrar.downloadmanager.core.designsystem.AppNoticeBar
import com.karrar.downloadmanager.core.designsystem.AppTheme
import com.karrar.downloadmanager.core.designsystem.FetchingSheet
import com.karrar.downloadmanager.core.designsystem.LiquidMotion
import com.karrar.downloadmanager.core.designsystem.errorLabel
import com.karrar.downloadmanager.core.model.AppError
import com.karrar.downloadmanager.core.model.MediaFormat
import com.karrar.downloadmanager.core.model.MediaInfo
import com.karrar.downloadmanager.core.model.Outcome
import com.karrar.downloadmanager.core.model.mayRequireLogin
import com.karrar.downloadmanager.feature.home.FormatPickerSheet
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The share sheet target for text links.
 *
 * It is a translucent, dimless floating surface over the app the user shared
 * from: no main UI, no navigation, no task in Recents. After reading the public
 * page, it shows the shared [FormatPickerSheet]. Nothing is queued until the
 * user chooses a format or explicitly presses a download-all button. A share
 * that carries no URL closes at once. Analysis failures are reported, not hidden.
 */
class ShareOverlayActivity : ComponentActivity() {
    private lateinit var container: AppContainer
    private var sharedInfo by mutableStateOf<MediaInfo?>(null)
    private var phase by mutableStateOf(SharePhase.WORKING)
    private var notice by mutableStateOf<String?>(null)
    private var failure: AppError? = null
    private var lastOnline by mutableStateOf<Boolean?>(null)
    private var analysisJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        container = (application as KarrarDownloadApp).container
        val url = extractSharedUrl(intent)

        if (url == null) {
            phase = SharePhase.NO_LINK
            setContent {
                AppTheme(settings = container.settingsRepository.settings) {
                    AppNoticeBar(
                        message = getString(R.string.share_overlay_no_link),
                        onDismiss = { finish() },
                    )
                }
            }
            return
        }

        setContent {
            AppTheme(settings = container.settingsRepository.settings) {
                val info = sharedInfo
                if (info != null) {
                    FormatPickerSheet(
                        info = info,
                        onDismiss = { finish() },
                        onDownload = { format ->
                            enqueueSelected(container, info, listOf(format))
                        },
                        onDownloadAll = { formats ->
                            enqueueSelected(container, info, formats)
                        },
                        onDownloadPlaylist = {
                            enqueuePlaylist(container, info)
                        },
                    )
                } else {
                    ShareOverlayCard(
                        phase = phase,
                        failure = failure,
                        icon = painterResource(R.drawable.ic_app_foreground_transparent),
                        onSignIn = {
                            container.mainViewModel.openBrowser(url)
                            startActivity(
                                Intent(this@ShareOverlayActivity, MainActivity::class.java).apply {
                                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                                }
                            )
                            finish()
                        },
                        onClose = { finish() },
                    )
                }
                val sheetHost by com.karrar.downloadmanager.core.designsystem.AppNotices.sheetHost.collectAsState()
                if (sheetHost) {
                    // The format sheet hosts the one global notice in its own
                    // window; forward share feedback there instead of a Popup
                    // that would be buried under the sheet.
                    LaunchedEffect(notice) {
                        val text = notice ?: return@LaunchedEffect
                        com.karrar.downloadmanager.core.designsystem.AppNotices.show(text)
                        notice = null
                    }
                } else {
                    AppNoticeBar(message = notice, onDismiss = { notice = null })
                }
            }
        }

        observeConnection(url)
        startAnalysis(url)
    }

    /**
     * Announces a drop/restore while the share card is open, and retries a
     * share that failed only because the device was offline.
     */
    private fun observeConnection(url: String) {
        lifecycleScope.launch {
            container.networkMonitor.status.collect { status ->
                val previous = lastOnline
                lastOnline = status.online
                if (previous == null || previous == status.online) return@collect
                notice = getString(
                    if (status.online) R.string.network_online_notice
                    else R.string.network_offline_notice,
                )
                if (status.online && phase == SharePhase.FAILED && failure == AppError.Network) {
                    startAnalysis(url)
                }
            }
        }
    }

    private fun startAnalysis(url: String) {
        // Sharing from a phone that is already offline must say so instead of
        // leaving the overlay spinning until a request times out.
        if (!container.networkMonitor.isOnlineNow()) {
            sharedInfo = null
            phase = SharePhase.FAILED
            failure = AppError.Network
            notice = getString(R.string.network_offline_notice)
            return
        }
        phase = SharePhase.WORKING
        failure = null
        sharedInfo = null
        analysisJob?.cancel()
        analysisJob = lifecycleScope.launch {
            // Fast page pass, full engine chain and (when needed) the WebView
            // sniffer run together; a playable result opens the picker at once
            // and a richer late result updates the same sheet in place.
            val resolver = FastMediaResolver(
                analyzer = container.linkAnalyzer,
                sniff = { link -> container.webViewSniffer.sniff(link) },
            )
            var published: MediaInfo? = null
            val result = try {
                resolver.resolve(url) { info ->
                    if (published == null || info.formats.size >= (published?.formats?.size ?: 0)) {
                        published = info
                        sharedInfo = info
                    }
                }
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                Outcome.Failure(
                    AppError.Engine(
                        com.karrar.downloadmanager.core.security.EngineErrorText
                            .sanitize(t, "share link analysis failed")
                    )
                )
            }
            when (result) {
                is Outcome.Success -> {
                    if (result.value.formats.isEmpty()) {
                        failure = AppError.Engine(getString(R.string.no_formats))
                        phase = SharePhase.FAILED
                    } else {
                        sharedInfo = result.value
                    }
                }
                is Outcome.Failure -> {
                    failure = result.error
                    phase = SharePhase.FAILED
                }
            }
        }
    }

    private fun enqueueSelected(
        container: AppContainer,
        info: MediaInfo,
        formats: List<MediaFormat>,
    ) {
        if (formats.isEmpty()) {
            notice = getString(R.string.no_formats)
            return
        }
        lifecycleScope.launch {
            when (val outcome = container.downloadManager.enqueueAll(info, formats)) {
                is Outcome.Success -> {
                    // Show our in-app notice; the user dismisses to close.
                    notice = getString(R.string.share_overlay_working)
                }
                is Outcome.Failure -> {
                    notice = errorText(outcome.error)
                }
            }
        }
    }

    private fun enqueuePlaylist(container: AppContainer, info: MediaInfo) {
        if (info.playlistEntries.isEmpty()) {
            notice = getString(R.string.no_formats)
            return
        }
        lifecycleScope.launch {
            when (val outcome = container.downloadManager.enqueuePlaylist(info)) {
                is Outcome.Success -> notice = getString(R.string.share_overlay_working)
                is Outcome.Failure -> notice = errorText(outcome.error)
            }
        }
    }

    /** Plain-text resource lookup outside composition, for the Toast only. */
    private fun errorText(error: AppError): String = when (error) {
        is AppError.Duplicate -> error.label?.takeIf { it.isNotBlank() }
            ?.let { getString(R.string.error_duplicate_format, it) }
            ?: getString(R.string.error_duplicate)
        AppError.Network -> getString(R.string.error_network)
        AppError.UnsupportedScheme -> getString(R.string.error_unsupported_scheme)
        AppError.InvalidHost -> getString(R.string.error_invalid_host)
        AppError.BlockedHost -> getString(R.string.error_blocked_host)
        AppError.PlatformUnavailable -> getString(R.string.error_platform_unavailable)
        AppError.DirectOnly -> getString(R.string.error_direct_only)
        is AppError.Http -> getString(R.string.error_http, error.code)
        AppError.Timeout -> getString(R.string.error_timeout)
        AppError.FileError -> getString(R.string.error_file)
        AppError.LowStorage -> getString(R.string.error_low_storage)
        AppError.Oversize -> getString(R.string.error_oversize)
        AppError.Interrupted -> getString(R.string.state_failed)
        AppError.Unknown -> getString(R.string.error_unknown)
        AppError.WifiRequired -> getString(R.string.error_wifi_required)
        is AppError.Engine -> error.reason.ifBlank { getString(R.string.error_engine) }
        is AppError.Message -> error.text
    }

    private fun extractSharedUrl(intent: Intent?): String? {
        val text = intent?.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
            ?: intent?.getStringExtra(Intent.EXTRA_TEXT)
            ?: intent?.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
            ?: intent?.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT_READONLY)?.toString()
        val url = HTTP_URL.find(text.orEmpty())?.value
            ?.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '}', '"', '\'')
        return url?.takeIf { it.startsWith("http", ignoreCase = true) }
    }

    private companion object {
        val HTTP_URL = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)
    }
}

private enum class SharePhase { WORKING, FAILED, NO_LINK }

@Composable
private fun ShareOverlayCard(
    phase: SharePhase,
    failure: AppError?,
    icon: Painter,
    onSignIn: () -> Unit,
    onClose: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        // The same centred fetching card as Home and the browser: one look for
        // "we are reading the link", wherever the request started. It grows out
        // of its own centre with the shared liquid springs, and cross-fades into
        // the result card instead of being swapped in one frame.
        AnimatedVisibility(
            visible = phase == SharePhase.WORKING,
            enter = LiquidMotion.popEnter(),
            exit = LiquidMotion.popExit(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(Modifier.fillMaxSize()) {
                FetchingSheet(
                    title = stringResource(R.string.fetching_formats_title),
                    subtitle = stringResource(R.string.fetching_formats_subtitle),
                    icon = icon,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }

        AnimatedVisibility(
            visible = phase != SharePhase.WORKING,
            enter = LiquidMotion.popEnter(),
            exit = LiquidMotion.popExit(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    modifier = Modifier.widthIn(max = 360.dp),
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 6.dp,
                    shadowElevation = 12.dp,
                ) {
                    Column(Modifier.padding(20.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Surface(
                                shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(52.dp),
                            ) {
                                androidx.compose.foundation.Image(
                                    painter = icon,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(MaterialTheme.shapes.large)
                                        .padding(10.dp),
                                )
                            }
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = when (phase) {
                                        SharePhase.FAILED -> errorLabel(failure)
                                        SharePhase.NO_LINK -> stringResource(R.string.share_overlay_no_link)
                                        SharePhase.WORKING -> stringResource(R.string.share_overlay_working)
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                // No extra hint here; title + spinner keep the card compact.
                            }
                        }
                        if (phase == SharePhase.FAILED || phase == SharePhase.NO_LINK) {
                            Spacer(Modifier.height(8.dp))
                            val needsLogin = phase == SharePhase.FAILED &&
                                failure?.mayRequireLogin() == true
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (needsLogin) {
                                    androidx.compose.material3.Button(
                                        shapes = androidx.compose.material3.ButtonDefaults.shapes(),
                                        onClick = onSignIn,
                                    ) {
                                        Text(
                                            text = stringResource(R.string.share_overlay_sign_in),
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }
                                TextButton(
                                    shapes = androidx.compose.material3.ButtonDefaults.shapes(),
                                    onClick = onClose,
                                ) {
                                    Icon(
                                        Icons.Filled.Close,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(stringResource(R.string.close), maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
