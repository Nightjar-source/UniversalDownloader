package com.karrar.downloadmanager.feature.history

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.karrar.downloadmanager.R
import com.karrar.downloadmanager.core.designsystem.AppNoticeBar
import com.karrar.downloadmanager.core.designsystem.BidiText
import com.karrar.downloadmanager.core.designsystem.FloatingTopBar
import com.karrar.downloadmanager.core.designsystem.listBottomInset
import com.karrar.downloadmanager.core.designsystem.listTopInset
import com.karrar.downloadmanager.core.history.BrowserHistoryEntry
import com.karrar.downloadmanager.feature.home.HomeViewModel
import java.text.DateFormat
import java.util.Date

/**
 * Full, standalone link history. It is a real destination in the navigation
 * graph, not a bottom sheet: it owns the whole screen, keeps the adaptive grid
 * that Library uses, and every row can be opened, copied, shared or deleted.
 *
 * Deleting a row removes it from the encrypted history store only; the page
 * itself, the cookies and the downloaded files are untouched.
 */
@Composable
fun HistoryScreen(
    viewModel: HomeViewModel,
    onOpen: (String) -> Unit,
    onBack: () -> Unit,
) {
    val entries by viewModel.historyEntries.collectAsState(initial = emptyList())
    val context = LocalContext.current
    var notice by remember { mutableStateOf<String?>(null) }
    val copied = stringResource(R.string.link_copied)

    Box(Modifier.fillMaxSize()) {
        if (entries.isEmpty()) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    Icons.Filled.Link,
                    contentDescription = null,
                    modifier = Modifier.size(40.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.browser_history_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(entries, key = { it.url }) { entry ->
                    HistoryCard(
                        entry = entry,
                        onOpen = { onOpen(entry.url) },
                        onCopy = {
                            copyLink(context, entry.url)
                            notice = copied
                        },
                        onShare = { shareLink(context, entry.url, entry.title) },
                        onDelete = { viewModel.removeHistoryEntry(entry.url) },
                        modifier = Modifier.animateItem(
                            fadeInSpec = spring(dampingRatio = 0.9f, stiffness = 380f),
                            fadeOutSpec = spring(dampingRatio = 0.92f, stiffness = 480f),
                            placementSpec = spring(dampingRatio = 0.9f, stiffness = 420f),
                        ),
                    )
                }
            }
        }

        FloatingTopBar(
            title = stringResource(R.string.browser_history),
            subtitle = stringResource(R.string.history_entries_count, entries.size),
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.close),
                    )
                }
            },
            modifier = Modifier.align(Alignment.TopCenter),
        )

        AppNoticeBar(message = notice, onDismiss = { notice = null })
    }
}

@Composable
private fun HistoryCard(
    entry: BrowserHistoryEntry,
    onOpen: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val domain = remember(entry.url) {
        runCatching { android.net.Uri.parse(entry.url).host }.getOrNull().orEmpty()
    }
    val initial = domain.firstOrNull()?.uppercase() ?: "?"
    val visited = remember(entry.visitedAt) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
            .format(Date(entry.visitedAt))
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.largeIncreased,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Site chip instead of a remote favicon request: no extra network,
            // no tracker, and it still gives each link a recognisable anchor.
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = initial,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Column(Modifier.weight(1f)) {
                BidiText(
                    text = entry.title.ifBlank { domain.ifBlank { entry.url } },
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (domain.isNotBlank()) {
                    Text(
                        text = domain,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = visited,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onOpen) {
                Icon(
                    Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = stringResource(R.string.open_source_link),
                )
            }
            IconButton(onClick = onCopy) {
                Icon(
                    Icons.Filled.ContentCopy,
                    contentDescription = stringResource(R.string.copy_link),
                )
            }
            IconButton(onClick = onShare) {
                Icon(
                    Icons.Filled.Share,
                    contentDescription = stringResource(R.string.share_link),
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = stringResource(R.string.history_clear_one),
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

private fun copyLink(context: Context, url: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText("link", url))
}

private fun shareLink(context: Context, url: String, title: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, url)
        putExtra(Intent.EXTRA_SUBJECT, title)
    }
    runCatching { context.startActivity(Intent.createChooser(send, null)) }
}
