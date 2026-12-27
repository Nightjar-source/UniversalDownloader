package com.karrar.downloadmanager.core.designsystem

import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.navigation3.ui.LocalNavAnimatedContentScope

/**
 * The shared transition scope owned by the root [androidx.compose.animation.SharedTransitionLayout].
 * NavDisplay receives the same instance, so a thumb in the library and the
 * player surface an entry deeper animate as one continuous object instead of
 * cross-fading two unrelated screens.
 */
val LocalSharedTransitionScope = staticCompositionLocalOf<SharedTransitionScope?> { null }

/** Stable transition key shared by the library card thumb and the player surface. */
fun mediaTransitionKey(id: Long): String = "media-$id"

/**
 * Tags a media surface with the shared element keyed by the library item id.
 * Falls back to the untouched modifier whenever the screen is rendered outside
 * a NavDisplay/shared-transition host (previews, tests).
 */
@Composable
fun Modifier.sharedMediaElement(key: Any): Modifier {
    val shared = LocalSharedTransitionScope.current ?: return this
    val animatedScope = LocalNavAnimatedContentScope.current
    val state = with(shared) { rememberSharedContentState(key) }
    return with(shared) {
        this@sharedMediaElement.sharedElement(
            state,
            animatedScope,
            boundsTransform = { _, _ -> spring(dampingRatio = 0.92f, stiffness = 380f) },
        )
    }
}
