package com.universaldownloader.poc.engine

import java.net.URI

/**
 * Minimal, dependency-free URL gate for the isolated PoC. Only public http(s)
 * links are accepted: no file://, no embedded credentials, no blank hosts.
 * This is NOT a bypass of any protection — it only narrows what the engine may
 * be pointed at. DRM/paywall/login/private/anti-bot content stays out of scope.
 */
object PocUrls {

    private val mediaExtensions = setOf(
        "mp4", "webm", "mov", "m4v", "mkv", "mp3", "m4a", "aac", "ogg", "wav",
        "opus", "flac", "jpg", "jpeg", "png", "webp", "gif", "avif",
    )

    /** Returns the trimmed URL, or null when it must not be used. */
    fun validate(url: String): String? {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return null
        val uri = try {
            URI(trimmed)
        } catch (_: Exception) {
            return null
        }
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        if (uri.host.isNullOrBlank()) return null
        if (!uri.userInfo.isNullOrEmpty()) return null // no embedded credentials
        return trimmed
    }

    /** True when the path looks like a directly fetchable media file. */
    fun looksDirect(url: String): Boolean {
        val path = try {
            URI(url).path?.lowercase() ?: return false
        } catch (_: Exception) {
            return false
        }
        val name = path.substringAfterLast('/')
        val ext = name.substringAfterLast('.', "")
        return ext in mediaExtensions
    }
}
