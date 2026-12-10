package com.karrar.downloadmanager.core.designsystem

import androidx.compose.animation.core.animateDpAsState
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
    navigationBarsBottom() + if (withNavigationBar) 100.dp else 28.dp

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
) {
    // The status-bar strip stays transparent: content keeps scrolling underneath
    // it, with no opaque band, while the bar itself floats below. On scroll the
    // bar tightens + rounds itself with spring physics instead of jumping.
    val springSpec = spring<Dp>(dampingRatio = MotionTokens.PressDampingRatio, stiffness = MotionTokens.PressStiffness)
    val horizontalMargin by animateDpAsState(
        targetValue = if (scrolled) 4.dp else 12.dp,
        animationSpec = springSpec,
        label = "top-bar-margin",
    )
    val verticalMargin by animateDpAsState(
        targetValue = if (scrolled) 4.dp else 8.dp,
        animationSpec = springSpec,
        label = "top-bar-vertical",
    )
    val cornerRadius by animateDpAsState(
        targetValue = if (scrolled) 18.dp else 28.dp,
        animationSpec = springSpec,
        label = "top-bar-shape",
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding(),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalMargin, vertical = verticalMargin),
            shape = RoundedCornerShape(cornerRadius),
            color = containerColor ?: MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
            contentColor = onContainerColor ?: MaterialTheme.colorScheme.onSurface,
            tonalElevation = 4.dp,
            shadowElevation = 4.dp,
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
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    subtitle?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.labelSmall,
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
    }
}
