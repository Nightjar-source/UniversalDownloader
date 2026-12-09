package com.karrar.downloadmanager

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.karrar.downloadmanager.core.designsystem.BidiText
import com.karrar.downloadmanager.core.designsystem.errorLabel
import com.karrar.downloadmanager.core.model.AppError
import com.karrar.downloadmanager.core.model.MediaInfo
import com.karrar.downloadmanager.core.model.Outcome
import com.karrar.downloadmanager.feature.home.preferredDownloadFormats
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The share sheet target for text links.
 *
 * It is a translucent, dimless floating card over the app the user shared from:
 * no main UI, no navigation, no task in Recents. The link is analyzed and the
 * best video/audio/image choices are queued immediately; the card reports the
 * real outcome and closes itself. A share that carries no URL closes at once.
 */
class ShareOverlayActivity : ComponentActivity() {
    private var phase by mutableStateOf(SharePhase.WORKING)
    private var queuedTitle: String? = null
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

        Toast.makeText(this, R.string.share_overlay_working, Toast.LENGTH_SHORT).show()

        setContent {
            AppTheme(settings = container.settingsRepository.settings) {
                ShareOverlayCard(
                    phase = phase,
                    title = queuedTitle,
                    failure = failure,
                    icon = painterResource(R.drawable.ic_app_foreground_transparent),
                    onClose = { finish() },
                )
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
                is Outcome.Success -> queue(result.value, container)
                is Outcome.Failure -> {
                    failure = result.error
                    phase = SharePhase.FAILED
                }
            }
            if (phase != SharePhase.WORKING) {
                delay(1400)
                finish()
            }
        }
    }

    private suspend fun queue(info: MediaInfo, container: AppContainer) {
        val formats = preferredDownloadFormats(info)
        if (formats.isEmpty()) {
            failure = AppError.Engine(getString(R.string.no_formats))
            phase = SharePhase.FAILED
            return
        }
        when (val outcome = container.downloadManager.enqueueAll(info, formats)) {
            is Outcome.Success -> {
                queuedTitle = info.title
                phase = SharePhase.QUEUED
                Toast.makeText(this, R.string.download_added, Toast.LENGTH_SHORT).show()
            }
            is Outcome.Failure -> {
                failure = outcome.error
                phase = SharePhase.FAILED
                Toast.makeText(this, errorText(outcome.error), Toast.LENGTH_SHORT).show()
            }
        }
    }

    /** Plain-text resource lookup outside composition, for the Toast only. */
    private fun errorText(error: AppError): String = when (error) {
        AppError.Duplicate -> getString(R.string.error_duplicate)
        else -> getString(R.string.error_unknown)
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

private enum class SharePhase { WORKING, QUEUED, FAILED, NO_LINK }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ShareOverlayCard(
    phase: SharePhase,
    title: String?,
    failure: AppError?,
    icon: Painter,
    onClose: () -> Unit,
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
                                SharePhase.QUEUED -> stringResource(R.string.download_added)
                                SharePhase.FAILED -> errorLabel(failure)
                                SharePhase.NO_LINK -> stringResource(R.string.share_overlay_no_link)
                                SharePhase.WORKING -> stringResource(R.string.share_overlay_working)
                            },
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (phase == SharePhase.QUEUED && !title.isNullOrBlank()) {
                            BidiText(
                                text = title,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                    if (phase == SharePhase.WORKING) {
                        LoadingIndicator(
                            modifier = Modifier.size(36.dp),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                if (phase == SharePhase.FAILED ||
                    phase == SharePhase.NO_LINK
                ) {
                    Spacer(Modifier.height(4.dp))
                    TextButton(
                        onClick = onClose,
                        modifier = Modifier.align(Alignment.End),
                    ) {
                        Text(stringResource(R.string.close))
                    }
                }
            }
        }
    }
}



