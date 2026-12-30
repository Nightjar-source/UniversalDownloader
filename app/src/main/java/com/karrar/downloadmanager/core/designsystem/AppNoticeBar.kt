package com.karrar.downloadmanager.core.designsystem

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Which icon and tint a notice carries. */
enum class NoticeKind {
    INFO,
    SUCCESS,
    ERROR,
    WARNING,
    DOWNLOAD,
}

/** Where the island enters from. */
enum class NoticePosition { TOP, BOTTOM }

private enum class DismissDir { LEFT, RIGHT, DOWN, UP, AUTO }

/**
 * Dynamic-island notice: floats above app content (and above the format sheet
 * when embedded inside it). It enters with a springy "liquid" drop, hugs the
 * text width, and is dismissed by dragging it sideways or down - the capsule
 * flies off the actual screen edge it was heading toward (not fading in place).
 * It also auto-dismisses after [durationMs].
 */
@Composable
fun AppNoticeBar(
    message: String?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    kind: NoticeKind = NoticeKind.INFO,
    durationMs: Long = 5_000L,
    position: NoticePosition = NoticePosition.TOP,
    /**
     * Renders in place instead of a [Popup]. A Popup sits under the
     * `ModalBottomSheet` window, so a sheet that needs its own notice passes
     * `embedded = true` and hosts the island inside its own layout (overlaying
     * the sheet content, not inside the scroll list).
     */
    embedded: Boolean = false,
    /** Optional inline action (for example "Open browser" on a login-gated failure). */
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    var lastText by remember { mutableStateOf<String?>(null) }
    var dismissedTo by remember { mutableStateOf(DismissDir.AUTO) }
    LaunchedEffect(message) {
        if (message != null) {
            lastText = message
            dismissedTo = DismissDir.AUTO
            delay(durationMs)
            onDismiss()
        } else {
            delay(420L)
            lastText = null
            dismissedTo = DismissDir.AUTO
        }
    }

    val visible = message != null
    val shown = (message ?: lastText) ?: return
    val resolvedKind = if (kind == NoticeKind.INFO) inferNoticeKind(shown) else kind
    val exit = when (dismissedTo) {
        DismissDir.LEFT -> slideOutHorizontally(animationSpec = spring(dampingRatio = 0.96f, stiffness = 320f)) { -it * 2 } + fadeOut(animationSpec = spring(stiffness = 500f))
        DismissDir.RIGHT -> slideOutHorizontally(animationSpec = spring(dampingRatio = 0.96f, stiffness = 320f)) { it * 2 } + fadeOut(animationSpec = spring(stiffness = 500f))
        DismissDir.DOWN -> slideOutVertically(animationSpec = spring(dampingRatio = 0.96f, stiffness = 320f)) { it * 2 } + fadeOut(animationSpec = spring(stiffness = 500f))
        DismissDir.UP -> slideOutVertically(animationSpec = spring(dampingRatio = 0.96f, stiffness = 320f)) { -it * 2 } + fadeOut(animationSpec = spring(stiffness = 500f))
        DismissDir.AUTO -> noticeExit(position)
    }
    val enter = noticeEnter(position)

    val content: @Composable () -> Unit = {
        AnimatedVisibility(visible = visible, enter = enter, exit = exit) {
            NoticeSurface(
                text = shown,
                kind = resolvedKind,
                position = position,
                actionLabel = actionLabel,
                onAction = onAction,
                onDismissed = { dir ->
                    dismissedTo = dir
                    onDismiss()
                },
            )
        }
    }

    if (embedded) {
        Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            content()
        }
        return
    }

    Popup(
        alignment = if (position == NoticePosition.TOP) Alignment.TopCenter else Alignment.BottomCenter,
        properties = PopupProperties(focusable = false),
    ) {
        Box(
            modifier = modifier
                .let {
                    if (position == NoticePosition.TOP) {
                        it.statusBarsPadding().padding(top = 72.dp, start = 16.dp, end = 16.dp, bottom = 8.dp)
                    } else {
                        it.navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 72.dp)
                    }
                },
        ) {
            content()
        }
    }
}

