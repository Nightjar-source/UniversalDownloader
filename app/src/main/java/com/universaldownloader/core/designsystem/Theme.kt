package com.universaldownloader.core.designsystem

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.universaldownloader.core.model.AppSettings
import com.universaldownloader.core.model.ThemeMode
import kotlinx.coroutines.flow.Flow

/**
 * Material 3 Expressive shapes: a larger, more rounded scale than the classic
 * M3 baseline, per m3.material.io "the M3 shape scale is more like the type
 * scale, enabling an expressive range of shapes across the UI."
 * Only the verified standard `Shapes` parameters are set.
 */
val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(34.dp),
)

@Composable
fun AppTheme(settings: Flow<AppSettings>, content: @Composable () -> Unit) {
    val current by settings.collectAsState(AppSettings())
    val systemDark = isSystemInDarkTheme()
    val dark = when (current.theme) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val context = LocalContext.current
    val dynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val scheme = when {
        dynamic && dark -> dynamicDarkColorScheme(context)
        dynamic -> dynamicLightColorScheme(context)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = scheme, shapes = ExpressiveShapes, content = content)
}
