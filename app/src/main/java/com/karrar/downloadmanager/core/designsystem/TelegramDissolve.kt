package com.karrar.downloadmanager.core.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Telegram-inspired particle scatter / dissolve animation for removing cards
 * (single item or bulk "delete all / delete selected").
 *
 * When [dissolving] flips to true, the card gently shrinks and fades while
 * seeded specks drift outward and upward like dissolving dust, then calls
 * [onDissolved] so the caller removes the item cleanly from state/database.
 */
@Composable
fun DissolvingBox(
    dissolving: Boolean,
    onDissolved: () -> Unit,
    modifier: Modifier = Modifier,
    seed: Int = 0,
    particleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    content: @Composable () -> Unit,
) {
    val progress = remember { Animatable(0f) }
    val particles = remember(seed) {
        val rng = Random(seed * 31 + 17)
        List(34) {
            val angle = rng.nextDouble(0.0, 2.0 * PI).toFloat()
            val speed = 0.28f + rng.nextFloat() * 0.92f
            Particle(
                rx = rng.nextFloat(),
                ry = rng.nextFloat(),
                vx = cos(angle) * speed,
                vy = sin(angle) * speed - 0.85f, // slight upward drift like Telegram
                radiusDp = 1.6f + rng.nextFloat() * 2.8f,
                useAccent = rng.nextFloat() < 0.35f,
            )
        }
    }

    LaunchedEffect(dissolving) {
        if (dissolving) {
            progress.snapTo(0f)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 390, easing = FastOutSlowInEasing),
            )
            onDissolved()
        } else if (progress.value != 0f) {
            progress.snapTo(0f)
        }
    }

    val p = progress.value
    Box(
        modifier = modifier
            .graphicsLayer {
                if (p > 0f) {
                    val s = 1f - p * 0.10f
                    scaleX = s
                    scaleY = s
                    alpha = (1f - p * 1.18f).coerceIn(0f, 1f)
                }
            }
            .drawWithContent {
                drawContent()
                if (p > 0.02f) {
                    val scatter = 46.dp.toPx() * p
                    val particleAlpha = ((1f - p) * 1.15f).coerceIn(0f, 0.92f)
                    particles.forEach { pt ->
                        val startX = pt.rx * size.width
                        val startY = pt.ry * size.height
                        val x = startX + pt.vx * scatter
                        val y = startY + pt.vy * scatter
                        val r = (pt.radiusDp.dp.toPx() * (1f - p * 0.55f)).coerceAtLeast(0.5f)
                        val color = (if (pt.useAccent) accentColor else particleColor)
                            .copy(alpha = particleAlpha)
                        drawCircle(
                            color = color,
                            radius = r,
                            center = Offset(x, y),
                        )
                    }
                }
            },
    ) {
        content()
    }
}

private data class Particle(
    val rx: Float,
    val ry: Float,
    val vx: Float,
    val vy: Float,
    val radiusDp: Float,
    val useAccent: Boolean,
)

/**
 * Smooth M3 Expressive scale spring for card selection / long-press state.
 */
@Composable
fun Modifier.expressiveSelectionScale(selected: Boolean): Modifier {
    val scale by animateFloatAsState(
        targetValue = if (selected) 0.965f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
        label = "card-selection-scale",
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
