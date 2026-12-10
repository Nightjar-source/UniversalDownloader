package com.karrar.downloadmanager.feature.download

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.karrar.downloadmanager.R
import com.karrar.downloadmanager.core.designsystem.BidiText
import com.karrar.downloadmanager.core.designsystem.FetchingSheet
import com.karrar.downloadmanager.core.designsystem.FloatingTopBar
import com.karrar.downloadmanager.core.designsystem.LiquidMotion
import com.karrar.downloadmanager.core.designsystem.ResolutionBadge
import com.karrar.downloadmanager.core.designsystem.errorLabel
import com.karrar.downloadmanager.core.designsystem.formatBytes
import com.karrar.downloadmanager.core.designsystem.formatEta
import com.karrar.downloadmanager.core.designsystem.formatSpeed
import com.karrar.downloadmanager.core.designsystem.listBottomInset
import com.karrar.downloadmanager.core.designsystem.listTopInset
import com.karrar.downloadmanager.core.model.DownloadItem
import com.karrar.downloadmanager.core.model.DownloadState
import com.karrar.downloadmanager.feature.home.FormatPickerSheet

@Composable
fun DownloadsScreen(
    viewModel: DownloadsViewModel,
    onRequestNotifications: () -> Unit,
) {
    val items by viewModel.items.collectAsState()
    val message by viewModel.message.collectAsState()
    val redownloadLoading by viewModel.redownloadLoading.collectAsState()
    val redownloadMedia by viewModel.redownloadMedia.collectAsState()
    val context = LocalContext.current
    // Resolve the string during composition so lint (and the running activity)
    // get a configuration-aware value instead of a stale context lookup.
    val messageText = message?.let { stringResource(it) }

    LaunchedEffect(messageText) {
        val text = messageText ?: return@LaunchedEffect
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
        viewModel.clearMessage()
    }

    Box(Modifier.fillMaxSize()) {
        if (items.isEmpty()) {
            Text(
                text = stringResource(R.string.downloads_empty),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 32.dp),
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 340.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = listTopInset() + 12.dp,
                    bottom = listBottomInset(withNavigationBar = true),
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(items, key = { it.id }) { item ->
                    DownloadRow(item, viewModel)
                }
            }
        }

        FloatingTopBar(
            title = stringResource(R.string.downloads_title),
            modifier = Modifier.align(Alignment.TopCenter),
        )

        AnimatedVisibility(
            visible = redownloadLoading,
            enter = LiquidMotion.sheetEnter(),
            exit = LiquidMotion.sheetExit(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            FetchingSheet(
                title = stringResource(R.string.fetching_formats_title),
                subtitle = stringResource(R.string.fetching_formats_subtitle),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    if (redownloadMedia != null) {
        FormatPickerSheet(
            info = redownloadMedia!!,
            onDismiss = viewModel::closeRedownload,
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
private fun DownloadRow(item: DownloadItem, viewModel: DownloadsViewModel) {
    Card(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                BidiText(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                DownloadActionsMenu(item, viewModel)
            }

            // Quality tier first, numeric resolution in a smaller font beside it.
            ResolutionBadge(item.width, item.height)

            val progress = item.progress
            val progressModifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            when (item.state) {
                DownloadState.COMPLETED,
                DownloadState.FAILED,
                DownloadState.CANCELLED,
                DownloadState.QUEUED,
                DownloadState.RESOLVING -> Unit
                DownloadState.PAUSED -> if (progress != null) {
                    LinearWavyProgressIndicator(progress = { progress }, modifier = progressModifier)
                }
                DownloadState.DOWNLOADING,
                DownloadState.MERGING -> if (progress != null) {
                    LinearWavyProgressIndicator(progress = { progress }, modifier = progressModifier)
                } else {
                    LinearWavyProgressIndicator(modifier = progressModifier)
                }
            }
            Spacer(Modifier.height(6.dp))

            val stateText = stringResource(stateLabel(item.state))
            val transferred = if (item.totalBytes != null) {
                "${formatBytes(item.bytesDownloaded)} / ${formatBytes(item.totalBytes!!)}"
            } else {
                formatBytes(item.bytesDownloaded)
            }
            val speedText = item.speedBps?.let { formatSpeed(it) }
            val etaText = item.etaSeconds?.let { stringResource(R.string.remaining, formatEta(it)) }
            val parts = listOfNotNull(stateText, transferred, speedText, etaText)
            Text(
                text = parts.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            item.error?.let {
                Text(
                    text = errorLabel(it),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            // All actions stay on one row and scroll horizontally: wrapping them
            // onto several lines used to squash the labels into unreadable
            // stumps on narrow phones.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when (item.state) {
                    DownloadState.DOWNLOADING, DownloadState.RESOLVING -> {
                        OutlinedButton(onClick = { viewModel.pause(item.id) }, shapes = ButtonDefaults.shapes()) {
                            ActionLabel(Icons.Filled.Pause, stringResource(R.string.pause))
                        }
                    }
                    DownloadState.PAUSED -> {
                        Button(onClick = { viewModel.resume(item.id) }, shapes = ButtonDefaults.shapes()) {
                            ActionLabel(Icons.Filled.PlayArrow, stringResource(R.string.resume))
                        }
                    }
                    DownloadState.FAILED -> {
                        Button(onClick = { viewModel.retry(item.id) }, shapes = ButtonDefaults.shapes()) {
                            ActionLabel(Icons.Filled.Replay, stringResource(R.string.retry))
                        }
                    }
                    else -> Unit
                }
                if (item.state != DownloadState.COMPLETED) {
                    OutlinedButton(onClick = { viewModel.cancel(item.id) }, shapes = ButtonDefaults.shapes()) {
                        ActionLabel(Icons.Filled.Close, stringResource(R.string.cancel))
                    }
                    OutlinedButton(onClick = { viewModel.stop(item.id) }, shapes = ButtonDefaults.shapes()) {
                        ActionLabel(Icons.Filled.Stop, stringResource(R.string.notification_stop))
                    }
                }
            }
        }
    }
}

/**
 * The ⋮ menu requested for every download: the source page, a quality change
 * that reuses the saved link, copy/share, and a removal that only forgets the
 * entry in the app (the exported file stays on the device). The menu expands
 * with the M3 Expressive dropdown motion and reverses on dismiss.
 */
@Composable
private fun DownloadActionsMenu(item: DownloadItem, viewModel: DownloadsViewModel) {
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }

    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(
                Icons.Filled.MoreVert,
                contentDescription = stringResource(R.string.download_actions),
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.open_source_link)) },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                onClick = {
                    expanded = false
                    openSource(context, item.sourceUrl)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.change_format)) },
                leadingIcon = { Icon(Icons.Filled.Tune, contentDescription = null) },
                onClick = {
                    expanded = false
                    viewModel.changeFormat(item)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.copy_link)) },
                leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                onClick = {
                    expanded = false
                    copySource(context, item.sourceUrl)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.share_link)) },
                leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                onClick = {
                    expanded = false
                    shareSource(context, item.sourceUrl, item.title)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.remove_from_app)) },
                leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                onClick = {
                    expanded = false
                    viewModel.delete(item.id)
                },
            )
        }
    }
}

