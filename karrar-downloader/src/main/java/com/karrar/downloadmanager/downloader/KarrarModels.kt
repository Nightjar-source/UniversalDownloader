package com.karrar.downloadmanager.downloader

/** A real downloadable representation returned by the extraction engine. Nothing is fabricated. */
data class KarrarMediaFormat(
    val id: String,
    val label: String,
    val mimeType: String,
    val width: Int? = null,
    val height: Int? = null,
    val contentLength: Long? = null,
    val directUrl: String,
    val audioOnly: Boolean = false,
    val videoOnly: Boolean = false,
)

data class KarrarSubtitle(
    val language: String,
    val url: String?,
    val mimeType: String? = null,
    val label: String? = null,
    val automatic: Boolean = false,
)

data class KarrarMediaInfo(
    val platformId: String,
    val title: String,
    val sourceUrl: String,
    val thumbnailUrl: String? = null,
    val durationMs: Long? = null,
    val formats: List<KarrarMediaFormat>,
    val description: String? = null,
    val uploader: String? = null,
    val subtitles: List<KarrarSubtitle> = emptyList(),
    val extractor: String? = null,
    /** Honest status; no per-site support is claimed without a permitted test. */
    val verified: Boolean = false,
    val limitation: String? = null,
)

data class KarrarDownloadRequest(
    val id: String,
    val url: String,
    val formatId: String,
    val outputDir: String,
    /** No DRM/paywall/login/private-account/anti-bot/rate-limit bypass. */
    val permittedPublicContentOnly: Boolean = true,
    val audioOnly: Boolean = false,
    val maxHeight: Int? = null,
)

data class KarrarDownloadProgress(
    /** Real percent 0..100, or null = indeterminate. */
    val percent: Float?,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long? = null,
    val speedBps: Long? = null,
    val etaSeconds: Long? = null,
)

sealed interface KarrarDownloadResult {
    data class Success(val filePath: String, val mimeType: String, val sizeBytes: Long) : KarrarDownloadResult
    data class Failure(val message: String) : KarrarDownloadResult
    data object Cancelled : KarrarDownloadResult
}
