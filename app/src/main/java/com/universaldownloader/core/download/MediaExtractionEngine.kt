package com.universaldownloader.core.download

import com.universaldownloader.core.model.DownloadItem
import com.universaldownloader.core.model.DownloadState
import com.universaldownloader.core.model.MediaFormat
import com.universaldownloader.core.model.MediaInfo
import kotlinx.coroutines.flow.Flow

/**
 * Extraction abstraction mandated by the `varghq-android-downloader-integration`
 * skill. VargHQ (`vargHQ/social-media-video-downloader`, MIT) is the reference;
 * its yt-dlp engine must be supplied by an Android-safe runner. NOT verified,
 * NOT implemented beyond DirectMedia, NOT compiled here.
 *
 * Adapted to existing project models; not duplicating them.
 * Application-level queue/persistence/notifications/library stay in
 * [DownloadManager]. This engine provides info + formats + actual download.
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
    val maxHeight: Int? = null,
)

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
