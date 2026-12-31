package com.karrar.downloadmanager.core.designsystem

import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.karrar.downloadmanager.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Read-only details for one saved media item: source (host or local file),
 * original link when the item came from the web, path, date/time, size,
 * selected resolution (auto-probed from the local file when not passed), and
 * type. Shared by the image viewer and the library.
 */
@Composable
fun MediaDetailsDialog(
    title: String,
    sourceUrl: String?,
    filePath: String?,
    addedAt: Long,
    sizeBytes: Long?,
    mimeType: String?,
    resolution: String? = null,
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

    val probedResolution by produceState(initialValue = resolution, key1 = filePath, key2 = mimeType, key3 = resolution) {
        if (!resolution.isNullOrBlank()) {
            value = resolution
            return@produceState
        }
        val path = filePath?.takeIf { it.startsWith("/") } ?: return@produceState
        value = withContext(Dispatchers.IO) {
            probeMediaResolution(path, mimeType)
        }
    }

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
                if (!probedResolution.isNullOrBlank()) {
                    DetailRow(stringResource(R.string.detail_resolution), probedResolution.orEmpty())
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
        containerColor = MaterialGlassDefaults.containerColor(),
        tonalElevation = 8.dp,
    )
}

private fun probeMediaResolution(path: String, mimeType: String?): String? {
    val file = File(path)
    if (!file.exists()) return null
    val mime = mimeType.orEmpty().lowercase()
    return runCatching {
        when {
            mime.startsWith("image/") -> {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, opts)
                formatResolution(opts.outWidth, opts.outHeight)
            }
            mime.startsWith("video/") -> {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(path)
                    val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                    val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                    formatResolution(w, h)
                } finally {
                    runCatching { retriever.release() }
                }
            }
            else -> null
        }
    }.getOrNull()
}

private fun formatResolution(width: Int, height: Int): String? {
    if (width <= 0 || height <= 0) return null
    val shortEdge = minOf(width, height)
    val tier = when {
        shortEdge >= 2160 -> "4K"
        shortEdge >= 1440 -> "1440p"
        shortEdge >= 1080 -> "1080p"
        shortEdge >= 720 -> "720p"
        shortEdge >= 480 -> "480p"
        shortEdge >= 360 -> "360p"
        else -> "${shortEdge}p"
    }
    return "$width × $height ($tier)"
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
