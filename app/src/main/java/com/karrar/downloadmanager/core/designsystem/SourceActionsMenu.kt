package com.karrar.downloadmanager.core.designsystem

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.karrar.downloadmanager.R

/**
 * Per-card overflow menu shared by Library, Player, Home, Downloads, Browser
 * and History. Built on [ExpressiveMenu]; every feedback message uses the
 * shared [AppNoticeBar], never a system Toast or a Snackbar.
 *
 * Source actions are shown only when a real saved `sourceUrl` exists. Optional
 * callbacks add in-place format re-selection or app-only removal without
 * inventing actions for surfaces that cannot perform them. Destructive
 * actions render last, in `error` color.
 */
@Composable
fun SourceActionsMenu(
    sourceUrl: String?,
    title: String,
    filePath: String? = null,
    onChangeFormat: (() -> Unit)? = null,
    onRemoveFromApp: (() -> Unit)? = null,
    onRemoveFromPhone: (() -> Unit)? = null,
    onDetails: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    val hasSource = !sourceUrl.isNullOrBlank() && sourceUrl.startsWith("http")
    val hasPath = !filePath.isNullOrBlank()
    val linkCopiedText = stringResource(R.string.link_copied)
    val pathCopiedText = stringResource(R.string.path_copied)
    val noSourceText = stringResource(R.string.no_source_link)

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
            if (onDetails != null) {
                ExpressiveMenuItem(
                    text = stringResource(R.string.player_details),
                    icon = Icons.Filled.Info,
                    onClick = {
                        expanded = false
                        onDetails()
                    },
                )
            }
            if (hasSource) {
                val url = sourceUrl.orEmpty()
                ExpressiveMenuItem(
                    text = stringResource(R.string.open_source_link),
                    icon = Icons.AutoMirrored.Filled.OpenInNew,
                    onClick = {
                        expanded = false
                        openSource(context, url) { notice = noSourceText }
                    },
                )
                if (onChangeFormat != null) {
                    ExpressiveMenuItem(
                        text = stringResource(R.string.change_format),
                        icon = Icons.Filled.Tune,
                        onClick = {
                            expanded = false
                            onChangeFormat()
                        },
                    )
                }
                ExpressiveMenuItem(
                    text = stringResource(R.string.copy_link),
                    icon = Icons.Filled.ContentCopy,
                    onClick = {
                        expanded = false
                        copySource(context, url)
                        notice = linkCopiedText
                    },
                )
                ExpressiveMenuItem(
                    text = stringResource(R.string.share_link),
                    icon = Icons.Filled.Share,
                    onClick = {
                        expanded = false
                        shareSource(context, url, title)
                    },
                )
            } else if (onChangeFormat != null) {
                ExpressiveMenuItem(
                    text = stringResource(R.string.change_format),
                    icon = Icons.Filled.Tune,
                    onClick = {
                        expanded = false
                        onChangeFormat()
                    },
                )
            }
            if (hasPath) {
                val path = filePath.orEmpty()
                ExpressiveMenuItem(
                    text = stringResource(R.string.copy_path),
                    icon = Icons.Filled.ContentCopy,
                    onClick = {
                        expanded = false
                        copySource(context, path)
                        notice = pathCopiedText
                    },
                )
            }
            // One destructive entry only. The old menu offered "remove from app"
            // and "delete from phone" as two separate items that both opened the
            // same confirmation dialog, which made the choice look like it had
            // already been made. The dialog owns the two explicit outcomes.
            val deleteAction = onRemoveFromApp ?: onRemoveFromPhone
            if (deleteAction != null) {
                ExpressiveMenuItem(
                    text = stringResource(R.string.delete),
                    icon = Icons.Filled.Delete,
                    onClick = {
                        expanded = false
                        deleteAction()
                    },
                    destructive = true,
                )
            }
        }
    }

    AppNoticeBar(message = notice, onDismiss = { notice = null })
}

private fun openSource(context: Context, url: String, onFailure: () -> Unit) {
    if (url.isBlank()) return
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
    runCatching { context.startActivity(intent) }.onFailure { onFailure() }
}

private fun copySource(context: Context, url: String) {
    if (url.isBlank()) return
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText("link", url))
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
