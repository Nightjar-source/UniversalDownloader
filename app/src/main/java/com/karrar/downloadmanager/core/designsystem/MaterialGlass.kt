package com.karrar.downloadmanager.core.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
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
 * Translucent, 3D-embossed MaterialGlass styling helpers inspired by
 * `Rahkeen/MaterialGlass` and aligned with Material 3 Expressive surfaces.
 *
 * Uses cached outlines/paths (`drawWithCache`) so rounded popups, floating
 * bars, toasts and buttons get a crisp top specular rim and subtle depth
 * gradient without allocating objects per frame.
 */
object MaterialGlassDefaults {
    @Composable
    fun glassBorder(
        accent: Color = MaterialTheme.colorScheme.primary,
        dark: Boolean = isSystemInDarkTheme(),
        width: Dp = 1.dp,
    ): BorderStroke {
        val topHighlight = Color.White.copy(alpha = if (dark) 0.34f else 0.72f)
        val midRim = accent.copy(alpha = if (dark) 0.22f else 0.20f)
        val bottomEdge = Color.Black.copy(alpha = if (dark) 0.32f else 0.12f)
        return BorderStroke(
            width = width,
            brush = Brush.verticalGradient(
                colors = listOf(topHighlight, midRim, bottomEdge),
            ),
        )
    }

    @Composable
    fun noticeBorder(
        accent: Color,
        dark: Boolean = isSystemInDarkTheme(),
        width: Dp = 1.2.dp,
    ): BorderStroke {
        val topHighlight = Color.White.copy(alpha = if (dark) 0.42f else 0.78f)
        val midAccent = accent.copy(alpha = if (dark) 0.42f else 0.36f)
        val bottomEdge = accent.copy(alpha = if (dark) 0.14f else 0.12f)
        return BorderStroke(
            width = width,
            brush = Brush.verticalGradient(
                colors = listOf(topHighlight, midAccent, bottomEdge),
            ),
        )
    }

    @Composable
    fun containerColor(
        base: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
        dark: Boolean = isSystemInDarkTheme(),
    ): Color = base.copy(alpha = if (dark) 0.90f else 0.94f)
}

/**
 * Adds a subtle 3D inner sheen and top specular highlight following [shape].
 * Intended to sit inside a clipped `Surface` or pill container so the content
 * remains readable while the surface reads as softly embossed glass.
 */
fun Modifier.materialGlassSheen(
    shape: Shape,
    accent: Color = Color.White,
    dark: Boolean = true,
    strokeWidth: Dp = 1.dp,
): Modifier = this.drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val path = Path().apply {
        when (outline) {
            is Outline.Rounded -> addRoundRect(outline.roundRect)
            is Outline.Rectangle -> addRect(outline.rect)
            is Outline.Generic -> addPath(outline.path)
        }
    }
    val topGlaze = Brush.verticalGradient(
        colors = listOf(
            Color.White.copy(alpha = if (dark) 0.16f else 0.42f),
            Color.White.copy(alpha = if (dark) 0.03f else 0.08f),
            Color.Transparent,
        ),
        startY = 0f,
        endY = (size.height * 0.62f).coerceAtLeast(1f),
    )
    val bottomShade = Brush.verticalGradient(
        colors = listOf(
            Color.Transparent,
            Color.Black.copy(alpha = if (dark) 0.18f else 0.06f),
        ),
        startY = size.height * 0.52f,
        endY = size.height.coerceAtLeast(1f),
    )
    val rimBrush = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = if (dark) 0.36f else 0.72f),
            accent.copy(alpha = if (dark) 0.18f else 0.22f),
            Color.Black.copy(alpha = if (dark) 0.22f else 0.08f),
        ),
        start = Offset(0f, 0f),
        end = Offset(size.width * 0.6f, size.height),
    )
    val rimStroke = Stroke(width = strokeWidth.toPx())
    onDrawWithContent {
        drawPath(path, brush = topGlaze)
        drawPath(path, brush = bottomShade)
        drawContent()
        drawPath(path, brush = rimBrush, style = rimStroke)
    }
}
