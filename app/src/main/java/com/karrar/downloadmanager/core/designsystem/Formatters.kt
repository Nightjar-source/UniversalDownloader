package com.karrar.downloadmanager.core.designsystem

import java.util.Locale

fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var value = bytes / 1024.0
    var unit = 0
    while (value >= 1024 && unit < units.lastIndex) {
        value /= 1024.0
        unit++
    }
    return String.format(Locale.US, "%.1f %s", value, units[unit])
}

fun formatDuration(seconds: Long): String {
    val s = seconds.coerceAtLeast(0)
    val hours = s / 3600
    val minutes = (s % 3600) / 60
    val secs = s % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, secs)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, secs)
    }
}

fun formatSpeed(bytesPerSecond: Long): String = "${formatBytes(bytesPerSecond)}/s"

/**
 * Marketing quality tier for a video height, using the same names the stores
 * and extractor UIs show (8K / 4K / 2K / Full HD / HD / SD).
 * 1080p is "Full HD", not "FHD" or "1080p", per the requested wording.
 */
fun resolutionTier(height: Int?): String? {
    val h = height ?: return null
    if (h <= 0) return null
    return when {
        h >= 4320 -> "8K"
        h >= 2160 -> "4K"
        h >= 1440 -> "2K"
        h >= 1080 -> "Full HD"
        h >= 720 -> "HD"
        else -> "SD"
    }
}

/**
 * Orientation-independent tier from actual frame dimensions. The shorter side
 * carries the conventional p-height (1080 for both 1920×1080 and 1080×1920).
 */
fun resolutionTier(width: Int?, height: Int?): String? {
    val positiveWidth = width?.takeIf { it > 0 }
    val positiveHeight = height?.takeIf { it > 0 }
    val shortSide = when {
        positiveWidth != null && positiveHeight != null -> minOf(positiveWidth, positiveHeight)
        positiveWidth != null -> positiveWidth
        positiveHeight != null -> positiveHeight
        else -> return null
    }
    return resolutionTier(shortSide)
}

/** `1920×1080` (the multiplication sign, not a lowercase x) or null when unknown. */
fun resolutionText(width: Int?, height: Int?): String? {
    val w = width ?: return null
    val h = height ?: return null
    if (w <= 0 || h <= 0) return null
    return "$w\u00D7$h"
}

/** Tier plus the numeric resolution, e.g. `Full HD · 1920×1080`, or null. */
fun resolutionSummary(width: Int?, height: Int?): String? {
    val tier = resolutionTier(width, height) ?: return null
    val numeric = resolutionText(width, height)
    return if (numeric == null) tier else "$tier · $numeric"
}

fun formatEta(seconds: Long): String = formatDuration(seconds)
