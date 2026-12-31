package com.karrar.downloadmanager.core.designsystem

/**
 * Shared expressive motion tokens. Springs replace linear/timed animation in
 * navigation, press, player, top-bar and scrubbing motion. Reversible springs
 * cancel and re-target smoothly when direction or destination changes.
 */
object MotionTokens {
    const val PressDampingRatio = 0.76f
    const val PressStiffness = 360f
    const val PageDampingRatio = 0.80f
    const val PageStiffness = 380f
    const val PopStiffness = 500f
    const val TabStiffness = 900f
    const val PlayerDampingRatio = 0.82f
    const val PlayerStiffness = 380f
    const val ScrubDampingRatio = 0.9f
    const val ScrubStiffness = 600f
    const val LiquidStiffness = 360f
    // Liquid appearance/disappearance: a gentle overshoot on entry, a clean
    // damped exit so lists and sheets leave without bouncing.
    const val FadeInDampingRatio = 0.74f
    const val FadeInStiffness = 420f
    const val ExitDampingRatio = 0.92f
}
