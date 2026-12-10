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
 * The navigation surface the current window must use.
 *
 * Material 3 adaptive navigation suite (official July 2026 guidance):
 * - compact width (< 600dp, phone portrait): bottom navigation bar.
 * - medium width (600–839dp, tablet portrait, unfolded foldable, landscape
 *   phone): navigation rail with always-visible labels.
 * - expanded width (>= 840dp): wide navigation rail (expanded, collapsible).
 *
 * Height is deliberately NOT part of the decision: a landscape phone is only
 * ~360–420dp tall, and the previous height gate forced it back to a bottom bar.
 * The rail content scrolls and owns safe-drawing insets, so even short windows
 * can reach every destination.
 */
enum class NavigationMode { BOTTOM_BAR, RAIL, WIDE_RAIL }

@Composable
fun rememberNavigationMode(): NavigationMode {
    val sizeClass = currentWindowAdaptiveInfoV2().windowSizeClass
    // A phone in landscape is wide (>= 600dp) but very short. Material's wide
    // rail (>= 840dp) assumes a tall window: on a 360dp-tall landscape phone it
    // steals half the width and clips its own header/items. Short windows keep
    // the compact rail, which fits four labelled destinations without cutting.
    val shortWindow = !sizeClass.isHeightAtLeastBreakpoint(
        WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND
    )
    return when {
        !shortWindow && sizeClass.isWidthAtLeastBreakpoint(
            WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND
        ) -> NavigationMode.WIDE_RAIL
        sizeClass.isWidthAtLeastBreakpoint(
            WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND
        ) -> NavigationMode.RAIL
        else -> NavigationMode.BOTTOM_BAR
    }
}
