package com.universaldownloader.platform.adapters

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.universaldownloader.R
import com.universaldownloader.core.model.PlatformCapabilities
import com.universaldownloader.core.model.SupportStatus

@Composable
fun PlatformSupportDialog(
    capabilities: List<PlatformCapabilities>,
    onDismiss: () -> Unit,
) {
    // Sort by honest status so what actually works (verified/limited/experimental)
    // appears before research-only catalogue entries.
    val ordered = capabilities.sortedBy { it.status.ordinal }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.platform_support_title)) },
        text = {
            LazyColumn {
                item {
                    Text(
                        stringResource(R.string.platform_support_desc),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
                items(ordered, key = { it.platformId }) { cap ->
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        shape = MaterialTheme.shapes.large,
                    ) {
                        androidx.compose.foundation.layout.Column(Modifier.padding(12.dp)) {
                            Text(cap.displayName, style = MaterialTheme.typography.titleSmall)
                            Text(
                                stringResource(statusLabel(cap.status)),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        },
    )
}

@Composable
private fun statusLabel(status: SupportStatus): Int = when (status) {
    SupportStatus.VERIFIED -> R.string.status_verified
    SupportStatus.LIMITED -> R.string.status_limited
    SupportStatus.EXPERIMENTAL -> R.string.status_experimental
    SupportStatus.UNAVAILABLE -> R.string.status_unavailable
    SupportStatus.DISABLED -> R.string.status_disabled
}
