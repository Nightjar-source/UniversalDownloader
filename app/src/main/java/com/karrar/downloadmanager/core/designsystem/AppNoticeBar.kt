package com.karrar.downloadmanager.core.designsystem

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.slideOutHorizontally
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
    var dismissedToEnd by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(message) {
        if (message != null) {
            lastText = message
            dismissedToEnd = null
            delay(durationMs)
            onDismiss()
        } else {
            delay(420L)
            lastText = null
            dismissedToEnd = null
        }
    }

    val visible = message != null
    val shown = (message ?: lastText) ?: return
    val resolvedKind = if (kind == NoticeKind.INFO) inferNoticeKind(shown) else kind
    val exit = when (dismissedToEnd) {
        true -> slideOutHorizontally(animationSpec = spring(dampingRatio = 0.92f, stiffness = 420f)) { it * 2 }
        false -> slideOutHorizontally(animationSpec = spring(dampingRatio = 0.92f, stiffness = 420f)) { -it * 2 }
        null -> LiquidMotion.noticeExit()
    }

    if (embedded) {
        Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            AnimatedVisibility(
                visible = visible,
                enter = LiquidMotion.noticeEnter(),
                exit = exit,
            ) {
                NoticeSurface(
                    text = shown,
                    kind = resolvedKind,
                    onDismissed = { toEnd ->
                        dismissedToEnd = toEnd
                        onDismiss()
                    },
                )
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
            exit = exit,
            modifier = modifier
                .statusBarsPadding()
                .padding(top = 72.dp, start = 16.dp, end = 16.dp, bottom = 8.dp),
        ) {
            NoticeSurface(
                text = shown,
                kind = resolvedKind,
                onDismissed = { toEnd ->
                    dismissedToEnd = toEnd
                    onDismiss()
                },
            )
        }
    }
}

@Composable
private fun NoticeSurface(text: String, kind: NoticeKind, onDismissed: (toEnd: Boolean) -> Unit) {
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            val dismissed = value != SwipeToDismissBoxValue.Settled
            if (dismissed) {
                onDismissed(value == SwipeToDismissBoxValue.StartToEnd)
            }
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
            color = kind.containerColor(),
            contentColor = kind.contentColor(),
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
    NoticeKind.SUCCESS -> Color(0xFF2E9B5F)
    NoticeKind.ERROR -> Color(0xFFD64545)
    NoticeKind.WARNING -> Color(0xFFE39A2D)
    NoticeKind.DOWNLOAD -> MaterialTheme.colorScheme.primary
}

@Composable
private fun NoticeKind.containerColor(): Color = when (this) {
    NoticeKind.INFO -> MaterialTheme.colorScheme.surfaceContainerHigh
    NoticeKind.SUCCESS -> Color(0xFF1F3A2A)
    NoticeKind.ERROR -> Color(0xFF3D1F22)
    NoticeKind.WARNING -> Color(0xFF3A2E16)
    NoticeKind.DOWNLOAD -> MaterialTheme.colorScheme.surfaceContainerHigh
}

@Composable
private fun NoticeKind.contentColor(): Color = when (this) {
    NoticeKind.INFO -> MaterialTheme.colorScheme.onSurface
    NoticeKind.SUCCESS -> Color(0xFFEAF7EF)
    NoticeKind.ERROR -> Color(0xFFFBEAEA)
    NoticeKind.WARNING -> Color(0xFFFFF6DF)
    NoticeKind.DOWNLOAD -> MaterialTheme.colorScheme.onSurface
}

private fun inferNoticeKind(text: String): NoticeKind {
    val t = text.lowercase()
    val error = listOf("فشل", "خطأ", "error", "failed", "unsupported", "لا يمكن", "تعذّر", "تعذر")
    val warning = listOf("غير مسموح", "غير متصل", "موجود", "سابق", "already", "duplicate", "offline", "blocked", "محظور", "تنبيه")
    val success = listOf("نجاح", "اكتمل", "تم ", "بدأ", "completed", "success", "started")
    return when {
        error.any { t.contains(it.lowercase()) } -> NoticeKind.ERROR
        warning.any { t.contains(it.lowercase()) } -> NoticeKind.WARNING
        success.any { t.contains(it.lowercase()) } -> NoticeKind.SUCCESS
        else -> NoticeKind.INFO
    }
}
