package com.universaldownloader.poc.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/**
 * Semantic Material 3 theme (no ad-hoc colour blocks). Uses Material You
 * dynamic colour on Android 12+ and a normal light/dark scheme otherwise —
 * contrast roles come from the system/M3 palettes, not hardcoded tiles.
 */
@Composable
fun PocTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && darkTheme ->
            dynamicDarkColorScheme(context)
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            dynamicLightColorScheme(context)
        darkTheme -> darkColorScheme()
        else -> lightColorScheme()
    }
    // Expressive shape scale: larger, friendlier corners than baseline M3.
    // Local design tokens on top of semantic M3 roles — not a claim of exact
    // upstream numbers (official docs verify the system, not fixed radii).
    val expressiveShapes = Shapes(
        extraSmall = RoundedCornerShape(10.dp),
        small = RoundedCornerShape(16.dp),
        medium = RoundedCornerShape(22.dp),
        large = RoundedCornerShape(28.dp),
        extraLarge = RoundedCornerShape(36.dp),
    )
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography(),
        shapes = expressiveShapes,
        content = content,
    )
}
