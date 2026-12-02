package com.universaldownloader.poc.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.universaldownloader.poc.engine.PocMediaInfo
import java.util.Locale

/**
 * Standalone PoC screen: link → Analyze → real title/thumbnail/qualities →
 * Download → measured progress → saved file → playback. Every value shown here
 * originates from an engine result; there is no placeholder data.
 */
@Composable
fun PocScreen(viewModel: PocViewModel) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var exoPlayer by remember { mutableStateOf<ExoPlayer?>(null) }
    var previewPlayer by remember { mutableStateOf<ExoPlayer?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            exoPlayer?.release()
            exoPlayer = null
            previewPlayer?.release()
            previewPlayer = null
        }
    }
    LaunchedEffect(state.phase) {
        if (state.phase != PocViewModel.Phase.DONE) {
            exoPlayer?.release()
            exoPlayer = null
        }
    }

    // Immediate, real-status notifications (no fabricated messages).
    LaunchedEffect(state.error) {
        state.error?.let { message ->
            snackbarHostState.showSnackbar("Error: ${message.take(160)}")
        }
    }
    LaunchedEffect(state.phase) {
        if (state.phase == PocViewModel.Phase.DONE) {
            snackbarHostState.showSnackbar("Download complete — file saved")
        }
    }
    LaunchedEffect(state.engineInitError) {
        state.engineInitError?.let { message ->
            snackbarHostState.showSnackbar("Engine init: ${message.take(120)}")
        }
    }

    // Inline video preview from the engine-reported direct URL, BEFORE download.
    // Only shown when the engine actually exposes a playable http(s) URL.
    val previewUrl = state.info?.formats
        ?.firstOrNull { it.id == state.selectedFormatId }
        ?.directUrl
    LaunchedEffect(previewUrl, state.phase) {
        previewPlayer?.release()
        previewPlayer = null
        if (state.phase == PocViewModel.Phase.READY && previewUrl != null) {
            previewPlayer = ExoPlayer.Builder(context).build().also { player ->
                player.setMediaItem(MediaItem.fromUri(previewUrl))
                player.prepare()
                player.playWhenReady = false // user starts playback from controls
            }
        }
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbarHostState) }) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
                    // Single IME application, placed BEFORE verticalScroll.
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Media Extraction PoC",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                )
                EngineStatusRow(state)

                OutlinedTextField(
                    value = state.urlInput,
                    onValueChange = viewModel::onUrlChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Public media link") },
                    placeholder = { Text("https://…") },
                    singleLine = true,
                    enabled = !state.busy || state.phase == PocViewModel.Phase.DOWNLOADING,
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = viewModel::analyze,
                        enabled = !state.busy,
                        shape = MaterialTheme.shapes.extraLarge,
                    ) {
                        if (state.phase == PocViewModel.Phase.ANALYZING) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Analyzing…")
                        } else {
                            Text("Analyze")
                        }
                    }
                    if (state.phase == PocViewModel.Phase.READY ||
                        state.phase == PocViewModel.Phase.DONE
                    ) {
                        OutlinedButton(
                            onClick = viewModel::reset,
                            enabled = !state.busy,
                            shape = MaterialTheme.shapes.extraLarge,
                        ) {
                            Text("Clear")
                        }
                    }
                }

                state.error?.let { message ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                        ),
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Text(
                                text = message,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            TextButton(
                                onClick = viewModel::clearError,
                                shape = MaterialTheme.shapes.medium,
                            ) {
                                Text("Dismiss")
                            }
                        }
                    }
                }

                when (state.phase) {
                    PocViewModel.Phase.INITIALIZING -> StatusLine("Initializing yt-dlp runtime…")

                    PocViewModel.Phase.ANALYZING -> StatusLine("Fetching metadata and formats…")

                    PocViewModel.Phase.READY,
                    PocViewModel.Phase.DOWNLOADING,
                    PocViewModel.Phase.DONE,
                    -> state.info?.let { info ->
                        MediaCard(
                            info = info,
                            thumbnail = state.thumbnail,
                            thumbnailLoading = state.thumbnailLoading,
                            selectedFormatId = state.selectedFormatId,
                            onSelectFormat = viewModel::selectFormat,
                        )
                    }

                    else -> Unit
                }

                if (state.phase == PocViewModel.Phase.READY) {
                    // Primary action: filled button with expressive size contrast.
                    Button(
                        onClick = viewModel::download,
                        enabled = state.selectedFormatId != null,
                        shape = MaterialTheme.shapes.extraLarge,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp),
                    ) {
                        Text("Download", style = MaterialTheme.typography.titleMedium)
                    }
                    previewPlayer?.let { player ->
                        Text(
                            text = "Preview (from engine's direct URL)",
                            style = MaterialTheme.typography.labelMedium,
                        )
                        PlayerViewContainer(player)
                    }
                }

                if (state.phase == PocViewModel.Phase.DOWNLOADING) {
                    ProgressCard(
                        percent = state.progress?.percent,
                        etaSeconds = state.progress?.etaSeconds,
                        onCancel = viewModel::cancelDownload,
                    )
                }

                if (state.phase == PocViewModel.Phase.DONE) {
                    state.downloadedFile?.let { file ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            ),
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Saved", style = MaterialTheme.typography.labelMedium)
                                Text(
                                    text = file.absolutePath,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${file.length()} bytes",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            if (exoPlayer == null) {
                                                exoPlayer = ExoPlayer.Builder(context).build().also { player ->
                                                    player.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
                                                    player.prepare()
                                                    player.playWhenReady = true
                                                }
                                            }
                                        },
                                        shape = MaterialTheme.shapes.extraLarge,
                                    ) {
                                        Text(if (exoPlayer == null) "Play" else "Playing…")
                                    }
                                    OutlinedButton(
                                        onClick = viewModel::reset,
                                        shape = MaterialTheme.shapes.extraLarge,
                                    ) {
                                        Text("New link")
                                    }
                                }
                                exoPlayer?.let { player ->
                                    PlayerViewContainer(player)
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                StatusLine(
                    "Engine: yt-dlp ${if (state.ytDlpReady) "ready" else "unavailable"}" +
                        " · downloads: ${viewModel.destinationDir.absolutePath}",
            )
        }
    }
}

