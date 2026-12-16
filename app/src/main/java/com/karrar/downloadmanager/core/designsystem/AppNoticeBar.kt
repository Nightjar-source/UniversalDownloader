package com.karrar.downloadmanager.core.designsystem

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.delay

/** Which icon and tint a notice carries. */
enum class NoticeKind {
    INFO,
    SUCCESS,
    ERROR,
    WARNING,
    DOWNLOAD,
}

/**
 * A floating, pill-shaped notice shown above every surface (including sheets).
 *
 * It has no close button: it disappears on its own after five seconds or when
 * swiped away, so the pill stays a pure status surface and never grows a tap
 * target that competes with the sheet underneath. The width follows the text
 * instead of stretching to the screen, which is what makes it read as a
 * dynamic-island style capsule rather than a banner.
 */
@Composable
fun AppNoticeBar(
    message: String?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    kind: NoticeKind = NoticeKind.INFO,
    durationMs: Long = 5_000L,
    /**
     * Renders in place instead of a [Popup]. A Popup always sits under the
     * `ModalBottomSheet` window, so a sheet that needs its own notice passes
     * `embedded = true` and hosts the pill inside its own layout.
     */
    embedded: Boolean = false,
) {
    var lastText by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(message) {
        if (message != null) {
            lastText = message
            delay(durationMs)
            onDismiss()
        } else {
            delay(420L)
            lastText = null
        }
    }

    val visible = message != null
    val shown = (message ?: lastText) ?: return

    if (embedded) {
        Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            AnimatedVisibility(
                visible = visible,
                enter = LiquidMotion.noticeEnter(),
                exit = LiquidMotion.noticeExit(),
            ) {
                NoticeSurface(text = shown, kind = kind, onClose = onDismiss)
            }
        }
        return
    }

    Popup(
        alignment = Alignment.TopCenter,
        properties = PopupProperties(focusable = false),
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = LiquidMotion.noticeEnter(),
            exit = LiquidMotion.noticeExit(),
            modifier = modifier
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            NoticeSurface(text = shown, kind = kind, onClose = onDismiss)
        }
    }
}

@Composable
private fun NoticeSurface(text: String, kind: NoticeKind, onClose: () -> Unit) {
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            val dismissed = value != SwipeToDismissBoxValue.Settled
            if (dismissed) onClose()
            dismissed
        },
    )
    SwipeToDismissBox(
        state = dismissState,
        backgroundContent = {},
        enableDismissFromStartToEnd = true,
        enableDismissFromEndToStart = true,
    ) {
        Surface(
            // Adaptive capsule: hugs short text, caps long text, never a full
            // width banner.
            modifier = Modifier.widthIn(min = 160.dp, max = 520.dp),
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shadowElevation = 18.dp,
            tonalElevation = 8.dp,
        ) {
            Row(
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = kind.icon(),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = kind.tint(),
                )
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium.centered(),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 360.dp),
                )
            }
        }
    }
}

private fun NoticeKind.icon(): ImageVector = when (this) {
    NoticeKind.INFO -> Icons.Filled.Info
    NoticeKind.SUCCESS -> Icons.Filled.CheckCircle
    NoticeKind.ERROR -> Icons.Filled.Error
    NoticeKind.WARNING -> Icons.Filled.Warning
    NoticeKind.DOWNLOAD -> Icons.Filled.Download
}

@Composable
private fun NoticeKind.tint(): Color = when (this) {
    NoticeKind.INFO -> MaterialTheme.colorScheme.primary
    NoticeKind.SUCCESS -> MaterialTheme.colorScheme.tertiary
    NoticeKind.ERROR -> MaterialTheme.colorScheme.error
    NoticeKind.WARNING -> MaterialTheme.colorScheme.secondary
    NoticeKind.DOWNLOAD -> MaterialTheme.colorScheme.primary
}
