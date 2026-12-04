package com.karrar.downloadmanager.core.designsystem

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
// CircleShape/RectangleShape are applied at component level; Shapes in this
// resolved Material3 version exposes only the classic semantic roles.
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.karrar.downloadmanager.core.model.AppSettings
import com.karrar.downloadmanager.core.model.ThemeMode
import kotlinx.coroutines.flow.Flow

/**
 * Material 3 Expressive theme for Karrar Download Manager.
 *
 * Uses the real AndroidX Material3 APIs verified in `androidx-main`:
 * [MaterialExpressiveTheme], [MotionScheme.expressive], semantic [Shapes],
 * dynamic color, typography, and spring physics. Fully rounded shapes are
 * applied at component level. No fake token names. Experimental M3 Expressive
 * APIs are opted in explicitly.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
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

    MaterialExpressiveTheme(
        colorScheme = scheme,
        motionScheme = MotionScheme.expressive(),
        shapes = KarrarExpressiveShapes,
        typography = Typography(),
        content = content,
    )
}

/**
 * Shape scale supported by the app's resolved `androidx.compose.material3`
 * `Shapes` API. Keep fully rounded shapes at component level (buttons/FABs)
 * rather than inventing constructor parameters that the library does not expose.
 */
val KarrarExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

/** Backwards-compatible name used by existing code. */
val ExpressiveShapes: Shapes get() = KarrarExpressiveShapes
