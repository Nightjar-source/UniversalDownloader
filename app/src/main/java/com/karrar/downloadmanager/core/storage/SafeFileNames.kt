package com.karrar.downloadmanager.core.storage

import java.util.Locale

/** Converts untrusted metadata titles into safe, portable file names. */
object SafeFileNames {
    private const val MAX_LENGTH = 100
    private val RESERVED = setOf(
        "CON", "PRN", "AUX", "NUL", "COM1", "COM2", "COM3", "COM4", "COM5",
        "COM6", "COM7", "COM8", "COM9", "LPT1", "LPT2", "LPT3", "LPT4",
        "LPT5", "LPT6", "LPT7", "LPT8", "LPT9"
    )

    fun sanitize(raw: String, fallback: String = "media"): String {
        var name = raw.trim()
            .replace('\u0000', ' ')
            .replace(Regex("[\\\\/:*?\"<>|\\r\\n\\t]"), "_")
            .replace(Regex("\\.{2,}"), "_")
            .replace(Regex("\\s+"), " ")
            .trim(' ', '.')
        if (name.isEmpty() || name.all { it == '_' || it == '.' || it == ' ' }) name = fallback
        if (name.uppercase(Locale.ROOT) in RESERVED) name = "_$name"
        if (name.length > MAX_LENGTH) name = name.substring(0, MAX_LENGTH).trimEnd()
        return name.ifEmpty { fallback }
    }

    fun withExtension(name: String, mimeType: String): String {
        val ext = extensionForMime(mimeType)
        if (name.endsWith(".$ext", ignoreCase = true)) return name
        val existingExt = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val replaceable = existingExt in setOf(
            "mp4", "m4v", "webm", "mov", "mkv", "mp3", "m4a", "aac", "ogg",
            "opus", "wav", "flac", "jpg", "jpeg", "png", "webp", "gif", "avif",
            "bin", "html", "mhtml", "json", "txt", "vtt", "srt",
        )
        val stem = if (replaceable && name.contains('.')) name.substringBeforeLast('.') else name
        return "$stem.$ext"
    }

    /**
     * One display name across Downloads, Library, Player and completion notices:
     * the stored file name without its extension. Keeps a title such as
     * "clip.final.mp4" readable as "clip.final" instead of stripping twice.
     */
    fun displayName(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return trimmed
        val dot = trimmed.lastIndexOf('.')
        if (dot <= 0 || dot == trimmed.lastIndex) return trimmed
        val ext = trimmed.substring(dot + 1).lowercase(Locale.ROOT)
        return if (ext in KNOWN_MEDIA_EXTENSIONS) trimmed.substring(0, dot) else trimmed
    }

    private val KNOWN_MEDIA_EXTENSIONS = setOf(
        "mp4", "m4v", "webm", "mov", "mkv", "avi", "3gp", "ts",
        "mp3", "m4a", "aac", "ogg", "opus", "wav", "flac",
        "jpg", "jpeg", "png", "webp", "gif", "avif", "bmp", "heic",
    )

    fun extensionForMime(mimeType: String): String = when (mimeType.lowercase(Locale.ROOT)) {
        "video/mp4" -> "mp4"
        "video/webm" -> "webm"
        "video/quicktime" -> "mov"
        "audio/mpeg", "audio/mp3" -> "mp3"
        "audio/mp4", "audio/x-m4a" -> "m4a"
        "audio/ogg" -> "ogg"
        "audio/wav", "audio/x-wav" -> "wav"
        "audio/flac", "audio/x-flac" -> "flac"
        "image/jpeg" -> "jpg"
        "image/png" -> "png"
        "image/webp" -> "webp"
        "image/gif" -> "gif"
        else -> "bin"
    }

    fun isAllowedMediaMime(mimeType: String): Boolean {
        val m = mimeType.lowercase(Locale.ROOT).substringBefore(';').trim()
        return m.startsWith("video/") || m.startsWith("audio/") || m.startsWith("image/")
    }
}
