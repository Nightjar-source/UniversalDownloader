package com.karrar.downloadmanager.feature.browser

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.karrar.downloadmanager.R
import com.karrar.downloadmanager.core.history.BrowserHistoryEntry
import java.text.DateFormat
import java.util.Date

/**
 * Full permanent history. Nothing expires; a user removes single entries
 * here (or everything from the one Settings privacy button). Soft rounded
 * M3 Expressive sheet + rows; no repeated shortcuts.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserHistorySheet(
    entries: List<BrowserHistoryEntry>,
    onOpen: (String) -> Unit,
    onRemove: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
            Text(
                stringResource(R.string.browser_history),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            if (entries.isEmpty()) {
                Text(
                    stringResource(R.string.browser_history_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp, horizontal = 4.dp),
                )
            } else {
                LazyColumn(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(entries, key = { it.url }) { entry ->
                        HistoryRow(
                            entry = entry,
                            onOpen = { onOpen(entry.url) },
                            onCopy = {
                                val clipboard =
                                    context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("link", entry.url))
                            },
                            onRemove = { onRemove(entry.url) },
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    }
                }
            }
            androidx.compose.foundation.layout.Spacer(
                Modifier.fillMaxWidth().padding(top = 12.dp)
            )
        }
    }
}

@Composable
private fun HistoryRow(
    entry: BrowserHistoryEntry,
    onOpen: () -> Unit,
    onCopy: () -> Unit,
    onRemove: () -> Unit,
) {
    val domain = runCatching { android.net.Uri.parse(entry.url).host }.getOrNull().orEmpty()
    val time = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(entry.visitedAt))
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                entry.title.ifBlank { domain.ifBlank { entry.url } },
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOfNotNull(domain.takeIf { it.isNotBlank() }, time).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        com.karrar.downloadmanager.core.designsystem.TooltipIconButton(
            tooltip = stringResource(R.string.copy_link),
            onClick = onCopy,
        ) {
            Icon(Icons.Filled.ContentCopy, contentDescription = stringResource(R.string.copy_link))
        }
        com.karrar.downloadmanager.core.designsystem.TooltipIconButton(
            tooltip = stringResource(R.string.history_clear_one),
            onClick = onRemove,
        ) {
            Icon(
                Icons.Filled.Delete,
                contentDescription = stringResource(R.string.history_clear_one),
                tint = MaterialTheme.colorScheme.error,
            )
        }
    }
}
