package com.karrar.downloadmanager.feature.download

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.karrar.downloadmanager.R
import com.karrar.downloadmanager.core.designsystem.FloatingTopBar
import com.karrar.downloadmanager.core.designsystem.BidiText
import com.karrar.downloadmanager.core.designsystem.errorLabel
import com.karrar.downloadmanager.core.designsystem.formatBytes
import com.karrar.downloadmanager.core.designsystem.formatEta
import com.karrar.downloadmanager.core.designsystem.formatSpeed
import com.karrar.downloadmanager.core.designsystem.listBottomInset
import com.karrar.downloadmanager.core.designsystem.listTopInset
import com.karrar.downloadmanager.core.designsystem.ResolutionBadge
import com.karrar.downloadmanager.core.model.DownloadItem
import com.karrar.downloadmanager.core.model.DownloadState

@Composable
fun DownloadsScreen(
    viewModel: DownloadsViewModel,
    onRequestNotifications: () -> Unit,
) {
    val items by viewModel.items.collectAsState()
    val deletionPermissionRequest by viewModel.deletionPermissionRequest.collectAsState()
    val deletionMessage by viewModel.deletionMessage.collectAsState()
    val resources = LocalResources.current
    val snackbarHostState = remember { SnackbarHostState() }

    val deletionPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) viewModel.retryAfterDeletionPermission()
        else viewModel.cancelDeletionPermission()
    }

    LaunchedEffect(deletionPermissionRequest) {
        val request = deletionPermissionRequest ?: return@LaunchedEffect
        deletionPermissionLauncher.launch(
            IntentSenderRequest.Builder(request.intentSender).build(),
        )
    }

    LaunchedEffect(deletionMessage) {
        val message = deletionMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(resources.getString(message))
        viewModel.clearDeletionMessage()
    }

    Box(Modifier.fillMaxSize()) {
        if (items.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = 24.dp,
                        end = 24.dp,
                        top = listTopInset() + 16.dp,
                    ),
            ) {
                Text(
                    stringResource(R.string.downloads_empty),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedButton(onClick = onRequestNotifications, shapes = ButtonDefaults.shapes()) {
                    Icon(Icons.Filled.Notifications, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.permission_notifications))
                }
            }
        } else {
            // Adaptive card grid: one column on a phone, two or more on a
            // tablet / unfolded foldable / landscape window (official Material 3
            // adaptive guidance for collections).
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 360.dp),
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

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = listBottomInset(withNavigationBar = true)),
        )
    }
}

@Composable
private fun DownloadRow(item: DownloadItem, viewModel: DownloadsViewModel) {
    Card(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge) {
        Column(Modifier.padding(16.dp)) {
            BidiText(
                text = item.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )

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
                OutlinedButton(onClick = { viewModel.dismiss(item.id) }, shapes = ButtonDefaults.shapes()) {
                    ActionLabel(Icons.Filled.VisibilityOff, stringResource(R.string.notification_dismiss))
                }
                OutlinedButton(onClick = { viewModel.delete(item.id) }, shapes = ButtonDefaults.shapes()) {
                    ActionLabel(Icons.Filled.Delete, stringResource(R.string.delete))
                }
            }
        }
    }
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
