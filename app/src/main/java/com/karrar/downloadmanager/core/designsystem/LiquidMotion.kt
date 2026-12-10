package com.karrar.downloadmanager.core.designsystem

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.TransformOrigin

/**
 * Material 3 Expressive motion for every floating surface the app owns:
 * the fetching sheet, the share overlay, notices, dialogs and accordions.
 *
 * All of them are springs, never timed slides. The entry is slightly
 * under-damped so the surface settles like a liquid drop; the exit is
 * critically damped so it leaves without wobbling. Because springs are
 * reversible, interrupting an open with a close retargets instead of jumping.
 *
 * `ModalBottomSheet` itself already reads `MotionScheme.expressive()` from
 * `MaterialExpressiveTheme`, so only the surfaces around it need this file.
 */
object LiquidMotion {

    // Entry: soft overshoot. Exit: fast and clean. Values live in MotionTokens
    // so the sheet, the list rows and the toasts share one physics.
    private const val ENTER_DAMPING = MotionTokens.FadeInDampingRatio
    private const val ENTER_STIFFNESS = MotionTokens.FadeInStiffness
    private const val EXIT_DAMPING = MotionTokens.ExitDampingRatio
    private const val EXIT_STIFFNESS = MotionTokens.PopStiffness

    /** A bottom sheet rising from the bottom edge, pinned to it while scaling. */
    fun sheetEnter(): EnterTransition =
        slideInVertically(
            animationSpec = spring(dampingRatio = ENTER_DAMPING, stiffness = ENTER_STIFFNESS),
            initialOffsetY = { it },
        ) + fadeIn(animationSpec = spring(stiffness = 650f)) +
            scaleIn(
                animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f),
                initialScale = 0.92f,
                transformOrigin = TransformOrigin(0.5f, 1f),
            )

    fun sheetExit(): ExitTransition =
        slideOutVertically(
            animationSpec = spring(dampingRatio = EXIT_DAMPING, stiffness = EXIT_STIFFNESS),
            targetOffsetY = { it },
        ) + fadeOut(animationSpec = spring(stiffness = 800f)) +
            scaleOut(
                animationSpec = spring(dampingRatio = EXIT_DAMPING, stiffness = EXIT_STIFFNESS),
                targetScale = 0.95f,
                transformOrigin = TransformOrigin(0.5f, 1f),
            )

    /** A floating card or dialog: grows out of its own centre. */
    fun popEnter(): EnterTransition =
        fadeIn(animationSpec = spring(stiffness = 550f)) +
            scaleIn(
                animationSpec = spring(dampingRatio = 0.8f, stiffness = 400f),
                initialScale = 0.88f,
            )

    fun popExit(): ExitTransition =
        fadeOut(animationSpec = spring(stiffness = 800f)) +
            scaleOut(
                animationSpec = spring(dampingRatio = EXIT_DAMPING, stiffness = EXIT_STIFFNESS),
                targetScale = 0.94f,
            )

    /** The small pill toast at the top of the browser. */
    fun noticeEnter(): EnterTransition =
        fadeIn(animationSpec = spring(stiffness = 650f)) +
            slideInVertically(
                animationSpec = spring(dampingRatio = 0.8f, stiffness = 420f),
            ) { -it / 2 } +
            scaleIn(
                animationSpec = spring(dampingRatio = 0.82f, stiffness = 440f),
                initialScale = 0.9f,
                transformOrigin = TransformOrigin(0.5f, 0f),
            )

    fun noticeExit(): ExitTransition =
        fadeOut(animationSpec = spring(stiffness = 850f)) +
            slideOutVertically(
                animationSpec = spring(dampingRatio = EXIT_DAMPING, stiffness = 520f),
            ) { -it / 3 } +
            scaleOut(
                animationSpec = spring(dampingRatio = EXIT_DAMPING, stiffness = 520f),
                targetScale = 0.94f,
                transformOrigin = TransformOrigin(0.5f, 0f),
            )

    /** Accordion blocks inside the format sheet: grow downward, no fade jump. */
    fun accordionEnter(): EnterTransition =
        fadeIn(animationSpec = spring(stiffness = 600f)) +
            expandVertically()

    fun accordionExit(): ExitTransition =
        fadeOut(animationSpec = spring(stiffness = 800f)) +
            shrinkVertically()

    private fun expandVertically(): EnterTransition =
        androidx.compose.animation.expandVertically(
            animationSpec = spring(dampingRatio = 0.84f, stiffness = 420f),
            expandFrom = androidx.compose.ui.Alignment.Top,
        )

    private fun shrinkVertically(): ExitTransition =
        androidx.compose.animation.shrinkVertically(
            animationSpec = spring(dampingRatio = EXIT_DAMPING, stiffness = 520f),
            shrinkTowards = androidx.compose.ui.Alignment.Top,
        )
}
