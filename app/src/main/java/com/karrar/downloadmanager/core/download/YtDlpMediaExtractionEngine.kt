package com.karrar.downloadmanager.core.download

import android.content.Context
import com.karrar.downloadmanager.core.model.AppError
import com.karrar.downloadmanager.core.model.AppErrorException
import com.karrar.downloadmanager.core.model.DownloadItem
import com.karrar.downloadmanager.core.model.DownloadState
import com.karrar.downloadmanager.core.model.MediaFormat
import com.karrar.downloadmanager.core.model.MediaInfo
import com.karrar.downloadmanager.core.model.MediaKind
import com.karrar.downloadmanager.core.model.MediaSubtitle
import com.karrar.downloadmanager.core.model.SupportStatus
import com.karrar.downloadmanager.core.security.EngineErrorText
import com.karrar.downloadmanager.core.storage.SafeFileNames
import com.karrar.downloadmanager.platform.adapters.DirectMediaAdapter
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Real [MediaExtractionEngine] backed by `yausername/youtubedl-android`.
 *
 * The bundled runtime is official yt-dlp on Android CPython with QuickJS for
 * JavaScript challenges, FFmpeg for merging/audio extraction, and aria2c as an
 * optional transport. No second queue is created; callers can use this class
 * directly, while [DownloadManager] remains the app's persistent queue.
 *
 * Security limits are intentional: public content only. No cookies, accounts,
 * DRM, paywall, private-account, anti-bot, geo-block, or rate-limit bypass. No
 * credential options are ever added to a `YoutubeDLRequest`.
 */
class YtDlpMediaExtractionEngine(private val context: Context) : MediaExtractionEngine {

    @Volatile
    private var ready: Boolean = false

    private fun ensureInitialized() {
        if (ready) return
        synchronized(this) {
            if (ready) return
            // Optional helpers must not disable progressive-format extraction.
            runCatching { FFmpeg.getInstance().init(context.applicationContext) }
            runCatching { Aria2c.getInstance().init(context.applicationContext) }
            try {
                YoutubeDL.getInstance().init(context.applicationContext)
                ready = true
            } catch (first: Throwable) {
                // Repair a runtime that a previous interrupted launch left half
                // extracted, then report the real (second) failure if any.
                val repaired = runCatching {
                    val dir = File(context.applicationContext.noBackupFilesDir, RUNTIME_DIR)
                    val existed = dir.exists()
                    if (existed) dir.deleteRecursively()
                    existed
                }.getOrDefault(false)
                if (repaired) {
                    try {
                        YoutubeDL.getInstance().init(context.applicationContext)
                        ready = true
                        return
                    } catch (_: Throwable) {
                        // Fall through to the report below with the first error.
                    }
                }
                throw AppErrorException(
                    AppError.Engine(EngineErrorText.sanitize(first, "engine initialization failed"))
                )
            }
        }
    }

    override suspend fun getInfo(url: String): MediaInfo = withContext(Dispatchers.IO) {
        ensureInitialized()
        try {
            val response = YoutubeDL.execute(
                YoutubeDLRequest(url)
                    .addOption("--no-playlist")
                    .addOption("--no-warnings")
                    .addOption("--dump-json"),
                null,
                false,
            )
            val json = response.out.lineSequence()
                .map { it.trim() }
                .firstOrNull { it.startsWith("{") && it.endsWith("}") }
                ?: throw AppErrorException(AppError.Engine("no JSON metadata returned"))
            parseMediaInfo(json, url)
        } catch (e: AppErrorException) {
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            throw AppErrorException(
                AppError.Engine(EngineErrorText.sanitize(t, "extraction failed"))
            )
        }
    }

    override suspend fun getFormats(url: String): List<MediaFormat> = getInfo(url).formats

