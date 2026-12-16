package com.karrar.downloadmanager.core.designsystem

import java.util.Locale

/**
 * Wraps a run of numbers in Unicode isolates so an RTL paragraph cannot reorder
 * the value away from its unit (`518.7 KB` must never render as `KB 518.7`).
 */
fun ltrIsolate(text: String): String = "\u2066$text\u2069"

/**
 * One canonical file-size formatter for every surface: format rows, download
 * cards, player track details and the library.
 *
 * - under 1 KB  -> `512 B`
 * - under 1 MB  -> `742.7 KB`
 * - under 1 GB  -> `3.5 MB`
 * - 1 GB and up -> `1.25 GB`
 *
 * A bitrate is never rendered through this function; `3548 kbps` is a bitrate,
 * not a size, and must carry its own unit.
 */
fun formatFileSize(bytes: Long): String {
    val value = bytes.coerceAtLeast(0L)
    if (value < 1024L) return "$value B"
    val kb = value / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    val gb = mb / 1024.0
    if (gb < 1024.0) return String.format(Locale.US, "%.2f GB", gb)
    return String.format(Locale.US, "%.2f TB", gb / 1024.0)
}

/** Backwards-compatible alias; [formatFileSize] is the single standard. */
fun formatBytes(bytes: Long): String = formatFileSize(bytes)

/**
 * `518.7 KB / 3.5 MB`, already LTR-isolated. When the total is unknown only the
 * transferred amount is shown — never a bitrate standing in for a size.
 */
fun formatTransferred(done: Long, total: Long?): String {
    val safeTotal = total?.takeIf { it > 0L }
    return if (safeTotal != null) {
        ltrIsolate("${formatFileSize(done)} / ${formatFileSize(safeTotal)}")
    } else {
        ltrIsolate(formatFileSize(done))
    }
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
 * Width+height entry point. Conventional tiers key off frame height; numeric
 * width×height rendering uses [resolutionText] when both dimensions are known.
 */
fun resolutionTier(width: Int?, height: Int?): String? {
    if (width != null && height != null && width > 0 && height > 0) {
        return resolutionTier(minOf(width, height))
    }
    return resolutionTier(height)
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
    val tier = resolutionTier(height) ?: return null
    val numeric = resolutionText(width, height)
    return if (numeric == null) tier else "$tier · $numeric"
}

fun formatEta(seconds: Long): String = formatDuration(seconds)
