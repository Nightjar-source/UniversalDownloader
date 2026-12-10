package com.karrar.downloadmanager.core.designsystem

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Height of the floating bottom navigation bar, measured by the app shell.
 *
 * The bar is painted above the screens instead of being a `Scaffold` slot, so a
 * bottom-anchored sheet would otherwise slide underneath it. Screens read this
 * value (and fall back to the system navigation inset when it is zero, as with
 * a navigation rail) before pinning anything to the bottom edge.
 */
val LocalBottomChromeInset = staticCompositionLocalOf { 0.dp }

/** System navigation-bar inset, safe to call from any composition. */
@Composable
fun systemBottomInset(): Dp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
