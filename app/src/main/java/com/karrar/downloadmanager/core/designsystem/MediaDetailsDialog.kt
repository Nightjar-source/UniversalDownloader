package com.karrar.downloadmanager.core.designsystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.karrar.downloadmanager.R
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Read-only details for one saved media item: source (host or local file),
 * original link when the item came from the web, path, date/time, size and
 * type. Shared by the image viewer and the library so every surface reports
 * the same facts without duplicating rows.
 */
@Composable
fun MediaDetailsDialog(
    title: String,
    sourceUrl: String?,
    filePath: String?,
    addedAt: Long,
    sizeBytes: Long?,
    mimeType: String?,
    onDismiss: () -> Unit,
) {
    val remoteSource = sourceUrl
        ?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
    val sourceLabel = if (remoteSource != null) {
        runCatching { android.net.Uri.parse(remoteSource).host?.removePrefix("www.") }.getOrNull()
            ?: stringResource(R.string.detail_original_link)
    } else {
        stringResource(R.string.detail_local_file)
    }
    val dateText = remember(addedAt) {
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(addedAt))
    }
    val resolvedSize = remember(sizeBytes, filePath) {
        val declared = sizeBytes?.takeIf { it > 0L }
        declared ?: filePath
            ?.takeIf { it.startsWith("/") }
            ?.let { File(it) }
            ?.takeIf { it.exists() }
            ?.length()
            ?.takeIf { it > 0L }
    }
    val sizeText = resolvedSize?.let { formatFileSize(it) }.orEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.player_details),
                style = MaterialTheme.typography.headlineSmall.centered(),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DetailRow(stringResource(R.string.detail_name), title)
                DetailRow(stringResource(R.string.detail_source), sourceLabel)
                if (remoteSource != null) {
                    DetailRow(stringResource(R.string.detail_original_link), remoteSource)
                }
                if (!filePath.isNullOrBlank()) {
                    DetailRow(stringResource(R.string.detail_file_path), filePath)
                }
                DetailRow(stringResource(R.string.detail_date_time), dateText)
                if (sizeText.isNotBlank()) {
                    DetailRow(stringResource(R.string.detail_size), sizeText)
                }
                if (!mimeType.isNullOrBlank()) {
                    DetailRow(stringResource(R.string.detail_type), mimeType)
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                shapes = androidx.compose.material3.ButtonDefaults.shapes(),
                onClick = onDismiss,
            ) {
                Text(stringResource(R.string.close), maxLines = 1, softWrap = false)
            }
        },
        shape = MaterialTheme.shapes.extraLarge,
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    if (value.isBlank()) return
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = bidiSafe(value),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}
