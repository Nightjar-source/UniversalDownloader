package com.universaldownloader.poc.engine

/**
 * Safe output naming for downloads created by the PoC. The destination lives in
 * app-specific storage (no permission needed); this guard additionally removes
 * path traversal and control characters from the part of the name the PoC
 * itself composes (the direct-HTTP engine). yt-dlp sanitizes its own template
 * fields; the final existence checks in the engine back this up.
 */
object PocFileNames {

    private val forbidden = Regex("""[\\/:*?"<>|\x00-\x1f]""")

    fun sanitize(raw: String, fallback: String = "media"): String {
        val cleaned = raw
            .replace(forbidden, " ")
            .replace("..", " ") // no path-traversal fragments
            .replace(Regex("""\s+"""), " ")
            .trim()
            .trim('.')
            .trim()
        if (cleaned.isEmpty() || cleaned == "." || cleaned == "..") return fallback
        return cleaned.take(80).trim().ifEmpty { fallback }
    }

    fun extensionFor(mimeType: String?, url: String): String {
        val fromUrl = url.substringAfterLast('/').substringAfterLast('.', "")
            .lowercase()
            .takeIf { it.length in 2..5 && it.all { c -> c.isLetterOrDigit() } }
        if (fromUrl != null) return fromUrl
        return when (mimeType?.substringBefore(';')?.trim()?.lowercase()) {
            "video/mp4" -> "mp4"
            "video/webm" -> "webm"
            "video/quicktime" -> "mov"
            "audio/mpeg" -> "mp3"
            "audio/mp4", "audio/aac" -> "m4a"
            "audio/ogg", "application/ogg" -> "ogg"
            "audio/wav", "audio/x-wav" -> "wav"
            "audio/flac" -> "flac"
            "image/jpeg" -> "jpg"
            "image/png" -> "png"
            "image/webp" -> "webp"
            else -> "bin"
        }
    }
}
