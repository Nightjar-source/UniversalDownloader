package com.karrar.downloadmanager.core.designsystem

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Luminous glow around a key action, following the button shape (not a rotating
 * circular sweep).
 *
 * A soft multi-color gradient slides along the shape's outline and a faint
 * interior wash pulses gently. The outline/path are cached; only the animated
 * gradient offset and pulse alpha change per frame, so there is no relayout or
 * recomposition.
 */
private val LUMINOUS_PALETTE = listOf(
    Color(0xFFB9A7FF),
    Color(0xFF8AD8FF),
    Color(0xFF9CF7D9),
    Color(0xFFFFD27A),
    Color(0xFFFFB7DE),
    Color(0xFFB9A7FF),
    Color(0xFF8AD8FF),
)

@Composable
fun Modifier.luminousAura(
    shape: Shape,
    borderWidth: Dp = 1.6.dp,
    glowWidth: Dp = 6.dp,
    active: Boolean = true,
): Modifier {
    if (!active) return this
    val transition = rememberInfiniteTransition(label = "luminous-aura")
    val shift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5200, easing = LinearEasing),
        ),
        label = "luminous-shift",
    )
    val pulse by transition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "luminous-pulse",
    )
    return this.then(
        Modifier.drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            val path = Path().apply {
                when (outline) {
                    is Outline.Rounded -> addRoundRect(outline.roundRect)
                    is Outline.Rectangle -> addRect(outline.rect)
                    is Outline.Generic -> addPath(outline.path)
                }
            }
            val softStroke = Stroke(width = glowWidth.toPx())
            val rimStroke = Stroke(width = borderWidth.toPx())
            onDrawBehind {
                // Slide a linear gradient across the shape bounds; the stroke/fill is
                // clipped to the button path so the color follows the shape itself.
                val travel = (size.width + size.height).coerceAtLeast(1f)
                val startX = -travel + (travel * 2f * shift)
                val brush = Brush.linearGradient(
                    colors = LUMINOUS_PALETTE,
                    start = Offset(startX, 0f),
                    end = Offset(startX + travel, size.height),
                )
                drawPath(path, brush = brush, alpha = 0.10f * pulse)
                drawPath(path, brush = brush, alpha = 0.22f * pulse, style = softStroke)
                drawPath(path, brush = brush, alpha = 0.92f, style = rimStroke)
            }
        },
    )
}
