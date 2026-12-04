package com.karrar.downloadmanager.core.designsystem

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext

/**
 * Material 3 Expressive custom shader effect.
 *
 * Uses Android `RuntimeShader` (AGSL) on API 33+, draws content first, then a
 * subtle overlay. On API 24-32 it is a no-op so the app remains functional.
 * The shader source is `assets/shaders/karrar_expressive.agsl`.
 */
fun Modifier.karrarExpressiveShader(
    color: Color,
    accent: Color,
    intensity: Float = 0.12f,
    enabled: Boolean = true,
): Modifier = composed {
    if (!enabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return@composed this

    val context = LocalContext.current
    val source = remember(context) {
        runCatching {
            context.assets.open("shaders/karrar_expressive.agsl").bufferedReader().use { it.readText() }
        }.getOrNull()
    } ?: return@composed this

    val shader = remember(source) { RuntimeShader(source) }

    drawWithContent {
        drawContent()
        runCatching {
            shader.setFloatUniform("uResolution", size.width, size.height)
            shader.setFloatUniform("uIntensity", intensity.coerceIn(0f, 0.45f))
            shader.setColorUniform("uColor", color.toArgb())
            shader.setColorUniform("uAccent", accent.toArgb())
            drawRect(brush = ShaderBrush(shader), blendMode = BlendMode.Overlay)
        }
    }
}
