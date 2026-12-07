package com.karrar.downloadmanager.platform.adapters

import android.content.Context
import com.karrar.downloadmanager.core.model.AppError
import com.karrar.downloadmanager.core.model.MediaFormat
import com.karrar.downloadmanager.core.model.MediaInfo
import com.karrar.downloadmanager.core.model.Outcome
import com.karrar.downloadmanager.core.model.PlatformCapabilities
import com.karrar.downloadmanager.core.model.SupportStatus
import com.karrar.downloadmanager.core.security.EngineErrorText
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.OkHttpClient

/**
 * Real extraction adapter for the shipped app, backed by the same verified
 * youtubedl-android engine used by the isolated PoC. It does NOT claim
 * per-platform support: status stays EXPERIMENTAL until a permitted URL for
 * that specific platform passes a recorded test. No cookies, no login, no
 * DRM/paywall/anti-bot handling.
 *
 * Every engine call is guarded against [Throwable], not [Exception]: the
 * bundled Python/FFmpeg runtime can fail with `UnsatisfiedLinkError` or
 * `ExceptionInInitializerError` on devices whose native ABI or page size the
 * prebuilt binaries do not support. Those are `Error`s, and letting one escape
 * used to close the whole app as soon as a link was inspected.
 */
class YtDlpAdapter(private val context: Context) : PlatformAdapter {
    override val platformId = "yt-dlp"
    override val displayName = "yt-dlp engine"
    override val canonicalDomains: Set<String> = emptySet()
    override val shortDomains: Set<String> = emptySet()

    @Volatile
    private var ready: Boolean = false

    @Volatile
    private var initFailure: String? = null

    /** Non-null when the last initialization attempt failed. Shown verbatim in the UI. */
    val initializationError: String?
        get() = initFailure

    val isReady: Boolean
        get() = ready

    private fun ensureInitialized() {
        if (ready) return
        synchronized(this) {
            if (ready) return
            // FFmpeg and aria2c are optional helpers: a failure there must not
            // disable extraction of progressive formats.
            runCatching { FFmpeg.getInstance().init(context) }
            runCatching { Aria2c.getInstance().init(context) }
            try {
                YoutubeDL.getInstance().init(context)
                ready = true
                initFailure = null
            } catch (t: Throwable) {
                initFailure = EngineErrorText.sanitize(t, "engine initialization failed")
            }
        }
    }

    /** Direct file URLs are handled earlier by DirectMediaAdapter. */
    override fun canHandle(url: HttpUrl): Boolean =
        url.scheme == "http" || url.scheme == "https"

    override fun capabilities() = PlatformCapabilities(
        platformId = platformId,
        displayName = displayName,
        status = SupportStatus.EXPERIMENTAL,
        supportsMetadata = true,
        supportsDirectDownload = true,
        extractionCapable = true,
        downloadCapable = true,
        limitation = "Real engine; no platform-specific permitted test recorded yet.",
        evidence = "Engine init + --dump-json + permitted-sample download verified on x86_64 emulator (CI run 46827080804).",
    )

    override suspend fun resolve(url: HttpUrl, client: OkHttpClient): Outcome<MediaInfo> =
        withContext(Dispatchers.IO) {
            ensureInitialized()
            initFailure?.let { reason ->
                return@withContext Outcome.Failure(AppError.Engine(reason))
            }
            try {
                val request = YoutubeDLRequest(url.toString())
                    .addOption("--no-playlist")
                val info = YoutubeDL.getInfo(request)
                val formats = info.formats.orEmpty().mapNotNull { f ->
                    val id = f.formatId?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val direct = f.url?.takeIf { it.startsWith("http") } ?: return@mapNotNull null
                    val ext = f.ext?.lowercase().orEmpty()
                    val audioOnly = (f.height == 0 || f.height <= 0) &&
                        f.vcodec.isNullOrBlank() && !f.acodec.isNullOrBlank()
                    MediaFormat(
                        id = id,
                        label = listOfNotNull(
                            f.height.takeIf { it > 0 }?.let { "${it}p" },
                            f.fps.takeIf { it > 0 }?.let { "${it}fps" },
                            ext.takeIf { it.isNotBlank() },
                            if (audioOnly) "audio" else null,
                        ).joinToString(" · ").ifBlank { id },
                        mimeType = ext.toMime(),
                        width = f.width.takeIf { it > 0 },
                        height = f.height.takeIf { it > 0 },
                        contentLength = f.fileSize.takeIf { it > 0 }
                            ?: f.fileSizeApproximate.takeIf { it > 0 },
                        directUrl = direct,
                        audioOnly = audioOnly,
                    )
                } // closes mapNotNull
                val effectiveFormats = formats.ifEmpty { directFallback(info) }
                if (effectiveFormats.isEmpty()) {
                    Outcome.Failure(
                        AppError.Engine("no downloadable formats were returned for this link")
                    )
                } else {
                    Outcome.Success(
                        MediaInfo(
                            platformId = platformId,
                            title = info.title?.takeIf { it.isNotBlank() } ?: "Untitled",
                            sourceUrl = url.toString(),
                            thumbnailUrl = info.thumbnail?.takeIf { it.isNotBlank() },
                            durationMs = info.duration?.takeIf { it > 0 }?.times(1000L),
                            formats = effectiveFormats,
                            status = SupportStatus.EXPERIMENTAL,
                            limitation = "yt-dlp engine result; platform not individually verified.",
                            description = info.description?.takeIf { it.isNotBlank() },
                            uploader = info.uploader?.takeIf { it.isNotBlank() },
                            extractor = info.extractor?.takeIf { it.isNotBlank() }
                                ?: info.extractorKey?.takeIf { it.isNotBlank() },
                        )
                    )
                }
            } catch (t: Throwable) {
                Outcome.Failure(
                    AppError.Engine(EngineErrorText.sanitize(t, fallback = "extraction failed"))
                )
            }
        }

