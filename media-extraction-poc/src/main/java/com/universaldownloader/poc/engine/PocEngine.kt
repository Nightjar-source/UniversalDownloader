package com.universaldownloader.poc.engine

import java.io.File

/**
 * Standalone PoC extraction contract (mirrors :app MediaExtractionEngine but
 * keeps the isolated module dependency-free from :app). Status vocabulary is
 * honest: values come from a real engine run, never fabricated.
 */

/** One selectable quality exactly as reported by the engine. */
data class PocFormat(
    /** yt-dlp format_id, or "direct" for the plain HTTP engine. */
    val id: String,
    /** Human-readable label built from real format fields. */
    val label: String,
    val ext: String?,
    val width: Int,
    val height: Int,
    val fps: Int,
    val vcodec: String?,
    val acodec: String?,
    /** 0 = unknown (engine reported no size). */
    val filesizeBytes: Long,
    /** Total bitrate in kbps, 0 = unknown. */
    val tbrKbps: Int,
    val isAudioOnly: Boolean,
    /** Direct media URL when the engine exposed one (null = resolved at download time). */
    val directUrl: String?,
)

data class PocMediaInfo(
    val title: String,
    val thumbnailUrl: String?,
    /** 0 = unknown. */
    val durationSeconds: Int,
    val uploader: String?,
    val extractor: String?,
    val webpageUrl: String,
    /** Empty means "engine found nothing downloadable" — never padded with fakes. */
    val formats: List<PocFormat>,
)

sealed interface PocAnalyzeResult {
    data class Success(val info: PocMediaInfo) : PocAnalyzeResult
    data class Failure(val message: String) : PocAnalyzeResult
}

/**
 * Real progress. [percent] null = engine has not produced a parseable
 * percentage yet (indeterminate bar). Never invented.
 */
data class PocProgress(
    val percent: Float?,
    val etaSeconds: Long?,
    val rawLine: String,
) {
    companion object {
        /**
         * Upstream `StreamProcessExtractor` callback semantics (verified in
         * youtubedl-android source): percent starts at -1f and eta at -1L until
         * a matching progress line is parsed; values are 0..100 and seconds.
         */
        fun fromCallback(percent: Float, etaSeconds: Long, line: String): PocProgress =
            PocProgress(
                percent = percent.takeIf { it >= 0f },
                etaSeconds = etaSeconds.takeIf { it >= 0L },
                rawLine = line,
            )
    }
}

sealed interface PocDownloadResult {
    data class Success(val file: File) : PocDownloadResult
    data class Failure(val message: String) : PocDownloadResult
    data object Cancelled : PocDownloadResult
}

interface PocExtractionEngine {
    val engineId: String
    /** True once the engine runtime is usable (yt-dlp extracted, HTTP client built). */
    val isAvailable: Boolean

    /** Fetch real metadata + qualities for a validated public URL. */
    suspend fun analyze(url: String): PocAnalyzeResult

    /** Download the selected format into [destinationDir]; progress is measured. */
    suspend fun download(
        url: String,
        formatSelector: String,
        destinationDir: File,
        onProgress: (PocProgress) -> Unit,
    ): PocDownloadResult

    /** Best-effort cancel of the in-flight download process. */
    fun cancel()
}
