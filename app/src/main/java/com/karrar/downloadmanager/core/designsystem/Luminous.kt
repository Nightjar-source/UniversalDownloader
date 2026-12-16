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
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Luminous sweep gradient around a key action.
 *
 * Google's Material 3 Expressive guidance ("luminous gradients give
 * intelligence a calm visual pulse") uses slowly moving, soft-spectrum light
 * behind and around primary actions instead of a hard static fill. This
 * modifier paints that same idea with one rotating sweep gradient: a faint
 * interior wash, a soft halo and a crisp luminous rim. Everything is computed
 * once in [drawWithCache] and only the rotation angle changes per frame, so it
 * never triggers relayout or recomposition of its children.
 */
private val LUMINOUS_PALETTE = listOf(
    Color(0xFFB9A7FF),
    Color(0xFF8AD8FF),
    Color(0xFF9CF7D9),
    Color(0xFFFFD27A),
    Color(0xFFFFB7DE),
    Color(0xFFB9A7FF),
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
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6400, easing = LinearEasing),
        ),
        label = "luminous-angle",
    )
    val pulse by transition.animateFloat(
        initialValue = 0.58f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = FastOutSlowInEasing),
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
            val center = Offset(size.width / 2f, size.height / 2f)
            val brush = Brush.sweepGradient(LUMINOUS_PALETTE, center)
            val softStroke = Stroke(width = glowWidth.toPx())
            val rimStroke = Stroke(width = borderWidth.toPx())
            onDrawBehind {
                // Calm interior light, a soft halo and the crisp luminous rim.
                rotate(angle, center) {
                    drawPath(path, brush = brush, alpha = 0.12f * pulse)
                }
                rotate(angle + 35f, center) {
                    drawPath(path, brush = brush, alpha = 0.26f * pulse, style = softStroke)
                }
                rotate(angle + 35f, center) {
                    drawPath(path, brush = brush, alpha = 0.95f, style = rimStroke)
                }
            }
        },
    )
}