    /** Version reported by the bundled extractor, or null when it never started. */
    suspend fun versionName(): String? = withContext(Dispatchers.IO) {
        ensureInitialized()
        if (!ready) return@withContext null
        runCatching { YoutubeDL.versionName(context) }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    /**
     * The engine's own extractor list (`--list-extractors`). This is the honest
     * answer to "which sites does it support?": a real list produced by the
     * bundled binary, not a marketing number.
     */
    suspend fun supportedSites(): Outcome<List<String>> = withContext(Dispatchers.IO) {
        ensureInitialized()
        initFailure?.let { return@withContext Outcome.Failure(AppError.Engine(it)) }
        try {
            val request = YoutubeDLRequest("https://example.com")
                .addOption("--no-warnings")
                .addOption("--list-extractors")
            // Explicit arity: the library exposes two `execute` overloads whose
            // parameters are all optional, so a one-argument call is ambiguous.
            val response = YoutubeDL.execute(request, null, false)
            if (response.exitCode != 0) {
                val raw = listOf(response.err, response.out).filter { it.isNotBlank() }
                    .joinToString("\n")
                return@withContext Outcome.Failure(
                    AppError.Engine(
                        EngineErrorText.sanitize(RuntimeException(raw), "listing extractors failed")
                    )
                )
            }
            val sites = response.out.lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("[") && EXTRACTOR_NAME.matches(it) }
                .distinct()
                .sorted()
                .toList()
            if (sites.isEmpty()) {
                val raw = listOf(response.err, response.out).filter { it.isNotBlank() }
                    .joinToString("\n")
                Outcome.Failure(
                    AppError.Engine(
                        EngineErrorText.sanitize(RuntimeException(raw), "listing extractors failed")
                    )
                )
            } else {
                Outcome.Success(sites)
            }
        } catch (t: Throwable) {
            Outcome.Failure(
                AppError.Engine(EngineErrorText.sanitize(t, "listing extractors failed"))
            )
        }
    }

    /**
     * User-initiated update from the extractor's own official release feed.
     * Never runs automatically; the UI asks first. No cookies, no account and
     * no third-party mirror is involved.
     */
    suspend fun updateEngine(): Outcome<String> = withContext(Dispatchers.IO) {
        ensureInitialized()
        initFailure?.let { return@withContext Outcome.Failure(AppError.Engine(it)) }
        try {
            val status = YoutubeDL.updateYoutubeDL(context, YoutubeDL.UpdateChannel.STABLE)
            Outcome.Success(status?.name ?: YoutubeDL.UpdateStatus.DONE.name)
        } catch (t: Throwable) {
            Outcome.Failure(
                AppError.Engine(EngineErrorText.sanitize(t, "engine update failed"))
            )
        }
    }

    /**
     * Image-only / direct posts (Instagram photos, X image tweets, Telegram
     * image posts, Pinterest pins, GIFs…) return no `formats[]`. Fall back to a
     * single direct format when a real `url` + known extension is present.
     */
    private fun directFallback(info: com.yausername.youtubedl_android.mapper.VideoInfo): List<MediaFormat> {
        val direct = info.url?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
            ?: return emptyList()
        val ext = info.ext?.lowercase().orEmpty().ifBlank {
            direct.substringBefore('?').substringAfterLast('.', "").lowercase()
        }
        val mime = when (ext) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "mp4", "m4v" -> "video/mp4"
            "webm" -> "video/webm"
            "mov" -> "video/quicktime"
            "m4a", "aac" -> "audio/mp4"
            "mp3" -> "audio/mpeg"
            else -> return emptyList()
        }
        return listOf(
            MediaFormat(
                id = "direct",
                label = ext.ifBlank { "original" },
                mimeType = mime,
                directUrl = direct,
                audioOnly = mime.startsWith("audio/"),
            )
        )
    }

    private fun String.toMime(): String = when (this) {
        "mp4", "m4v" -> "video/mp4"
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "ogg", "opus" -> "audio/ogg"
        "wav" -> "audio/wav"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        else -> "application/octet-stream"
    }

    private companion object {
        val EXTRACTOR_NAME = Regex("""[A-Za-z0-9_:-]+""")
    }
}
