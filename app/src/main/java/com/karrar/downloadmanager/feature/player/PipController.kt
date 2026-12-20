package com.karrar.downloadmanager.feature.player

import android.app.Activity
import android.app.PictureInPictureParams
import android.os.Build
import android.util.Rational
import androidx.annotation.RequiresApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Single source of truth for picture-in-picture, shared between the activity
 * (which receives the mode callbacks) and the player UI (which hides its
 * controls while floating).
 *
 * Rules kept deliberately simple and honest:
 *  - PiP exists only on Android 8.0+ ([Build.VERSION_CODES.O]). The minimum
 *    SDK is 24, so every API-26 type lives inside [Api26] and is only touched
 *    when [isSupported] is true; the rest of this object is API-24 safe.
 *  - The aspect ratio is taken from the real decoded video/image size, then
 *    clamped to the platform's accepted 1:2.39 .. 2.39:1 window.
 *  - Auto-enter on Home/swipe-up is enabled from Android 12
 *    ([Build.VERSION_CODES.S]); older versions enter from `onUserLeaveHint`.
 */
object PipController {

    /** True while the activity is rendered in the floating PiP window. */
    var inPip by mutableStateOf(false)
        internal set

    /** Set by the player while something is actually playing. */
    var autoEnterEnabled: Boolean = false

    private var aspectWidth: Int = 16
    private var aspectHeight: Int = 9

    val isSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O

    /** Records the real media size and keeps the platform inside its limits. */
    fun setAspect(width: Int, height: Int) {
        val ratio = clampedRatio(width, height)
        aspectWidth = ratio.first
        aspectHeight = ratio.second
    }

    /**
     * Clamps width:height to the range the platform accepts for a PiP window.
     * Pure integer math so it is identical on every device and unit-testable.
     */
    fun clampedRatio(width: Int, height: Int): Pair<Int, Int> {
        if (width <= 0 || height <= 0) return 16 to 9
        val w = width.toLong()
        val h = height.toLong()
        return when {
            w * 100L > h * 239L -> 239 to 100
            h * 100L > w * 239L -> 100 to 239
            else -> width to height
        }
    }

    fun enter(activity: Activity) {
        if (!isSupported) return
        runCatching { Api26.enter(activity, aspectWidth, aspectHeight, autoEnterEnabled) }
    }

    /** Pushes the current aspect ratio / auto-enter flag to the system. */
    fun sync(activity: Activity) {
        if (!isSupported) return
        runCatching { Api26.sync(activity, aspectWidth, aspectHeight, autoEnterEnabled) }
    }

    /** Disables auto-enter when the player screen no longer offers PiP. */
    fun clear(activity: Activity) {
        if (!isSupported) return
        runCatching { Api26.sync(activity, aspectWidth, aspectHeight, /* autoEnter = */ false) }
    }

    /** Every reference to an API-26 class is isolated here. */
    @RequiresApi(Build.VERSION_CODES.O)
    private object Api26 {
        fun enter(activity: Activity, width: Int, height: Int, autoEnter: Boolean) {
            activity.enterPictureInPictureMode(params(width, height, autoEnter))
        }

        fun sync(activity: Activity, width: Int, height: Int, autoEnter: Boolean) {
            activity.setPictureInPictureParams(params(width, height, autoEnter))
        }

        private fun params(width: Int, height: Int, autoEnter: Boolean): PictureInPictureParams {
            val builder = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(width, height))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                builder.setAutoEnterEnabled(autoEnter)
                builder.setSeamlessResizeEnabled(true)
            }
            return builder.build()
        }
    }
}
