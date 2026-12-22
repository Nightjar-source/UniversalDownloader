package com.karrar.downloadmanager.feature.download

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.karrar.downloadmanager.R
import com.karrar.downloadmanager.core.designsystem.AppNoticeBar
import com.karrar.downloadmanager.core.designsystem.BidiText
import com.karrar.downloadmanager.core.designsystem.ExpressiveMenu
import com.karrar.downloadmanager.core.designsystem.ExpressiveMenuItem
import com.karrar.downloadmanager.core.designsystem.FetchingPill
import com.karrar.downloadmanager.core.designsystem.FloatingTopBar
import com.karrar.downloadmanager.core.designsystem.LiquidMotion
import com.karrar.downloadmanager.core.designsystem.ResolutionBadge
import com.karrar.downloadmanager.core.designsystem.TooltipIconButton
import com.karrar.downloadmanager.core.designsystem.centered
import com.karrar.downloadmanager.core.designsystem.errorLabel
import com.karrar.downloadmanager.core.designsystem.formatEta
import com.karrar.downloadmanager.core.designsystem.formatSpeed
import com.karrar.downloadmanager.core.designsystem.formatTransferred
import com.karrar.downloadmanager.core.designsystem.listBottomInset
import com.karrar.downloadmanager.core.designsystem.listTopInset
import com.karrar.downloadmanager.core.model.DownloadItem
import com.karrar.downloadmanager.core.model.DownloadState
import com.karrar.downloadmanager.feature.home.FormatPickerSheet

@Composable
fun DownloadsScreen(
    viewModel: DownloadsViewModel,
    onRequestNotifications: () -> Unit,
    onOpenBrowser: (String) -> Unit = {},
) {
    val items by viewModel.items.collectAsState()
    // This tab is for work that is still moving (queued, running, paused or
    // failed and waiting for a retry). Finished files belong to the Library, so
    // completed and cancelled rows never show up here.
    val activeItems = remember(items) {
        items.filter {
            it.state != DownloadState.COMPLETED && it.state != DownloadState.CANCELLED
        }
    }
    val message by viewModel.message.collectAsState()
    val redownloadLoading by viewModel.redownloadLoading.collectAsState()
    val redownloadMedia by viewModel.redownloadMedia.collectAsState()
    val resources = LocalResources.current
    // Resolve the string during composition so lint (and the running activity)
    // get a configuration-aware value instead of a stale context lookup.
    val messageText = message?.let { stringResource(it) }

    // One in-app notice surface for every action here. It floats above the list
    // and the picker sheet, and it can be swiped away, instead of a system toast
    // that appears under the sheet and ignores the app theme.
    var localNotice by remember { mutableStateOf<String?>(null) }
    val noticeText = messageText ?: localNotice
    AppNoticeBar(
        message = noticeText,
        onDismiss = {
            localNotice = null
            if (message != null) viewModel.clearMessage()
        },
    )

    // Cancel and remove both ask first: two failing taps used to cancel an
    // already-cancelled row and leave the file untouched. One dialog owns both
    // actions, above every row.
    var pendingAction by remember { mutableStateOf<DownloadAction?>(null) }
    val noticeFromResource: (Int) -> Unit = { res -> localNotice = resources.getString(res) }

    Box(Modifier.fillMaxSize()) {
        if (activeItems.isEmpty()) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.downloads_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(R.string.downloads_completed_in_library),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    textAlign = TextAlign.Center,
                )
            }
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
                items(activeItems, key = { it.id }) { item ->
                    DownloadRow(
                        item = item,
                        viewModel = viewModel,
                        onCancel = { pendingAction = DownloadAction.Cancel(item) },
                        onRemove = { pendingAction = DownloadAction.Remove(item) },
                        onNotice = noticeFromResource,
                        onOpenBrowser = { url -> onOpenBrowser(url) },
                        // Cards glide into their new place when one is deleted or
                        // added; no instant jump or flash.
                        modifier = Modifier.animateItem(
                            fadeInSpec = spring(
                                dampingRatio = 0.9f,
                                stiffness = 380f,
                            ),
                            fadeOutSpec = spring(
                                dampingRatio = 0.92f,
                                stiffness = 480f,
                            ),
                            placementSpec = spring(
                                dampingRatio = 0.9f,
                                stiffness = 420f,
                            ),
                        ),
                    )
                }
            }
        }

        FloatingTopBar(
            title = stringResource(R.string.downloads_title),
            subtitle = stringResource(R.string.downloads_active_hint),
            modifier = Modifier.align(Alignment.TopCenter),
        )

        AnimatedVisibility(
            visible = redownloadLoading,
            enter = LiquidMotion.popEnter(),
            exit = LiquidMotion.popExit(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 108.dp),
        ) {
            FetchingPill(title = stringResource(R.string.fetching_formats_title))
        }
    }

    if (redownloadMedia != null) {
        val redownload = redownloadMedia!!
        FormatPickerSheet(
            info = redownload,
            onDismiss = viewModel::closeRedownload,
            onDownload = { format ->
                onRequestNotifications()
                viewModel.download(format)
            },
            onDownloadAll = { formats ->
                onRequestNotifications()
                viewModel.downloadAll(formats)
            },
            onOpenBrowser = {
                val target = redownload.sourceUrl
                viewModel.closeRedownload()
                if (target.startsWith("http://") || target.startsWith("https://")) {
                    onOpenBrowser(target)
                }
            },
        )
    }

    // One confirmation for the two destructive row actions. The wording tells
    // the truth about files: the app removes its own entry and temporary data,
    // while a finished file on the phone is never touched.
    pendingAction?.let { action ->
        val cancelling = action is DownloadAction.Cancel
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingAction = null },
            title = {
                Text(
                    text = stringResource(
                        if (cancelling) R.string.cancel_download_confirm_title
                        else R.string.remove_download_confirm_title,
                    ),
                    style = MaterialTheme.typography.headlineSmall.centered(),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            text = {
                Text(
                    text = stringResource(
                        if (cancelling) R.string.cancel_download_confirm_text
                        else R.string.remove_download_confirm_text,
                    ),
                    style = MaterialTheme.typography.bodyMedium.centered(),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), 
                    onClick = {
                        pendingAction = null
                        when (action) {
                            is DownloadAction.Cancel -> viewModel.cancel(action.item.id)
                            is DownloadAction.Remove -> viewModel.delete(action.item.id)
                        }
                    },
                ) {
                    Text(
                        stringResource(
                            if (cancelling) R.string.cancel_download else R.string.delete_download
                        )
                    )
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = { pendingAction = null }) {
                    Text(stringResource(R.string.keep_download))
                }
            },
        )
    }
}

