package com.karrar.downloadmanager.downloader

import android.content.Context
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Mergeable Android-library engine backed by `yausername/youtubedl-android`.
 *
 * Real Android CPython + yt-dlp + QuickJS + FFmpeg + aria2c runtime. No app
 * UI, no service, no queue, no cookies, no account, no DRM/paywall bypass. The
 * host app owns persistence, queueing, notifications, Media3 playback and
 * user-facing license display. This class does not introduce a second queue.
 */
class KarrarYtDlpEngine(private val context: Context) {

    @Volatile
    private var ready: Boolean = false

    suspend fun initialize(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            ensureInitialized()
        }
    }

    suspend fun getInfo(url: String): KarrarMediaInfo = withContext(Dispatchers.IO) {
        ensureInitialized()
        try {
            val request = YoutubeDLRequest(url)
                .addOption("--no-playlist")
                .addOption("--no-warnings")
            val info = YoutubeDL.getInfo(request)
            val formats = info.formats.orEmpty().mapNotNull { format ->
                val id = format.formatId?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val direct = format.url?.takeIf { it.startsWith("http://") || it.startsWith("https://") } ?: return@mapNotNull null
                val ext = format.ext?.lowercase().orEmpty()
                val height = format.height.coerceAtLeast(0)
                val width = format.width.coerceAtLeast(0)
                val audioOnly = height <= 0 && format.vcodec.isNullOrBlank() && !format.acodec.isNullOrBlank()
                KarrarMediaFormat(
                    id = id,
                    label = listOfNotNull(
                        height.takeIf { it > 0 }?.let { "${it}p" },
                        ext.takeIf { it.isNotBlank() },
                        if (audioOnly) "audio" else null,
                    ).joinToString(" · ").ifBlank { id },
                    mimeType = mimeFor(ext),
                    width = width.takeIf { it > 0 },
                    height = height.takeIf { it > 0 },
                    contentLength = format.fileSize.takeIf { it > 0 } ?: format.fileSizeApproximate.takeIf { it > 0 },
                    directUrl = direct,
                    audioOnly = audioOnly,
                )
            }
            KarrarMediaInfo(
                platformId = info.extractorKey?.ifBlank { info.extractor } ?: info.extractor ?: "yt-dlp",
                title = info.title?.ifBlank { info.fulltitle }?.ifBlank { "Untitled" } ?: "Untitled",
                sourceUrl = info.webpageUrl?.ifBlank { url } ?: url,
                thumbnailUrl = info.thumbnail?.takeIf { it.isNotBlank() },
                durationMs = info.duration.takeIf { it > 0 }?.times(1000L),
                formats = formats,
                description = info.description?.takeIf { it.isNotBlank() },
                uploader = info.uploader?.takeIf { it.isNotBlank() },
                extractor = info.extractor?.takeIf { it.isNotBlank() } ?: info.extractorKey?.takeIf { it.isNotBlank() },
                verified = false,
                limitation = "yt-dlp engine result; permitted public content only; no per-site verification claim.",
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: YoutubeDLException) {
            throw KarrarYtDlpException(sanitize(e.message ?: "extraction failed"))
        } catch (t: Throwable) {
            throw KarrarYtDlpException(sanitize(t.message ?: "extraction failed"))
        }
    }

    suspend fun getFormats(url: String): List<KarrarMediaFormat> = getInfo(url).formats

    suspend fun download(
        request: KarrarDownloadRequest,
        onProgress: (KarrarDownloadProgress) -> Unit = {},
    ): KarrarDownloadResult = withContext(Dispatchers.IO) {
        ensureInitialized()
        if (!request.permittedPublicContentOnly) return@withContext KarrarDownloadResult.Failure("only permitted public content is supported")
        val outputDir = File(request.outputDir).apply { mkdirs() }
        if (!outputDir.isDirectory) return@withContext KarrarDownloadResult.Failure("cannot create output directory")

        val formatId = request.formatId.ifBlank { "best" }
        val outputTemplate = File(outputDir, "%(title).80s [%(id)s].%(ext)s").absolutePath
        val ytRequest = YoutubeDLRequest(request.url)
            .addOption("--no-playlist")
            .addOption("--no-mtime")
            .addOption("--newline")
            .addOption("--progress")
            .addOption("--print", "after_move:filepath")
            .addOption("-f", formatId)
            .addOption("-o", outputTemplate)
            .addOption("--downloader", "libaria2c.so")
        if (formatId.contains('+') || formatId.contains("bestvideo")) ytRequest.addOption("--merge-output-format", "mp4")
        if (request.audioOnly) {
            ytRequest.addOption("--extract-audio").addOption("--audio-format", "mp3").addOption("--audio-quality", "0")
        }
        request.maxHeight?.takeIf { it > 0 }?.let { ytRequest.addOption("-S", "res:$it") }

        try {
            val response = YoutubeDL.execute(
                ytRequest,
                request.id,
                callback = { percent, etaSeconds, _ ->
                    onProgress(
                        KarrarDownloadProgress(
                            percent = percent.takeIf { it >= 0f },
                            etaSeconds = etaSeconds.takeIf { it >= 0L },
                        )
                    )
                },
            )
            if (response.exitCode != 0) return@withContext KarrarDownloadResult.Failure(response.err.ifBlank { response.out }.take(400))
            val file = extractOutputPath(response.out, outputDir)
                ?: outputDir.listFiles()?.filter { it.isFile }?.maxByOrNull { it.lastModified() }
                ?: return@withContext KarrarDownloadResult.Failure("download finished but no output file was found")
            KarrarDownloadResult.Success(file.absolutePath, mimeFor(file.extension), file.length())
        } catch (_: YoutubeDL.CanceledException) {
            KarrarDownloadResult.Cancelled
        } catch (_: CancellationException) {
            KarrarDownloadResult.Cancelled
        } catch (e: YoutubeDLException) {
            KarrarDownloadResult.Failure(sanitize(e.message ?: "download failed").take(400))
        } catch (t: Throwable) {
            KarrarDownloadResult.Failure(sanitize(t.message ?: "download failed").take(400))
        }
    }

    suspend fun cancel(downloadId: String) = withContext(Dispatchers.IO) {
        runCatching { YoutubeDL.destroyProcessById(downloadId) }
    }

    suspend fun supportedSites(): List<String> = withContext(Dispatchers.IO) {
        ensureInitialized()
        val response = YoutubeDL.execute(
            YoutubeDLRequest("https://example.com").addOption("--no-warnings").addOption("--list-extractors"),
            null,
            false,
        )
        response.out.lineSequence().map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("[") && Regex("[A-Za-z0-9_:-]+").matches(it) }
            .distinct().sorted().toList()
    }

    suspend fun updateEngine(): Result<String> = withContext(Dispatchers.IO) {
        ensureInitialized()
        runCatching {
            val status = YoutubeDL.updateYoutubeDL(context.applicationContext, YoutubeDL.UpdateChannel.STABLE)
            status?.name ?: YoutubeDL.UpdateStatus.DONE.name
        }
    }

    suspend fun versionName(): String? = withContext(Dispatchers.IO) {
        ensureInitialized()
        runCatching { YoutubeDL.versionName(context.applicationContext) }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    private fun ensureInitialized() {
        if (ready) return
        synchronized(this) {
            if (ready) return
            runCatching { FFmpeg.getInstance().init(context.applicationContext) }
            runCatching { Aria2c.getInstance().init(context.applicationContext) }
            YoutubeDL.getInstance().init(context.applicationContext)
            ready = true
        }
    }

    private fun extractOutputPath(out: String, outputDir: File): File? {
        out.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList().asReversed().forEach { line ->
            val candidate = line.removePrefix("after_move:").trim()
            val file = File(candidate)
            if (file.isFile) return file
            val relative = File(outputDir, candidate)
            if (relative.isFile) return relative
        }
        return null
    }

    private fun mimeFor(ext: String): String = when (ext.lowercase()) {
        "mp4", "m4v" -> "video/mp4"
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "mov" -> "video/quicktime"
        "mp3" -> "audio/mpeg"
        "m4a", "aac" -> "audio/mp4"
        "ogg", "opus" -> "audio/ogg"
        "wav" -> "audio/wav"
        "flac" -> "audio/flac"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        else -> "application/octet-stream"
    }

    private fun sanitize(message: String): String = message
        .replace(Regex("(?i)(password|token|cookie|authorization)\\s*[:=]\\s*\\S+"), "$1=[REDACTED]")
        .take(400)
}

class KarrarYtDlpException(message: String) : Exception(message)
