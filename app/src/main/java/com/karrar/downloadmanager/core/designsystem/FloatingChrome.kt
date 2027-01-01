package com.karrar.downloadmanager.core.designsystem

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Edge-to-edge helpers shared by every screen.
 *
 * Content scrolls behind the status bar and the floating navigation bar; the
 * bar surfaces float above it, so lists only reserve their own breathing room
 * through `contentPadding` instead of drawing an opaque band.
 */

@Composable
fun statusBarsTop(): Dp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

@Composable
fun navigationBarsBottom(): Dp =
    WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

/** Top content inset that clears the floating top bar (56 dp + margins). */
@Composable
fun listTopInset(): Dp = statusBarsTop() + 80.dp

/** Bottom content inset that clears the floating navigation bar. */
@Composable
fun listBottomInset(withNavigationBar: Boolean): Dp =
    navigationBarsBottom() + if (withNavigationBar) 74.dp else 22.dp

/**
 * Detached, rounded top bar that floats above scrolling content (M3 Expressive
 * surface treatment). It owns the status-bar inset, so screens must not add
 * `statusBarsPadding()` themselves.
 */
@Composable
fun FloatingTopBar(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    /** True once content has scrolled; the bar tightens with spring motion. */
    scrolled: Boolean = false,
    /** Site colour for the browser; null keeps the M3 Expressive app surface. */
    containerColor: Color? = null,
    /** Contrasting text/icons on the site colour. */
    onContainerColor: Color? = null,
    /**
     * One UI style address bar: a near-stadium container while at rest that
     * tightens to a softer rounded rectangle on scroll. Used by the browser only.
     */
    pill: Boolean = false,
    /**
     * Browser-only: the bar is drawn transparent and shadowless over a single
     * site-tinted header band, so the status strip and address bar share one
     * exact colour with one soft rounded edge instead of two surfaces.
     */
    seamlessTint: Boolean = false,
    wrapNavInPill: Boolean = true,
) {
    // The status-bar strip stays transparent: content keeps scrolling underneath
    // it, with no opaque band, while the bar itself floats below. On scroll the
    // bar tightens + rounds itself with spring physics. **No layout values are
    // animated** (margins/size would remeasure every frame); only the drawn
    // corner radius + shadow change, which cannot relayout children.
    val springSpec = spring<Dp>(dampingRatio = 0.76f, stiffness = 320f)
    val cornerRadius by animateDpAsState(
        targetValue = when {
            pill && !scrolled -> 34.dp
            pill -> 22.dp
            scrolled -> 18.dp
            else -> 28.dp
        },
        animationSpec = springSpec,
        label = "top-bar-shape",
    )
    val shadowElevationRaw by animateDpAsState(
        targetValue = if (seamlessTint) 0.dp else if (scrolled) 6.dp else 4.dp,
        animationSpec = springSpec,
        label = "top-bar-shadow",
    )
    // Spring overshoot can dip below the 0dp target; draw APIs that take
    // dimensions reject negatives, so clamp animated dimensions at zero.
    val shadowElevation = shadowElevationRaw.coerceAtLeast(0.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding(),
    ) {
        if (seamlessTint || pill) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = if (pill) 8.dp else 12.dp,
                        vertical = if (pill) 3.dp else 8.dp,
                    ),
                shape = RoundedCornerShape(cornerRadius),
                color = if (seamlessTint) Color.Transparent
                    else containerColor ?: MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                contentColor = onContainerColor ?: MaterialTheme.colorScheme.onSurface,
                tonalElevation = if (seamlessTint || containerColor != null) 0.dp else 4.dp,
                shadowElevation = shadowElevation,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .padding(start = if (navigationIcon != null) 4.dp else 20.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    navigationIcon?.invoke()
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp),
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleLarge.trimmed(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        subtitle?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.labelSmall.trimmed(),
                                color = (onContainerColor ?: MaterialTheme.colorScheme.onSurfaceVariant)
                                    .copy(alpha = 0.78f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    actions()
                }
            }
        } else {
            val isDark = MaterialGlassDefaults.isDarkTheme()
            val surfaceTint = MaterialGlassDefaults.containerColor(
                base = containerColor ?: MaterialTheme.colorScheme.surfaceContainerHigh,
                dark = isDark,
            )
            val contentTint = onContainerColor ?: MaterialTheme.colorScheme.onSurface
            val glassBorder = MaterialGlassDefaults.glassBorder(dark = isDark, width = 1.dp)
            val barShadow = if (scrolled) 3.dp else 1.5.dp
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .animateContentSize(
                        animationSpec = spring(dampingRatio = 0.80f, stiffness = 300f),
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (navigationIcon != null) {
                    if (wrapNavInPill) {
                        Surface(
                            modifier = Modifier.size(52.dp),
                            shape = androidx.compose.foundation.shape.CircleShape,
                            color = surfaceTint,
                            contentColor = contentTint,
                            tonalElevation = 0.dp,
                            shadowElevation = barShadow,
                            border = glassBorder,
                        ) {
                            androidx.compose.foundation.layout.Box(
                                contentAlignment = Alignment.Center,
                            ) {
                                navigationIcon()
                            }
                        }
                    } else {
                        navigationIcon()
                    }
                }
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .animateContentSize(
                            animationSpec = spring(dampingRatio = 0.80f, stiffness = 300f),
                        ),
                    shape = RoundedCornerShape(cornerRadius),
                    color = surfaceTint,
                    contentColor = contentTint,
                    tonalElevation = 0.dp,
                    shadowElevation = barShadow,
                    border = glassBorder,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .padding(horizontal = 18.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleLarge.trimmed(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        subtitle?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.labelSmall.trimmed(),
                                color = contentTint.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    actions()
                }
            }
        }
    }
}

/**
 * Detached 1:1 circular (52dp) Material 3 Expressive navigation button whose
 * entire glass pill shape morphs from a full circle (26dp) into a soft
 * squircle (14dp) with gentle spring scale when pressed.
 */
@Composable
fun ExpressiveCircleNavButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val isDark = MaterialGlassDefaults.isDarkTheme()
    val interactionSource = androidx.compose.runtime.remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val radius by animateDpAsState(
        targetValue = if (pressed) 14.dp else 26.dp,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 420f),
        label = "nav-btn-radius",
    )
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 420f),
        label = "nav-btn-scale",
    )
    val btnShape = RoundedCornerShape(radius)
    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = modifier
            .size(52.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        shape = btnShape,
        color = MaterialGlassDefaults.containerColor(
            base = MaterialTheme.colorScheme.surfaceContainerHigh,
            dark = isDark,
        ),
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 0.dp,
        shadowElevation = if (pressed) 1.dp else 3.dp,
        border = MaterialGlassDefaults.glassBorder(dark = isDark, width = 1.dp),
    ) {
        androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
            content()
        }
    }
}