    override suspend fun download(
        request: DownloadRequest,
        onProgress: (DownloadProgress) -> Unit,
    ): DownloadResult = withContext(Dispatchers.IO) {
        ensureInitialized()
        if (!request.permittedPublicContentOnly) {
            return@withContext DownloadResult.Failure("only permitted public content is supported")
        }
        val outputDir = File(request.outputDir).apply { mkdirs() }
        if (!outputDir.isDirectory) return@withContext DownloadResult.Failure("cannot create output directory")

        val processId = request.id
        val source = request.url
        val formatId = request.formatId.ifBlank { "best" }
        val outputTemplate = File(
            outputDir,
            "%(title).80s [%(id)s].%(ext)s"
        ).absolutePath

        val ytRequest = YoutubeDLRequest(source)
            .addOption("--no-playlist")
            .addOption("--no-mtime")
            .addOption("--newline")
            .addOption("--progress")
            .addOption("--print", "after_move:filepath")
            .addOption("-o", outputTemplate)

        if (request.audioOnly) {
            ytRequest.addOption("-f", "bestaudio/best")
            ytRequest.addOption("--extract-audio")
                .addOption("--audio-format", "mp3")
                .addOption("--audio-quality", "0")
        } else {
            // Prefer progressive or merge video+audio to avoid failures on video-only format ids.
            val f = when {
                formatId.isBlank() || formatId == "best" -> "bestvideo*+bestaudio/best"
                formatId.contains('+') -> formatId
                formatId == "bestaudio" -> "bestaudio/best"
                else -> "$formatId+bestaudio/bestvideo*+bestaudio/best"
            }
            ytRequest.addOption("-f", f)
            ytRequest.addOption("--merge-output-format", "mp4")
        }
        request.maxHeight?.let { height ->
            if (height > 0) ytRequest.addOption("-S", "res:$height")
        }

        try {
            val response = YoutubeDL.execute(
                ytRequest,
                processId,
                callback = { percent, etaSeconds, line ->
                    onProgress(
                        DownloadProgress(
                            percent = percent.takeIf { it >= 0f },
                            bytesDownloaded = 0L,
                            totalBytes = null,
                            speedBps = null,
                            etaSeconds = etaSeconds.takeIf { it >= 0L },
                            state = DownloadState.DOWNLOADING,
                        )
                    )
                },
            )
            if (response.exitCode != 0) {
                val raw = listOf(response.err, response.out).filter { it.isNotBlank() }
                    .joinToString("\n")
                return@withContext DownloadResult.Failure(
                    EngineErrorText.sanitize(RuntimeException(raw), "download failed")
                )
            }
            val file = extractOutputPath(response.out, outputDir)
                ?: outputDir.listFiles()
                    ?.filter { it.isFile }
                    ?.maxByOrNull { it.lastModified() }
                ?: return@withContext DownloadResult.Failure("download finished but no output file was found")

            val mime = mimeFor(file.extension)
            val kind = DirectMediaAdapter.mediaKind(mime)
            val item = DownloadItem(
                sourceUrl = source,
                directUrl = source,
                title = file.name,
                formatId = formatId,
                mimeType = mime,
                kind = kind,
                state = DownloadState.COMPLETED,
                bytesDownloaded = file.length(),
                totalBytes = file.length(),
                filePath = file.absolutePath,
                updatedAt = System.currentTimeMillis(),
            )
            DownloadResult.Success(item = item, path = file.absolutePath)
        } catch (_: YoutubeDL.CanceledException) {
            DownloadResult.Cancelled
        } catch (_: CancellationException) {
            DownloadResult.Cancelled
        } catch (e: YoutubeDLException) {
            DownloadResult.Failure(EngineErrorText.sanitize(e, "download failed").take(MAX_MESSAGE))
        } catch (t: Throwable) {
            DownloadResult.Failure(EngineErrorText.sanitize(t, "download failed").take(MAX_MESSAGE))
        }
    }

    override suspend fun cancel(downloadId: String) {
        withContext(Dispatchers.IO) {
            runCatching { YoutubeDL.destroyProcessById(downloadId) }
        }
    }

