package com.karrar.downloadmanager.core.designsystem

import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.window.core.layout.WindowSizeClass

/**
 * Layout tiers for the app shell, derived from the official Material 3 Adaptive
 * window size class instead of measuring the composition with BoxWithConstraints.
 *
 * The breakpoints come from `androidx.window.core.layout.WindowSizeClass`
 * (600 / 840 / 1200 / 1600 dp). `currentWindowAdaptiveInfoV2()` is the current
 * API: the older `currentWindowAdaptiveInfo(supportLargeAndXLargeWidth = ...)`
 * overload is deprecated in adaptive 1.3.0 in favour of the V2 call.
 */
enum class LayoutPane { COMPACT, MEDIUM, EXPANDED, LARGE, EXTRA_LARGE }

/**
 * Pure mapping, unit-testable without an Android runtime: the breakpoint
 * constants are `const val`, so they are inlined at compile time.
 */
fun layoutPaneForWidth(widthDp: Int): LayoutPane = when {
    widthDp >= WindowSizeClass.WIDTH_DP_EXTRA_LARGE_LOWER_BOUND -> LayoutPane.EXTRA_LARGE
    widthDp >= WindowSizeClass.WIDTH_DP_LARGE_LOWER_BOUND -> LayoutPane.LARGE
    widthDp >= WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND -> LayoutPane.EXPANDED
    widthDp >= WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND -> LayoutPane.MEDIUM
    else -> LayoutPane.COMPACT
}

/** True when the shell should use a navigation rail instead of a bottom bar. */
val LayoutPane.usesRail: Boolean
    get() = this != LayoutPane.COMPACT && this != LayoutPane.MEDIUM

/** True when content should be width-capped so lines stay readable. */
val LayoutPane.capsContentWidth: Boolean
    get() = this == LayoutPane.LARGE || this == LayoutPane.EXTRA_LARGE

/** Current layout tier from the Material 3 Adaptive window size class. */
@Composable
fun rememberLayoutPane(): LayoutPane {
    val sizeClass = currentWindowAdaptiveInfoV2().windowSizeClass
    return when {
        sizeClass.isWidthAtLeastBreakpoint(
            WindowSizeClass.WIDTH_DP_EXTRA_LARGE_LOWER_BOUND
        ) -> LayoutPane.EXTRA_LARGE
        sizeClass.isWidthAtLeastBreakpoint(
            WindowSizeClass.WIDTH_DP_LARGE_LOWER_BOUND
        ) -> LayoutPane.LARGE
        sizeClass.isWidthAtLeastBreakpoint(
            WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND
        ) -> LayoutPane.EXPANDED
        sizeClass.isWidthAtLeastBreakpoint(
            WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND
        ) -> LayoutPane.MEDIUM
        else -> LayoutPane.COMPACT
    }
}

/**
 * A navigation rail needs vertical room as well as width. A landscape phone is
 * wide but only ~360dp tall, which clipped the last rail destination (Settings)
 * under the screen edge. Fall back to the bottom bar there and keep the rail for
 * real large windows; the rail content itself also scrolls as a safety net.
 */
@Composable
fun rememberNavigationRailVisible(): Boolean {
    val sizeClass = currentWindowAdaptiveInfoV2().windowSizeClass
    val wide = sizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND)
    val tall = sizeClass.isHeightAtLeastBreakpoint(WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND)
    return wide && tall
}
