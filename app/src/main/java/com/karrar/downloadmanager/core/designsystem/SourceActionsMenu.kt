package com.karrar.downloadmanager.core.designsystem

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.karrar.downloadmanager.R

/**
 * Per-card overflow menu shared by Library, Player, Home and Downloads.
 *
 * Source actions are shown only when a real saved `sourceUrl` exists. Optional
 * callbacks add in-place format re-selection or app-only removal without
 * inventing actions for surfaces that cannot perform them.
 */
@Composable
fun SourceActionsMenu(
    sourceUrl: String?,
    title: String,
    onChangeFormat: (() -> Unit)? = null,
    onRemoveFromApp: (() -> Unit)? = null,
    onRemoveFromPhone: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    val hasSource = !sourceUrl.isNullOrBlank()

    androidx.compose.foundation.layout.Box {
        IconButton(
            onClick = { expanded = true },
            shapes = IconButtonDefaults.shapes(),
        ) {
            Icon(
                Icons.Filled.MoreVert,
                contentDescription = stringResource(R.string.download_actions),
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            if (hasSource) {
                val url = sourceUrl.orEmpty()
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.open_source_link)) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                    onClick = {
                        expanded = false
                        openSource(context, url)
                    },
                )
                if (onChangeFormat != null) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.change_format)) },
                        leadingIcon = { Icon(Icons.Filled.Tune, contentDescription = null) },
                        onClick = {
                            expanded = false
                            onChangeFormat()
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.copy_link)) },
                    leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                    onClick = {
                        expanded = false
                        copySource(context, url)
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.share_link)) },
                    leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                    onClick = {
                        expanded = false
                        shareSource(context, url, title)
                    },
                )
            } else if (onChangeFormat != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.change_format)) },
                    leadingIcon = { Icon(Icons.Filled.Tune, contentDescription = null) },
                    onClick = {
                        expanded = false
                        onChangeFormat()
                    },
                )
            }
            if (onRemoveFromApp != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.remove_from_app)) },
                    leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                    onClick = {
                        expanded = false
                        onRemoveFromApp()
                    },
                )
            }
            if (onRemoveFromPhone != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.library_delete_from_phone)) },
                    leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                    onClick = {
                        expanded = false
                        onRemoveFromPhone()
                    },
                )
            }
        }
    }
}

private fun openSource(context: Context, url: String) {
    if (url.isBlank()) return
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
    runCatching { context.startActivity(intent) }
        .onFailure { Toast.makeText(context, R.string.no_source_link, Toast.LENGTH_SHORT).show() }
}

private fun copySource(context: Context, url: String) {
    if (url.isBlank()) return
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText("link", url))
    Toast.makeText(context, R.string.link_copied, Toast.LENGTH_SHORT).show()
}

private fun shareSource(context: Context, url: String, title: String) {
    if (url.isBlank()) return
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, url)
        putExtra(Intent.EXTRA_SUBJECT, title)
    }
    runCatching { context.startActivity(Intent.createChooser(send, null)) }
}

