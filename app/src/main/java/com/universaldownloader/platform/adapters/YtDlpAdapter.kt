package com.universaldownloader.platform.adapters

import android.content.Context
import com.universaldownloader.core.model.AppError
import com.universaldownloader.core.model.MediaFormat
import com.universaldownloader.core.model.MediaInfo
import com.universaldownloader.core.model.Outcome
import com.universaldownloader.core.model.PlatformCapabilities
import com.universaldownloader.core.model.SupportStatus
import com.universaldownloader.core.security.EngineErrorText
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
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
 */
class YtDlpAdapter(private val context: Context) : PlatformAdapter {
    override val platformId = "yt-dlp"
    override val displayName = "yt-dlp engine"
    override val canonicalDomains: Set<String> = emptySet()
    override val shortDomains: Set<String> = emptySet()

    @Volatile
    private var ready: Boolean = false

    private fun ensureInitialized() {
        if (ready) return
        synchronized(this) {
            if (!ready) {
                FFmpeg.getInstance().init(context)
                Aria2c.getInstance().init(context)
                YoutubeDL.getInstance().init(context)
                ready = true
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
            try {
                ensureInitialized()
            } catch (e: Exception) {
                // Python/FFmpeg extraction failure: report the real reason instead
                // of a generic "unknown error".
                return@withContext Outcome.Failure(
                    AppError.Engine(
                        EngineErrorText.sanitize(e, fallback = "engine initialization failed")
                    )
                )
            }
            try {
                val info = YoutubeDL.getInfo(url.toString())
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
                }
                if (formats.isEmpty()) {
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
                            formats = formats,
                            status = SupportStatus.EXPERIMENTAL,
                            limitation = "yt-dlp engine result; platform not individually verified.",
                        )
                    )
                }
            } catch (e: Exception) {
                Outcome.Failure(
                    AppError.Engine(EngineErrorText.sanitize(e, fallback = "extraction failed"))
                )
            }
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
}