    suspend fun supportedSites(): List<String> = withContext(Dispatchers.IO) {
        ensureInitialized()
        val response = YoutubeDL.execute(
            YoutubeDLRequest("https://example.com")
                .addOption("--no-warnings")
                .addOption("--list-extractors"),
            null,
            false,
        )
        response.out.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("[") && EXTRACTOR_NAME.matches(it) }
            .distinct()
            .sorted()
            .toList()
    }

    suspend fun versionName(): String? = withContext(Dispatchers.IO) {
        ensureInitialized()
        runCatching { YoutubeDL.versionName(context) }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    private fun parseMediaInfo(raw: String, fallbackUrl: String): MediaInfo {
        val json = JSONObject(raw)
        val formats = json.optJSONArray("formats").toList().mapNotNull { format ->
            parseFormat(format)
        }
        val sourceUrl = json.optString("webpage_url").ifBlank { fallbackUrl }
        val title = json.optString("title").ifBlank { json.optString("fulltitle") }.ifBlank { "Untitled" }
        val durationSeconds = json.optDouble("duration", Double.NaN)
        return MediaInfo(
            platformId = json.optString("extractor_key").ifBlank { json.optString("extractor") }.ifBlank { "yt-dlp" },
            title = title,
            sourceUrl = sourceUrl,
            thumbnailUrl = json.optString("thumbnail").takeIf { it.isNotBlank() },
            durationMs = if (durationSeconds.isNaN() || durationSeconds <= 0) null else (durationSeconds * 1000).toLong(),
            formats = formats,
            status = SupportStatus.EXPERIMENTAL,
            limitation = "yt-dlp engine result; permitted public content only; no per-site verification claim.",
            description = json.optString("description").takeIf { it.isNotBlank() },
            uploader = json.optString("uploader").takeIf { it.isNotBlank() },
            subtitles = parseSubtitles(json.optJSONObject("subtitles"), automatic = false) +
                parseSubtitles(json.optJSONObject("automatic_captions"), automatic = true),
            extractor = json.optString("extractor").takeIf { it.isNotBlank() }
                ?: json.optString("extractor_key").takeIf { it.isNotBlank() },
        )
    }

    private fun parseFormat(obj: JSONObject): MediaFormat? {
        val id = obj.optString("format_id").takeIf { it.isNotBlank() } ?: return null
        val direct = obj.optString("url").takeIf { it.startsWith("http://") || it.startsWith("https://") } ?: return null
        val ext = obj.optString("ext").lowercase()
        val vcodec = obj.optString("vcodec")
        val acodec = obj.optString("acodec")
        val height = obj.optInt("height", 0)
        val width = obj.optInt("width", 0)
        val audioOnly = (height <= 0) && vcodec.isBlank() && acodec.isNotBlank()
        val fps = obj.optDouble("fps", 0.0)
        return MediaFormat(
            id = id,
            label = listOfNotNull(
                height.takeIf { it > 0 }?.let { "${it}p" },
                fps.takeIf { it > 0.0 }?.let { "${it.toInt()}fps" },
                ext.takeIf { it.isNotBlank() },
                if (audioOnly) "audio" else null,
            ).joinToString(" · ").ifBlank { id },
            mimeType = mimeFor(ext),
            width = width.takeIf { it > 0 },
            height = height.takeIf { it > 0 },
            contentLength = obj.optLong("filesize", 0L).takeIf { it > 0 }
                ?: obj.optLong("filesize_approx", 0L).takeIf { it > 0 },
            directUrl = direct,
            audioOnly = audioOnly,
        )
    }

    private fun parseSubtitles(obj: JSONObject?, automatic: Boolean): List<MediaSubtitle> {
        if (obj == null) return emptyList()
        val result = mutableListOf<MediaSubtitle>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val language = keys.next()
            val entries = obj.optJSONArray(language)?.toList() ?: emptyList()
            entries.forEach { subtitle ->
                val url = subtitle.optString("url").takeIf { it.isNotBlank() }
                result += MediaSubtitle(
                    language = language,
                    url = url,
                    mimeType = subtitle.optString("ext").takeIf { it.isNotBlank() },
                    label = subtitle.optString("name").takeIf { it.isNotBlank() },
                    automatic = automatic,
                )
            }
        }
        return result
    }

    private fun JSONArray?.toList(): List<JSONObject> {
        if (this == null) return emptyList()
        val result = mutableListOf<JSONObject>()
        for (index in 0 until length()) {
            optJSONObject(index)?.let { result += it }
        }
        return result
    }

    private fun extractOutputPath(out: String, outputDir: File): File? {
        val lines = out.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        lines.asReversed().forEach { line ->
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
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        else -> "application/octet-stream"
    }

    private companion object {
        const val MAX_MESSAGE = 400
        const val RUNTIME_DIR = "youtubedl-android"
        val EXTRACTOR_NAME = Regex("""[A-Za-z0-9_:-]+""")
    }
}