@Composable
private fun NoticeSurface(
    text: String,
    kind: NoticeKind,
    position: NoticePosition,
    actionLabel: String?,
    onAction: (() -> Unit)?,
    onDismissed: (DismissDir) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val offsetX = remember { Animatable(0f) }
    val offsetY = remember { Animatable(0f) }
    val density = LocalDensity.current
    val threshold = with(density) { 72.dp.toPx() }
    val edge = with(density) { 900.dp.toPx() }

    val isDark = isSystemInDarkTheme()
    val pillShape = RoundedCornerShape(50)
    val accent = kind.tint()
    val baseColor = kind.containerColor()
    Surface(
        modifier = Modifier
            .offset { IntOffset(offsetX.value.roundToInt(), offsetY.value.roundToInt()) }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragEnd = {
                        val x = offsetX.value
                        val y = offsetY.value
                        val dir = when {
                            abs(x) > abs(y) && x > threshold -> DismissDir.RIGHT
                            abs(x) > abs(y) && x < -threshold -> DismissDir.LEFT
                            y > threshold -> DismissDir.DOWN
                            y < -threshold && position == NoticePosition.BOTTOM -> DismissDir.UP
                            else -> null
                        }
                        if (dir != null) {
                            scope.launch {
                                when (dir) {
                                    DismissDir.RIGHT -> offsetX.animateTo(edge, spring(stiffness = 420f))
                                    DismissDir.LEFT -> offsetX.animateTo(-edge, spring(stiffness = 420f))
                                    DismissDir.DOWN -> offsetY.animateTo(edge, spring(stiffness = 420f))
                                    DismissDir.UP -> offsetY.animateTo(-edge, spring(stiffness = 420f))
                                    DismissDir.AUTO -> Unit
                                }
                                onDismissed(dir)
                            }
                        } else {
                            scope.launch {
                                launch { offsetX.animateTo(0f, spring(dampingRatio = 0.82f, stiffness = 520f)) }
                                launch { offsetY.animateTo(0f, spring(dampingRatio = 0.82f, stiffness = 520f)) }
                            }
                        }
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        scope.launch {
                            offsetX.snapTo(offsetX.value + dragAmount.x)
                            // allow downward drag naturally; slight upward resistance for top notices
                            val nextY = offsetY.value + dragAmount.y
                            val limited = if (position == NoticePosition.TOP) nextY.coerceAtLeast(-24f) else nextY
                            offsetY.snapTo(limited)
                        }
                    },
                )
            }
            .widthIn(min = 160.dp, max = 520.dp)
            .graphicsLayer {
                // Subtle 3D depth: slight scale response to drag.
                val drag = (abs(offsetX.value) + abs(offsetY.value)) / (edge / 2f)
                val s = (1f - (drag * 0.03f)).coerceIn(0.96f, 1f)
                scaleX = s
                scaleY = s
            },
        shape = pillShape,
        color = baseColor.copy(alpha = if (isDark) 0.90f else 0.96f),
        contentColor = kind.contentColor(),
        shadowElevation = 24.dp,
        tonalElevation = 12.dp,
        border = MaterialGlassDefaults.noticeBorder(accent = accent, dark = isDark, width = 1.25.dp),
    ) {
        Row(
            modifier = Modifier
                .materialGlassSheen(
                    shape = pillShape,
                    accent = accent,
                    dark = isDark,
                    strokeWidth = 0.8.dp,
                )
                .padding(start = 10.dp, end = 18.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .background(accent.copy(alpha = if (isDark) 0.18f else 0.14f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = kind.icon(),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = accent,
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium.centered(),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 360.dp),
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.width(2.dp))
                TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), 
                    onClick = onAction,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.heightIn(min = 30.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = kind.tint()),
                ) {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

private fun noticeEnter(position: NoticePosition): androidx.compose.animation.EnterTransition {
    val vertical = if (position == NoticePosition.TOP) {
        slideInVertically(animationSpec = spring(dampingRatio = 0.78f, stiffness = 320f)) { -it }
    } else {
        slideInVertically(animationSpec = spring(dampingRatio = 0.78f, stiffness = 320f)) { it }
    }
    return fadeIn(animationSpec = spring(stiffness = 360f)) +
        vertical +
        scaleIn(animationSpec = spring(dampingRatio = 0.72f, stiffness = 320f), initialScale = 0.88f)
}

private fun noticeExit(position: NoticePosition): androidx.compose.animation.ExitTransition {
    val vertical = if (position == NoticePosition.TOP) {
        slideOutVertically(animationSpec = spring(dampingRatio = 0.96f, stiffness = 420f)) { -it / 2 }
    } else {
        slideOutVertically(animationSpec = spring(dampingRatio = 0.96f, stiffness = 420f)) { it / 2 }
    }
    return fadeOut(animationSpec = spring(stiffness = 600f)) +
        vertical +
        scaleOut(animationSpec = spring(dampingRatio = 0.96f, stiffness = 420f), targetScale = 0.94f)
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
    NoticeKind.SUCCESS -> Color(0xFF4ADE80)
    NoticeKind.ERROR -> Color(0xFFFF5449)
    NoticeKind.WARNING -> Color(0xFFFFB454)
    NoticeKind.DOWNLOAD -> MaterialTheme.colorScheme.primary
}

@Composable
private fun NoticeKind.containerColor(): Color = when (this) {
    NoticeKind.INFO -> MaterialTheme.colorScheme.surfaceContainerHigh
    NoticeKind.SUCCESS -> Color(0xFF1B3A2A)
    NoticeKind.ERROR -> Color(0xFF4A1C1F)
    NoticeKind.WARNING -> Color(0xFF3A2E16)
    NoticeKind.DOWNLOAD -> MaterialTheme.colorScheme.surfaceContainerHigh
}

@Composable
private fun NoticeKind.contentColor(): Color = when (this) {
    NoticeKind.INFO -> MaterialTheme.colorScheme.onSurface
    NoticeKind.SUCCESS -> Color(0xFFEAF7EF)
    NoticeKind.ERROR -> Color(0xFFFDEAEA)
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
