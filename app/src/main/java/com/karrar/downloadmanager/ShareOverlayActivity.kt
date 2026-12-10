package com.karrar.downloadmanager

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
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
import com.karrar.downloadmanager.core.designsystem.AppTheme
import com.karrar.downloadmanager.core.designsystem.FetchingSheet
import com.karrar.downloadmanager.core.designsystem.LiquidMotion
import com.karrar.downloadmanager.core.designsystem.errorLabel
import com.karrar.downloadmanager.core.model.AppError
import com.karrar.downloadmanager.core.model.MediaFormat
import com.karrar.downloadmanager.core.model.MediaInfo
import com.karrar.downloadmanager.core.model.Outcome
import com.karrar.downloadmanager.feature.home.FormatPickerSheet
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
    private var sharedInfo by mutableStateOf<MediaInfo?>(null)
    private var phase by mutableStateOf(SharePhase.WORKING)
    private var failure: AppError? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as KarrarDownloadApp).container
        val url = extractSharedUrl(intent)

        if (url == null) {
            phase = SharePhase.NO_LINK
            Toast.makeText(this, R.string.share_overlay_no_link, Toast.LENGTH_SHORT).show()
            finish()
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
                    )
                } else {
                    ShareOverlayCard(
                        phase = phase,
                        failure = failure,
                        icon = painterResource(R.drawable.ic_app_foreground_transparent),
                        onClose = { finish() },
                    )
                }
            }
        }

        lifecycleScope.launch {
            val result = try {
                container.linkAnalyzer.analyze(url)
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
            Toast.makeText(this, R.string.no_formats, Toast.LENGTH_SHORT).show()
            return
        }
        lifecycleScope.launch {
            when (val outcome = container.downloadManager.enqueueAll(info, formats)) {
                is Outcome.Success -> {
                    Toast.makeText(
                        this@ShareOverlayActivity,
                        R.string.share_overlay_working,
                        Toast.LENGTH_SHORT,
                    ).show()
                    finish()
                }
                is Outcome.Failure -> {
                    Toast.makeText(
                        this@ShareOverlayActivity,
                        errorText(outcome.error),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        }
    }

    /** Plain-text resource lookup outside composition, for the Toast only. */
    private fun errorText(error: AppError): String = when (error) {
        AppError.Duplicate -> getString(R.string.error_duplicate)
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
    onClose: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        // Same quarter-screen fetching sheet as Home and the browser: one look
        // for "we are reading the link", wherever the request started. It rises
        // and settles with the shared liquid springs, and cross-fades into the
        // result card instead of being swapped in one frame.
        AnimatedVisibility(
            visible = phase == SharePhase.WORKING,
            enter = LiquidMotion.sheetEnter(),
            exit = LiquidMotion.sheetExit(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(Modifier.fillMaxSize()) {
                FetchingSheet(
                    title = stringResource(R.string.fetching_formats_title),
                    subtitle = stringResource(R.string.fetching_formats_subtitle),
                    icon = icon,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .fillMaxHeight(0.25f),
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
                            Spacer(Modifier.height(4.dp))
                            TextButton(
                                onClick = onClose,
                                modifier = Modifier.align(Alignment.End),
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
