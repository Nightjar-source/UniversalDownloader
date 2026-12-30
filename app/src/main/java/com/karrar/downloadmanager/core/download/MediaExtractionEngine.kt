package com.karrar.downloadmanager.core.download

import com.karrar.downloadmanager.core.model.DownloadItem
import com.karrar.downloadmanager.core.model.DownloadState
import com.karrar.downloadmanager.core.model.MediaFormat
import com.karrar.downloadmanager.core.model.MediaInfo
import kotlinx.coroutines.flow.Flow

/**
 * Extraction abstraction integrated with the existing [DownloadManager].
 *
 * Real implementations are [com.karrar.downloadmanager.core.download.YtDlpMediaExtractionEngine]
 * (bundled Android CPython + yt-dlp + QuickJS + FFmpeg) and the app's
 * `DirectMediaAdapter` / `HtmlMediaAdapter`. Application-level
 * queue/persistence/notifications/library stay in [DownloadManager]. This
 * engine provides info + formats + actual download; it does not introduce a
 * second independent download queue.
 */
interface MediaExtractionEngine {
    /** Metadata (title/uploader/duration/thumbnail/extractor/size) without downloading. */
    suspend fun getInfo(url: String): MediaInfo

    /** Real formats/qualities returned by the source. Never fabricated. */
    suspend fun getFormats(url: String): List<MediaFormat>

    /** Download selected format; progress is measured. [DownloadManager] owns queue/persistence. */
    suspend fun download(
        request: DownloadRequest,
        onProgress: (DownloadProgress) -> Unit = {},
    ): DownloadResult

    /** Cancel an in-progress download. */
    suspend fun cancel(downloadId: String)
}

data class DownloadRequest(
    val id: String,
    val url: String,
    val formatId: String,
    val outputDir: String,
    /** No DRM/paywall/login/private-account/anti-bot/rate-limit bypass; permitted public content only. */
    val permittedPublicContentOnly: Boolean = true,
    val audioOnly: Boolean = false,
    /**
     * Only the explicit MP3 pseudo-format converts with FFmpeg. A normal audio
     * format (m4a/webm/opus) is downloaded untouched, so a broken post-processor
     * can never break an otherwise working audio stream.
     */
    val convertAudioToMp3: Boolean = true,
    val maxHeight: Int? = null,
    /** True when the chosen format has no audio track and must be merged. */
    val needsAudioMerge: Boolean = false,
    /**
     * Force a `bestvideo*+bestaudio` (merged) selection instead of the requested
     * format id. Used when the first attempt produced a file without an audio
     * track, so the fallback cannot repeat the same silent result.
     */
    val forceCombinedAudio: Boolean = false,
    /** Public per-format request headers required by some CDNs; no cookies. */
    val requestHeaders: Map<String, String> = emptyMap(),
    /** Use bundled aria2c (`libaria2c.so`) as yt-dlp external downloader. */
    val useAria2c: Boolean = true,
    /** Raw yt-dlp downloader args passed after `--downloader-args`. */
    val aria2cArgs: String = DEFAULT_ARIA2C_ARGS,
    /** Embed metadata tags when supported (e.g. audio title/artist). */
    val embedMetadata: Boolean = true,
    /** Embed thumbnail/cover when supported. */
    val embedThumbnail: Boolean = true,
    /** Embed subtitles into output container when supported. */
    val embedSubtitles: Boolean = false,
    /** Subtitle languages for yt-dlp (`en,ar` / `all` / null). */
    val subtitleLangs: String? = null,
    /** Allow auto captions when subtitles are requested. */
    val writeAutoSubs: Boolean = false,
    /** Download a single item by default; playlist handled at manager layer. */
    val noPlaylist: Boolean = true,
) {
    companion object {
        const val DEFAULT_ARIA2C_ARGS =
            "aria2c:-x8 -s8 -j8 -k1M --file-allocation=none --summary-interval=1 --console-log-level=warn"
    }
}

data class DownloadProgress(
    /** Real percent 0..100, or null = indeterminate. Never fabricated. */
    val percent: Float?,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long? = null,
    val speedBps: Long? = null,
    val etaSeconds: Long? = null,
    val state: DownloadState = DownloadState.DOWNLOADING,
)

sealed class DownloadResult {
    data class Success(val item: DownloadItem, val path: String) : DownloadResult()
    data class Failure(val message: String) : DownloadResult()
    data object Cancelled : DownloadResult()
}
