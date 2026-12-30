package com.karrar.downloadmanager.core.model

/**
 * Formats grouped for the picker sheet: video best-first, then audio, then
 * images, with everything technical (HLS/DASH/merged oddities) hidden behind a
 * separate "other formats" section.
 */
data class GroupedFormats(
    val videos: List<MediaFormat> = emptyList(),
    val audios: List<MediaFormat> = emptyList(),
    val images: List<MediaFormat> = emptyList(),
    val others: List<MediaFormat> = emptyList(),
) {
    /** Distinct real media items (one video with many quality variants counts as 1). */
    val videoItemCount: Int get() = distinctItems(videos)
    val audioItemCount: Int get() = distinctItems(audios)
    val imageItemCount: Int get() = distinctItems(images)
    val mediaItemCount: Int get() = videoItemCount + audioItemCount + imageItemCount

    /** Format-row count (kept for internal ranking/debug; UI should prefer item counts). */
    val mediaCount: Int get() = videos.size + audios.size + images.size
    val isEmpty: Boolean get() = mediaCount == 0 && others.isEmpty()
}

private fun distinctItems(formats: List<MediaFormat>): Int {
    if (formats.isEmpty()) return 0
    val keyed = formats.mapNotNull { it.itemKey?.takeIf { key -> key.isNotBlank() } }.distinct()
    return if (keyed.isNotEmpty()) {
        // When item keys exist, count keyed items; formats without a key that
        // belong to the same single-item source are folded into one item.
        val hasUnkeyed = formats.any { it.itemKey.isNullOrBlank() }
        (keyed.size + if (hasUnkeyed) 1 else 0).coerceAtMost(formats.size).coerceAtLeast(1)
    } else {
        // No keys at all (e.g. direct/sniffed single file): count unique URLs.
        formats.map { it.directUrl.ifBlank { it.id } }.distinct().size
    }
}

/**
 * Pure, unit-testable classification of extractor formats.
 *
 * Rules:
 *  - Storyboard / subtitle / HTML / JSON pseudo-formats are dropped entirely
 *    (they are metadata, not media, and used to appear as `html` rows).
 *  - Video is sorted by resolution (height) descending, then combined
 *    audio+video, then fps, then bitrate, then size.
 *  - Audio is sorted by bitrate/size descending and de-duplicated per container.
 *  - Images are sorted by size descending.
 *  - Anything else that still carries a real media URL stays in [GroupedFormats.others].
 */
object FormatClassifier {

    private val NON_MEDIA_CONTAINERS = setOf(
        "html", "mhtml", "json", "json3", "xml", "txt", "vtt", "srt", "ttml", "dfxp",
        "srv1", "srv2", "srv3", "js", "css",
    )

    private val IMAGE_CONTAINERS = setOf("jpg", "jpeg", "png", "webp", "gif", "avif", "bmp")

    private val STREAM_CONTAINERS = setOf("m3u8", "mpd", "ism", "f4m", "ts")

    fun group(formats: List<MediaFormat>): GroupedFormats {
        val videos = ArrayList<MediaFormat>()
        val audios = ArrayList<MediaFormat>()
        val images = ArrayList<MediaFormat>()
        val others = LinkedHashSet<MediaFormat>()

        formats.forEach { format ->
            val container = (format.container ?: "")
                .lowercase()
                .ifBlank { format.id.substringBefore('-').lowercase() }

            if (format.directUrl.isBlank()) return@forEach
            if (container in NON_MEDIA_CONTAINERS) return@forEach
            if (format.id.startsWith("sb")) return@forEach

            val byMimeImage = format.mimeType.startsWith("image/")
            val byMimeAudio = format.mimeType.startsWith("audio/")
            val byMimeVideo = format.mimeType.startsWith("video/")

            when {
                container in STREAM_CONTAINERS -> others += format
                byMimeImage || container in IMAGE_CONTAINERS -> images += format
                format.hasVideo || (container != "m4a" && (format.height ?: 0) > 0) ||
                    (byMimeVideo && !format.audioOnly) -> videos += format
                format.hasAudio || format.audioOnly || byMimeAudio -> audios += format
                else -> others += format
            }
        }

        return GroupedFormats(
            videos = rankVideos(videos),
            audios = rankAudios(audios),
            images = images.sortedWith(
                compareByDescending<MediaFormat> { it.contentLength ?: 0L }
                    .thenByDescending { it.height ?: 0 }
            ),
            others = others.toList(),
        )
    }