/** The two row actions that remove something, and therefore need confirmation. */
private sealed interface DownloadAction {
    data class Cancel(val item: DownloadItem) : DownloadAction
    data class Remove(val item: DownloadItem) : DownloadAction
}

@Composable
private fun DownloadRow(
    item: DownloadItem,
    viewModel: DownloadsViewModel,
    onCancel: () -> Unit,
    onRemove: () -> Unit,
    onNotice: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onOpenBrowser: (String) -> Unit = {},
) {
    Card(modifier = modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                BidiText(
                    text = com.karrar.downloadmanager.core.storage.SafeFileNames.displayName(item.title),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                DownloadActionsMenu(
                    item = item,
                    viewModel = viewModel,
                    onRemove = onRemove,
                    onNotice = onNotice,
                    onOpenBrowser = onOpenBrowser,
                )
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

            // Two separate runs: the Arabic state label keeps its RTL paragraph
            // direction, while the byte counters are pinned LTR so `518.7 KB`
            // can never be reordered into `KB 518.7`. A bitrate is never shown
            // in the size slot.
            val stateText = stringResource(stateLabel(item.state))
            val transferred = formatTransferred(item.bytesDownloaded, item.totalBytes)
            val speedText = item.speedBps?.takeIf { it > 0L }?.let { formatSpeed(it) }
            val etaText = item.etaSeconds?.takeIf { it > 0L }
                ?.let { stringResource(R.string.remaining, formatEta(it)) }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stateText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = transferred,
                    style = MaterialTheme.typography.labelMedium.copy(
                        textDirection = TextDirection.Ltr,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Start,
                )
            }
            if (speedText != null || etaText != null) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    speedText?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.labelSmall.copy(
                                textDirection = TextDirection.Ltr,
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Start,
                        )
                    }
                    etaText?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item.error?.let {
                Text(
                    text = errorLabel(it),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            // One meaningful action set per state. The old row kept Cancel and
            // Stop on every state, so a failed or already-cancelled row offered
            // two buttons that did nothing. Cancel and Stop were also the same
            // call twice; now there is one Stop, and destructive actions ask
            // first. Switching between Pause and Resume runs through the same
            // liquid spring family, so the button morphs instead of snapping.
            val actionsScroll = rememberScrollState()
            AnimatedContent(
                targetState = item.state,
                transitionSpec = {
                    (
                        fadeIn(spring(stiffness = 380f)) +
                            scaleIn(
                                animationSpec = spring(dampingRatio = 0.86f, stiffness = 340f),
                                initialScale = 0.92f,
                            )
                        ) togetherWith (
                        fadeOut(spring(stiffness = 620f)) +
                            scaleOut(
                                animationSpec = spring(dampingRatio = 0.92f, stiffness = 520f),
                                targetScale = 0.92f,
                            )
                        ) using SizeTransform(clip = false)
                },
                label = "download-actions",
            ) { state ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(actionsScroll)
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    when (state) {
                        DownloadState.DOWNLOADING, DownloadState.RESOLVING -> {
                            OutlinedButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), 
                                onClick = { viewModel.pause(item.id) },
                            ) {
                                ActionLabel(Icons.Filled.Pause, stringResource(R.string.pause))
                            }
                            OutlinedButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = onCancel) {
                                ActionLabel(Icons.Filled.Close, stringResource(R.string.cancel_download))
                            }
                        }
                        DownloadState.QUEUED, DownloadState.MERGING -> {
                            OutlinedButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = onCancel) {
                                ActionLabel(Icons.Filled.Close, stringResource(R.string.cancel_download))
                            }
                        }
                        DownloadState.PAUSED -> {
                            Button(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = { viewModel.resume(item.id) }) {
                                ActionLabel(Icons.Filled.PlayArrow, stringResource(R.string.resume))
                            }
                            OutlinedButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = onCancel) {
                                ActionLabel(Icons.Filled.Close, stringResource(R.string.cancel_download))
                            }
                        }
                        DownloadState.FAILED, DownloadState.CANCELLED -> {
                            Button(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = { viewModel.retry(item.id) }) {
                                ActionLabel(Icons.Filled.Replay, stringResource(R.string.retry))
                            }
                            OutlinedButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = onRemove) {
                                ActionLabel(Icons.Filled.Delete, stringResource(R.string.delete_download))
                            }
                        }
                        DownloadState.COMPLETED -> Unit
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
private fun DownloadActionsMenu(
    item: DownloadItem,
    viewModel: DownloadsViewModel,
    onRemove: () -> Unit,
    onNotice: (Int) -> Unit,
    onOpenBrowser: (String) -> Unit = {},
) {
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    var showDetails by remember { mutableStateOf(false) }
    val sourceLink = item.sourceUrl.takeIf(::isHttpUrl)
        ?: item.directUrl.takeIf(::isHttpUrl)
    val hasSource = sourceLink != null

    if (showDetails) {
        DownloadDetailsDialog(item = item, onDismiss = { showDetails = false })
    }

    Box {
        TooltipIconButton(
            tooltip = stringResource(R.string.download_actions),
            onClick = { expanded = true },
        ) {
            Icon(
                Icons.Filled.MoreVert,
                contentDescription = stringResource(R.string.download_actions),
            )
        }
        ExpressiveMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            if (hasSource) {
                val url = sourceLink.orEmpty()
                ExpressiveMenuItem(
                    text = stringResource(R.string.home_open_browser),
                    icon = Icons.AutoMirrored.Filled.OpenInNew,
                    onClick = {
                        expanded = false
                        onOpenBrowser(url)
                    },
                )
            }
            ExpressiveMenuItem(
                text = stringResource(R.string.download_details),
                icon = Icons.Filled.Info,
                onClick = {
                    expanded = false
                    showDetails = true
                },
            )
            if (hasSource) {
                val url = sourceLink.orEmpty()
                ExpressiveMenuItem(
                    text = stringResource(R.string.open_source_link),
                    icon = Icons.AutoMirrored.Filled.OpenInNew,
                    onClick = {
                        expanded = false
                        openSource(context, url, onNotice)
                    },
                )
                ExpressiveMenuItem(
                    text = stringResource(R.string.change_format),
                    icon = Icons.Filled.Tune,
                    onClick = {
                        expanded = false
                        viewModel.changeFormat(item)
                    },
                )
                ExpressiveMenuItem(
                    text = stringResource(R.string.copy_link),
                    icon = Icons.Filled.ContentCopy,
                    onClick = {
                        expanded = false
                        copySource(context, url, onNotice)
                    },
                )
                ExpressiveMenuItem(
                    text = stringResource(R.string.share_link),
                    icon = Icons.Filled.Share,
                    onClick = {
                        expanded = false
                        shareSource(
                            context,
                            url,
                            com.karrar.downloadmanager.core.storage.SafeFileNames.displayName(item.title),
                            onNotice,
                        )
                    },
                )
            } else if (!item.filePath.isNullOrBlank()) {
                val path = item.filePath.orEmpty()
                ExpressiveMenuItem(
                    text = stringResource(R.string.copy_path),
                    icon = Icons.Filled.ContentCopy,
                    onClick = {
                        expanded = false
                        copyPath(context, path, onNotice)
                    },
                )
            }
            ExpressiveMenuItem(
                text = stringResource(R.string.remove_from_app),
                icon = Icons.Filled.Delete,
                onClick = {
                    expanded = false
                    // Confirmed by the screen-level dialog, not removed here.
                    onRemove()
                },
                destructive = true,
            )
        }
    }
}