private fun openSource(context: Context, url: String) {
    if (!hasSource(context, url)) return
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
    runCatching { context.startActivity(intent) }
        .onFailure { Toast.makeText(context, R.string.no_source_link, Toast.LENGTH_SHORT).show() }
}

private fun copySource(context: Context, url: String) {
    if (!hasSource(context, url)) return
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText("link", url))
    Toast.makeText(context, R.string.link_copied, Toast.LENGTH_SHORT).show()
}

private fun shareSource(context: Context, url: String, title: String) {
    if (!hasSource(context, url)) return
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, url)
        putExtra(Intent.EXTRA_SUBJECT, title)
    }
    runCatching {
        context.startActivity(Intent.createChooser(send, null))
    }
}

private fun hasSource(context: Context, url: String): Boolean {
    if (url.isNotBlank()) return true
    Toast.makeText(context, R.string.no_source_link, Toast.LENGTH_SHORT).show()
    return false
}

@Composable
private fun ActionLabel(icon: ImageVector, text: String) {
    // One line, never wrapped or shrunk: the row scrolls instead. Every action
    // carries the Material icon that matches its function.
    Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
    Spacer(Modifier.width(6.dp))
    Text(text, maxLines = 1, softWrap = false)
}

@Composable
private fun stateLabel(state: DownloadState): Int = when (state) {
    DownloadState.QUEUED -> R.string.state_queued
    DownloadState.RESOLVING -> R.string.state_resolving
    DownloadState.DOWNLOADING -> R.string.state_downloading
    DownloadState.MERGING -> R.string.state_merging
    DownloadState.COMPLETED -> R.string.state_completed
    DownloadState.FAILED -> R.string.state_failed
    DownloadState.PAUSED -> R.string.state_paused
    DownloadState.CANCELLED -> R.string.state_cancelled
}
