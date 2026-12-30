package com.karrar.downloadmanager.core.model

/** Persistent state of a download item. */
enum class DownloadState {
    QUEUED, RESOLVING, DOWNLOADING, MERGING, COMPLETED, FAILED, PAUSED, CANCELLED
}

enum class MediaKind { VIDEO, AUDIO, IMAGE, OTHER }

/** Honest support reporting. Presence in a catalogue is never evidence of support. */
enum class SupportStatus { VERIFIED, LIMITED, EXPERIMENTAL, UNAVAILABLE, DISABLED }

/**
 * A concrete, directly fetchable representation of a media item.
 *
 * [hasVideo]/[hasAudio] are real codec facts reported by the extractor, not
 * guesses from the container: an audio-only WebM stream and a video WebM share
 * the same `webm` extension, so the extension alone can never classify it.
 * [container] keeps the raw extension so technical streams (`m3u8`, `mhtml`)
 * can be filtered out of the normal picker.
 */
data class MediaFormat(
    val id: String,
    val label: String,
    val mimeType: String,
    val width: Int? = null,
    val height: Int? = null,
    val contentLength: Long? = null,
    val directUrl: String,
    val audioOnly: Boolean = false,
    val fps: Int? = null,
    val bitrateKbps: Int? = null,
    val container: String? = null,
    val hasVideo: Boolean = mimeType.startsWith("video/"),
    val hasAudio: Boolean = mimeType.startsWith("audio/"),
    /** Per-format request headers required by some CDNs (e.g. Douyin). */
    val headers: Map<String, String> = emptyMap(),
    /** Stable key shared by alternate formats of one item in a mixed/multi-item post. */
    val itemKey: String? = null,
    /** Per-item source page/media URL for one item inside a mixed or multi-item post. */
    val sourceUrl: String? = null,
    /**
     * Per-item preview (the item's own image or video poster). Without this a
     * carousel would reuse the post thumbnail for every downloaded item.
     */
    val thumbnailUrl: String? = null,
) {
    val kind: MediaKind
        get() = when {
            mimeType.startsWith("image/") -> MediaKind.IMAGE
            hasVideo -> MediaKind.VIDEO
            hasAudio || audioOnly -> MediaKind.AUDIO
            mimeType.startsWith("video/") -> MediaKind.VIDEO
            mimeType.startsWith("audio/") -> MediaKind.AUDIO
            else -> MediaKind.OTHER
        }
}

data class MediaInfo(
    val platformId: String,
    val title: String,
    val sourceUrl: String,
    val thumbnailUrl: String? = null,
    val durationMs: Long? = null,
    val formats: List<MediaFormat>,
    val status: SupportStatus,
    val limitation: String? = null,
    /** Public description returned by the extractor, when available. */
    val description: String? = null,
    /** Uploader/channel returned by the extractor, when available. */
    val uploader: String? = null,
    /** Human/auto subtitles returned by the extractor. No captions are fabricated. */
    val subtitles: List<MediaSubtitle> = emptyList(),
    /** Real extractor id reported by the engine, e.g. `youtube`, `tiktok`. */
    val extractor: String? = null,
    /** Playlist entries when the URL is a playlist/mix/feed. */
    val playlistEntries: List<PlaylistEntry> = emptyList(),
) {
    val isPlaylist: Boolean get() = playlistEntries.isNotEmpty()
}

data class PlaylistEntry(
    val url: String,
    val title: String,
    val thumbnailUrl: String? = null,
    val durationMs: Long? = null,
    val index: Int? = null,
)

data class MediaSubtitle(
    val language: String,
    val url: String?,
    val mimeType: String? = null,
    val label: String? = null,
    val automatic: Boolean = false,
)

data class DownloadItem(
    val id: Long = 0L,
    val sourceUrl: String,
    val directUrl: String,
    val title: String,
    val formatId: String,
    val mimeType: String,
    val kind: MediaKind,
    val state: DownloadState,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long? = null,
    val speedBps: Long? = null,
    val etaSeconds: Long? = null,
    val filePath: String? = null,
    val error: AppError? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val attempts: Int = 0,
    val thumbnailUrl: String? = null,
    /**
     * Per-download request headers required by some CDNs (e.g. Douyin). Kept in
     * memory only: a retry after process death falls back to the default UA plus
     * the public page URL as referer, which is the pre-existing behaviour.
     */
    val requestHeaders: Map<String, String> = emptyMap(),
    /** In-memory hint: the selected format is video-only and needs an audio merge. */
    val needsAudioMerge: Boolean = false,
    /** Real pixel size of the chosen format, used for the quality tier label. */
    val width: Int? = null,
    val height: Int? = null,
) {
    /** Real progress only; null means indeterminate. Never fabricated. */
    val progress: Float?
        get() {
            val total = totalBytes ?: return null
            if (total <= 0L) return null
            return (bytesDownloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
        }
}

data class LibraryItem(
    val id: Long = 0L,
    val title: String,
    val filePath: String,
    val mimeType: String,
    val kind: MediaKind,
    val sizeBytes: Long,
    val addedAt: Long,
    val sourceUrl: String? = null,
    val thumbnailUrl: String? = null,
)

data class PlatformCapabilities(
    val platformId: String,
    val displayName: String,
    val status: SupportStatus,
    val lastTested: String? = null,
    val evidence: String? = null,
    val supportsMetadata: Boolean = false,
    val supportsDirectDownload: Boolean = false,
    val authenticationRequired: Boolean = false,
    val limitation: String? = null,
    /** Real extraction adapter vs discovery-only URL matching. Presence != support. */
    val extractionCapable: Boolean = false,
    /** Can actually download permitted media (not just recognize a URL). */
    val downloadCapable: Boolean = false,
    val canonicalDomains: Set<String> = emptySet(),
    val shortDomains: Set<String> = emptySet(),
)

data class AppSettings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val language: LanguageMode = LanguageMode.SYSTEM,
    val wifiOnly: Boolean = false,
    /**
     * Free public proxies are the automatic fallback for a blocked request:
     * direct first, then a browser identity, then the proxies one by one.
     * On by default; the user can still switch it off in Settings.
     */
    val proxyEnabled: Boolean = true,
    /** ISO-3166 alpha-2 exit country, or null for any country. */
    val proxyCountry: String? = null,
    /** Use bundled aria2c as yt-dlp external downloader when available. */
    val aria2cEnabled: Boolean = true,
    /** Embed metadata tags into extracted/downloaded media when supported. */
    val embedMetadata: Boolean = true,
    /** Embed thumbnail/cover into media when supported. */
    val embedThumbnail: Boolean = true,
    /** Embed subtitles into video outputs when subtitles are available/selected. */
    val embedSubtitles: Boolean = false,
    /**
     * Use the bundled Smear processor as the last resort for local media
     * conversions (it falls back to the bundled FFmpeg for what it cannot
     * handle). No effect on devices without the Smear binary.
     */
    val smearEngineEnabled: Boolean = true,
    /** Subtitle languages passed to yt-dlp (e.g. "en,ar" or "all"). */
    val subtitleLangs: String = "en,ar",
)

enum class ThemeMode { SYSTEM, LIGHT, DARK }
enum class LanguageMode { SYSTEM, ENGLISH, ARABIC }