@Composable
private fun EngineStatusRow(state: PocViewModel.PocUiState) {
    val text = when {
        state.phase == PocViewModel.Phase.INITIALIZING -> "Starting engine…"
        state.ytDlpReady -> "yt-dlp runtime ready (Approach A)"
        else -> "yt-dlp unavailable — direct links only"
    }
    val color = if (state.ytDlpReady) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.tertiary
    }
    Text(text = text, color = color, style = MaterialTheme.typography.labelLarge)
    state.engineInitError?.let { err ->
        Text(
            text = "Init note: $err",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun StatusLine(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun MediaCard(
    info: PocMediaInfo,
    thumbnail: android.graphics.Bitmap?,
    thumbnailLoading: Boolean,
    selectedFormatId: String?,
    onSelectFormat: (String) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                when {
                    thumbnail != null -> Image(
                        bitmap = thumbnail.asImageBitmap(),
                        contentDescription = "Thumbnail",
                        modifier = Modifier
                            .size(120.dp)
                            .clip(MaterialTheme.shapes.large),
                    )
                    thumbnailLoading -> Box(
                        Modifier
                            .size(120.dp),
                        contentAlignment = Alignment.Center,
                    ) { CircularProgressIndicator(Modifier.size(24.dp)) }
                    else -> Box(
                        Modifier.size(120.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("No thumbnail", style = MaterialTheme.typography.labelSmall)
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = info.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (info.durationSeconds > 0) {
                        Text(
                            text = "Duration: ${formatDuration(info.durationSeconds)}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    info.uploader?.let {
                        Text(
                            text = "Uploader: $it",
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    info.extractor?.let {
                        Text(
                            text = "Source: $it",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }

            HorizontalDivider()
            Text("Available qualities (${info.formats.size})", style = MaterialTheme.typography.labelLarge)

            Column(
                modifier = Modifier
                    .heightIn(max = 300.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                info.formats.forEach { format ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = format.id == selectedFormatId,
                            onClick = { onSelectFormat(format.id) },
                        )
                        Column {
                            Text(
                                text = format.label,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "id: ${format.id}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgressCard(
    percent: Float?,
    etaSeconds: Long?,
    onCancel: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (percent == null) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                )
                Text("Downloading… (progress not yet reported)", style = MaterialTheme.typography.bodySmall)
            } else {
                LinearProgressIndicator(
                    progress = { (percent / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                )
                val eta = etaSeconds?.let { " · ETA ${formatDuration(it.toInt())}" } ?: ""
                Text(
                    text = String.format(Locale.US, "%.1f%%%s", percent, eta),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            OutlinedButton(
                onClick = onCancel,
                shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Cancel")
            }
        }
    }
}

@Composable
private fun PlayerViewContainer(player: ExoPlayer) {
    // Semantic containment for the video surface: tonal role + M3 shape,
    // not a raw rectangular block over the content.
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.extraLarge),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.extraLarge,
    ) {
        androidx.compose.ui.viewinterop.AndroidView(
            factory = { viewContext ->
                PlayerView(viewContext).apply {
                    this.player = player
                    useController = true
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp),
        )
    }
}

private fun formatDuration(seconds: Int): String {
    val total = seconds.coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%d:%02d", m, s)
}