    private fun rankVideos(source: List<MediaFormat>): List<MediaFormat> {
        val sorted = source.sortedWith(
            compareByDescending<MediaFormat> { isDirectProgressive(it) }
                .thenByDescending { qualityHeight(it) }
                .thenByDescending { it.hasAudio }
                .thenByDescending { it.fps ?: 0 }
                .thenByDescending { it.bitrateKbps ?: 0 }
                .thenByDescending { it.contentLength ?: 0L }
                .thenBy { if (it.container == "mp4") 0 else 1 }
        )
        // One row per resolution + container *per item*; the sort already prefers
        // the version that carries audio, so the kept row is the friendliest one.
        // When the extractor reports a single post, every format is folded into
        // the same key so the picker cannot show the same quality twice just
        // because one row carried an item id and another did not.
        val distinctItems = source.mapNotNull { it.itemKey?.ifBlank { null } }.distinct()
        val singleItem = distinctItems.size <= 1
        val seen = HashSet<String>()
        return sorted.filter { format ->
            val item = if (singleItem) {
                "__single_item__"
            } else {
                format.itemKey?.ifBlank { null } ?: "__single_item__"
            }
            seen.add("$item|${qualityHeight(format)}|${format.container ?: "?"}")
        }
    }

    /**
     * The source's quality name: the short side of the frame. A 1080x1350
     * portrait clip is 1080p, not 1350p, so list order and de-duplication never
     * invent a resolution the file does not carry.
     */
    fun qualityHeight(format: MediaFormat): Int {
        val width = format.width ?: 0
        val height = format.height ?: 0
        return if (width > 0 && height > 0) minOf(width, height) else height
    }

    private fun isDirectProgressive(format: MediaFormat): Boolean {
        val url = format.directUrl.lowercase()
        val container = (format.container ?: "").lowercase()
        val isHttp = url.startsWith("http://") || url.startsWith("https://")
        val manifest = container in STREAM_CONTAINERS || url.contains(".m3u8") || url.contains(".mpd")
        val hasPlayableAudio = format.hasAudio || format.audioOnly
        val hasPlayableVideo = format.hasVideo
        // "Progressive" means a single direct file the app can download and play
        // without merging: video+audio together, or an audio-only track.
        val complete = (hasPlayableVideo && hasPlayableAudio) || (format.audioOnly && hasPlayableAudio)
        return isHttp && !manifest && complete
    }

    private fun rankAudios(source: List<MediaFormat>): List<MediaFormat> {
        val sorted = source.sortedWith(
            compareByDescending<MediaFormat> { it.bitrateKbps ?: 0 }
                .thenByDescending { it.contentLength ?: 0L }
                .thenByDescending { it.height ?: 0 }
        )
        val distinctItems = source.mapNotNull { it.itemKey?.ifBlank { null } }.distinct()
        val singleItem = distinctItems.size <= 1
        val seen = HashSet<String>()
        return sorted.filter { format ->
            val item = if (singleItem) null else format.itemKey?.ifBlank { null }
            val container = format.container ?: "audio"
            seen.add(if (item == null) container else "$item|$container")
        }
    }

    /**
     * For Meta platforms (Instagram, Threads, Facebook), Snaptube shows only
     * working direct progressive MP4 formats (video + audio together) because
     * Meta's separate HD/DASH video-only streams frequently fail with HTTP 416/403.
     * If at least one direct progressive MP4 exists, drop all video-only/non-MP4
     * video rows while preserving audio-only and image items.
     */
    fun filterPlayableMetaFormats(sourceUrl: String?, formats: List<MediaFormat>): List<MediaFormat> {
        if (!isMetaFamilyUrl(sourceUrl)) return formats
        val directMp4Videos = formats.filter { f ->
            f.hasVideo && f.hasAudio && !f.audioOnly &&
                (f.container.equals("mp4", ignoreCase = true) || f.mimeType.equals("video/mp4", ignoreCase = true)) &&
                f.directUrl.isNotBlank() &&
                !f.directUrl.lowercase().contains(".m3u8") &&
                !f.directUrl.lowercase().contains(".mpd")
        }
        if (directMp4Videos.isEmpty()) return formats
        return formats.filter { f ->
            val isVideoRow = f.hasVideo || (f.mimeType.startsWith("video/") && !f.audioOnly)
            if (!isVideoRow) true else f in directMp4Videos
        }
    }

    fun isMetaFamilyUrl(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        val host = runCatching { java.net.URI(raw).host }.getOrNull()?.lowercase()?.removePrefix("www.") ?: return false
        return host == "instagram.com" || host.endsWith(".instagram.com") ||
            host == "threads.net" || host.endsWith(".threads.net") ||
            host == "threads.com" || host.endsWith(".threads.com") ||
            host == "facebook.com" || host.endsWith(".facebook.com") ||
            host == "fb.watch" || host == "fb.com" || host.endsWith(".fb.com")
    }

}