private fun isHttpUrl(url: String): Boolean =
    url.startsWith("http://", ignoreCase = true) ||
        url.startsWith("https://", ignoreCase = true)

private fun copyPath(context: Context, path: String, onNotice: (Int) -> Unit) {
    if (path.isBlank()) return
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText("path", path))
    onNotice(R.string.path_copied)
}

private fun openSource(context: Context, url: String, onNotice: (Int) -> Unit) {
    if (!hasSource(url, onNotice)) return
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
    runCatching { context.startActivity(intent) }
        .onFailure { onNotice(R.string.no_source_link) }
}

private fun copySource(context: Context, url: String, onNotice: (Int) -> Unit) {
    if (!hasSource(url, onNotice)) return
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText("link", url))
    onNotice(R.string.link_copied)
}

private fun shareSource(
    context: Context,
    url: String,
    title: String,
    onNotice: (Int) -> Unit,
) {
    if (!hasSource(url, onNotice)) return
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, url)
        putExtra(Intent.EXTRA_SUBJECT, title)
    }
    runCatching {
        context.startActivity(Intent.createChooser(send, null))
    }
}

private fun hasSource(url: String, onNotice: (Int) -> Unit): Boolean {
    if (url.isNotBlank()) return true
    onNotice(R.string.no_source_link)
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

@Composable
private fun DownloadDetailsDialog(item: DownloadItem, onDismiss: () -> Unit) {
    val locale = LocalConfiguration.current.locales.let {
        if (it.isEmpty) java.util.Locale.ENGLISH else it[0]
    }
    val dateText = java.text.DateFormat.getDateTimeInstance(
        java.text.DateFormat.FULL,
        java.text.DateFormat.MEDIUM,
        locale,
    ).format(java.util.Date(item.createdAt))
    val total = item.totalBytes
    val sizeText = when {
        total != null && total > 0L -> com.karrar.downloadmanager.core.designsystem.formatFileSize(total)
        item.bytesDownloaded > 0L -> com.karrar.downloadmanager.core.designsystem.formatFileSize(item.bytesDownloaded)
        else -> stringResource(R.string.detail_unknown)
    }
    val link = item.sourceUrl.takeIf(::isHttpUrl)
        ?: item.directUrl.takeIf(::isHttpUrl)
    val statusText = stringResource(stateLabel(item.state))
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.download_details)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DetailLine(
                    stringResource(R.string.detail_name),
                    com.karrar.downloadmanager.core.storage.SafeFileNames.displayName(item.title),
                )
                if (link != null) {
                    DetailLine(stringResource(R.string.detail_url), link)
                } else {
                    DetailLine(
                        stringResource(R.string.detail_source),
                        stringResource(R.string.detail_local_file),
                    )
                }
                DetailLine(
                    stringResource(R.string.detail_file_path),
                    item.filePath?.ifBlank { "-" } ?: "-",
                )
                DetailLine(stringResource(R.string.detail_type), item.mimeType)
                DetailLine(stringResource(R.string.detail_size), sizeText)
                DetailLine(stringResource(R.string.detail_date_time), dateText)
                DetailLine(stringResource(R.string.detail_status), statusText)
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = onDismiss) { Text(stringResource(android.R.string.ok)) }
        },
    )
}

@Composable
private fun DetailLine(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Text(
            com.karrar.downloadmanager.core.designsystem.bidiSafe(value),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
