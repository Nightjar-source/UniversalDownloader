package com.universaldownloader.poc.engine

import com.yausername.youtubedl_android.mapper.VideoFormat
import com.yausername.youtubedl_android.mapper.VideoInfo

/**
 * Pure mapping from the upstream `--dump-json` model ([VideoInfo]) to PoC UI
 * models. Field semantics follow yt-dlp's documented JSON schema; nothing is
 * invented when a field is missing (0 / null, honestly rendered as "unknown").
 *
 * vargHQ reference: its TS layer only formats what yt-dlp reports — same idea
 * here, in Kotlin, with its `bv*+ba/b` default selector preserved.
 */
object VideoInfoMapper {

    /** vargHQ default selector (`-f "bv*+ba/b"`), kept verbatim as semantics. */
    const val BEST_SELECTOR = "bv*+ba/b"

    /** Synthetic first entry offered when any real video format exists. */
    const val BEST_ID = "best"

    fun toMediaInfo(info: VideoInfo, fallbackUrl: String): PocMediaInfo {
        val all = info.formats.orEmpty()
        val formats = all
            .filterNot { isStoryboard(it) }
            .mapNotNull { toFormat(it) }
            .let { withBestOption(it) }
        return PocMediaInfo(
            title = info.title?.takeIf { it.isNotBlank() }
                ?: info.fulltitle?.takeIf { it.isNotBlank() }
                ?: "Untitled",
            thumbnailUrl = info.thumbnail?.takeIf { it.isNotBlank() },
            durationSeconds = info.duration.coerceAtLeast(0),
            uploader = info.uploader?.takeIf { it.isNotBlank() },
            extractor = info.extractorKey?.takeIf { it.isNotBlank() }
                ?: info.extractor?.takeIf { it.isNotBlank() },
            webpageUrl = info.webpageUrl?.takeIf { it.isNotBlank() } ?: fallbackUrl,
            formats = formats,
        )
    }

    /**
     * Storyboards (`ext = mhtml`) are page previews, not media — excluded so
     * the user never picks an undownloadable "quality". Note: upstream
     * `VideoFormat` does not expose the `protocol` field, so only `ext` is
     * checked (storyboards always carry `mhtml`).
     */
    fun isStoryboard(f: VideoFormat): Boolean {
        return f.ext?.lowercase() == "mhtml"
    }

    /**
     * Media container extensions used to classify a format when the engine
     * reported no codec/resolution fields. Ground truth (yt-dlp 2026.10.26
     * `--dump-json` on a direct public MP4, 2026-12-02): generic extraction of
     * a plain file URL yields `ext=mp4` with **empty** width/height/vcodec/
     * acodec — dropping such formats would wrongly report "no formats" for
     * direct files. Anything not in these sets (images, subtitles, mhtml)
     * stays excluded.
     */
    private val VIDEO_EXTS = setOf(
        "mp4", "webm", "mkv", "mov", "flv", "avi", "ts", "m4v", "3gp",
        "mpg", "mpeg", "wmv", "ogv",
    )
    private val AUDIO_EXTS = setOf(
        "mp3", "m4a", "aac", "ogg", "oga", "opus", "wav", "flac", "weba",
    )

    fun toFormat(f: VideoFormat): PocFormat? {
        val id = f.formatId?.takeIf { it.isNotBlank() } ?: return null
        val vcodec = f.vcodec?.takeIf { it.isNotBlank() && it != "none" }
        val acodec = f.acodec?.takeIf { it.isNotBlank() && it != "none" }
        val ext = f.ext?.lowercase()
        val isVideo = f.height > 0 || vcodec != null ||
            (ext != null && ext in VIDEO_EXTS)
        val isAudioOnly = !isVideo && (acodec != null ||
            (ext != null && ext in AUDIO_EXTS))
        if (!isVideo && !isAudioOnly) return null // image/subtitle-only entries
        val filesize = when {
            f.fileSize > 0 -> f.fileSize
            f.fileSizeApproximate > 0 -> f.fileSizeApproximate
            else -> 0L
        }
        return PocFormat(
            id = id,
            label = buildLabel(f, isAudioOnly),
            ext = f.ext,
            width = f.width.coerceAtLeast(0),
            height = f.height.coerceAtLeast(0),
            fps = f.fps.coerceAtLeast(0),
            vcodec = vcodec,
            acodec = acodec,
            filesizeBytes = filesize,
            tbrKbps = f.tbr.coerceAtLeast(0),
            isAudioOnly = isAudioOnly,
            directUrl = f.url?.takeIf { it.startsWith("http") },
        )
    }

    fun buildLabel(f: VideoFormat, isAudioOnly: Boolean): String {
        val parts = mutableListOf<String>()
        if (isAudioOnly) {
            parts += "audio"
            f.formatNote?.takeIf { it.isNotBlank() }?.let { parts += it }
            if (f.abr > 0) parts += "${f.abr}kbps"
        } else {
            val res = when {
                f.height > 0 -> "${f.height}p"
                f.width > 0 -> "${f.width}w"
                else -> f.formatNote?.takeIf { it.isNotBlank() } ?: "video"
            }
            parts += res
            if (f.fps > 0) parts += "${f.fps}fps"
        }
        f.ext?.takeIf { it.isNotBlank() }?.let { parts += it }
        val codec = if (isAudioOnly) f.acodec else f.vcodec
        codec?.takeIf { it.isNotBlank() && it != "none" }?.let { parts += it }
        val bytes = when {
            f.fileSize > 0 -> f.fileSize
            f.fileSizeApproximate > 0 -> f.fileSizeApproximate
            else -> 0L
        }
        if (bytes > 0) parts += humanSize(bytes)
        return parts.joinToString(" · ")
    }

    /**
     * Sort: playable video first (taller, faster, higher bitrate), then audio
     * only (higher bitrate) — deterministic and based solely on real fields.
     */
    fun sortFormats(formats: List<PocFormat>): List<PocFormat> =
        formats.sortedWith(
            // Ascending group key: playable video (0) first, audio-only (1) last.
            compareBy<PocFormat> { if (it.isAudioOnly) 1 else 0 }
                .thenByDescending { it.height }
                .thenByDescending { it.fps }
                .thenByDescending { it.tbrKbps }
                .thenByDescending { it.filesizeBytes }
        )

    /** Prepends the vargHQ-style "best" selector when video formats exist. */
    fun withBestOption(formats: List<PocFormat>): List<PocFormat> {
        val sorted = sortFormats(formats)
        if (sorted.none { !it.isAudioOnly }) return sorted
        val best = PocFormat(
            id = BEST_ID,
            label = "Best (video+audio, $BEST_SELECTOR)",
            ext = null,
            width = 0,
            height = 0,
            fps = 0,
            vcodec = null,
            acodec = null,
            filesizeBytes = 0,
            tbrKbps = 0,
            isAudioOnly = false,
            directUrl = null,
        )
        return listOf(best) + sorted
    }

    fun humanSize(bytes: Long): String {
        if (bytes <= 0) return ""
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var unit = 0
        while (value >= 1024.0 && unit < units.lastIndex) {
            value /= 1024.0
            unit++
        }
        return if (unit == 0) "${value.toLong()} ${units[unit]}"
        else String.format(java.util.Locale.US, "%.1f %s", value, units[unit])
    }
}
