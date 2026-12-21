package com.karrar.downloadmanager.feature.history

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.karrar.downloadmanager.R
import com.karrar.downloadmanager.core.designsystem.AppNoticeBar
import com.karrar.downloadmanager.core.designsystem.BidiText
import com.karrar.downloadmanager.core.designsystem.ExpressiveMenu
import com.karrar.downloadmanager.core.designsystem.ExpressiveMenuItem
import com.karrar.downloadmanager.core.designsystem.FloatingTopBar
import com.karrar.downloadmanager.core.designsystem.listBottomInset
import com.karrar.downloadmanager.core.designsystem.listTopInset
import com.karrar.downloadmanager.core.history.BrowserHistoryEntry
import com.karrar.downloadmanager.feature.home.HomeViewModel
import java.text.DateFormat
import java.util.Date

@Composable
fun HistoryScreen(
    viewModel: HomeViewModel,
    onOpen: (String) -> Unit,
    onBack: () -> Unit,
) {
    val entries by viewModel.historyEntries.collectAsState(initial = emptyList())
    val context = LocalContext.current
    var notice by remember { mutableStateOf<String?>(null) }
    var detailsEntry by remember { mutableStateOf<BrowserHistoryEntry?>(null) }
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
                itemsIndexed(entries, key = { _, item -> item.url }) { index, entry ->
                    HistoryCard(
                        entry = entry,
                        index = index,
                        onOpen = { onOpen(entry.url) },
                        onCopy = {
                            copyLink(context, entry.url)
                            notice = copied
                        },
                        onShare = { shareLink(context, entry.url, entry.title) },
                        onDelete = { viewModel.removeHistoryEntry(entry.url) },
                        onDetails = { detailsEntry = entry },
                        modifier = Modifier.animateItem(
                            fadeInSpec = spring(dampingRatio = 0.9f, stiffness = 380f),
                            fadeOutSpec = spring(dampingRatio = 0.92f, stiffness = 480f),
                            placementSpec = spring(dampingRatio = 0.88f, stiffness = 340f),
                        ),
                    )
                }
            }
        }

        FloatingTopBar(
            title = stringResource(R.string.browser_history),
            subtitle = stringResource(R.string.history_entries_count, entries.size),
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
            modifier = Modifier.align(Alignment.TopCenter),
        )

        AppNoticeBar(message = notice, onDismiss = { notice = null })
    }

    val detail = detailsEntry
    if (detail != null) {
        val domain = remember(detail.url) {
            runCatching { android.net.Uri.parse(detail.url).host }.getOrNull().orEmpty()
        }
        val visited = remember(detail.visitedAt) {
            DateFormat.getDateTimeInstance(DateFormat.FULL, DateFormat.MEDIUM).format(Date(detail.visitedAt))
        }
        AlertDialog(
            onDismissRequest = { detailsEntry = null },
            title = { Text(stringResource(R.string.browser_history)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(detail.title.ifBlank { domain }, style = MaterialTheme.typography.titleSmall)
                    Text(detail.url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (domain.isNotBlank()) {
                        Text(domain, style = MaterialTheme.typography.bodySmall)
                    }
                    Text(visited, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            },
            confirmButton = {
                TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = { detailsEntry = null }) {
                    Text(stringResource(R.string.close))
                }
            },
        )
    }
}

@Composable
private fun HistoryCard(
    entry: BrowserHistoryEntry,
    index: Int,
    onOpen: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onDetails: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val domain = remember(entry.url) {
        runCatching { android.net.Uri.parse(entry.url).host }.getOrNull().orEmpty()
    }
    val visited = remember(entry.visitedAt) {
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(entry.visitedAt))
    }
    val palette = recentPalette(index)
    val shape = MaterialTheme.shapes.large
    var menuOpen by remember { mutableStateOf(false) }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(
                            palette.copy(alpha = 0.40f),
                            MaterialTheme.colorScheme.surfaceContainerLow,
                        )
                    )
                )
                .clickable(onClick = onOpen)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val thumbShape = RoundedCornerShape(16.dp)
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(thumbShape)
                    .background(palette.copy(alpha = 0.35f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.dwonicon_logo_img),
                    contentDescription = null,
                    tint = Color.Unspecified,
                    modifier = Modifier.size(22.dp),
                )
                if (domain.isNotBlank()) {
                    AsyncImage(
                        model = "https://www.google.com/s2/favicons?sz=128&domain=$domain",
                        contentDescription = null,
                        modifier = Modifier.size(58.dp),
                        contentScale = ContentScale.Crop,
                    )
                }
            }

            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                BidiText(
                    text = entry.title.ifBlank { domain.ifBlank { entry.url } },
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = domain.ifBlank { entry.url },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = visited,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }

            Column(horizontalAlignment = Alignment.End) {
                Row {
                    com.karrar.downloadmanager.core.designsystem.TooltipIconButton(
                        tooltip = stringResource(R.string.open_source_link),
                        onClick = onOpen,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = stringResource(R.string.open_source_link), modifier = Modifier.size(18.dp))
                    }
                    Box {
                        com.karrar.downloadmanager.core.designsystem.TooltipIconButton(
                            tooltip = stringResource(R.string.download_actions),
                            onClick = { menuOpen = true },
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.download_actions), modifier = Modifier.size(18.dp))
                        }
                        ExpressiveMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            val isArabic = androidx.compose.ui.platform.LocalConfiguration.current.locales
                                .let { l -> if (l.isEmpty) "en" else l[0].language } == "ar"
                            ExpressiveMenuItem(text = stringResource(R.string.copy_link), icon = Icons.Filled.ContentCopy, onClick = { menuOpen = false; onCopy() })
                            ExpressiveMenuItem(text = stringResource(R.string.share_link), icon = Icons.Filled.Share, onClick = { menuOpen = false; onShare() })
                            ExpressiveMenuItem(text = if (isArabic) "تفاصيل التصفح" else "Visit details", icon = Icons.Filled.Info, onClick = { menuOpen = false; onDetails() })
                            ExpressiveMenuItem(text = stringResource(R.string.history_clear_one), icon = Icons.Filled.Delete, destructive = true, onClick = { menuOpen = false; onDelete() })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun recentPalette(index: Int): Color {
    val scheme = MaterialTheme.colorScheme
    return when (index % 4) {
        0 -> scheme.tertiaryContainer
        1 -> scheme.secondaryContainer
        2 -> scheme.primaryContainer
        else -> scheme.surfaceContainerHighest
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
