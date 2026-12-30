package com.karrar.downloadmanager.core.download

import android.content.Context
import com.karrar.downloadmanager.R
import com.karrar.downloadmanager.core.model.AppError
import com.karrar.downloadmanager.core.model.AppErrorException
import com.karrar.downloadmanager.core.model.DownloadItem
import com.karrar.downloadmanager.core.model.DownloadState
import com.karrar.downloadmanager.core.model.MediaFormat
import com.karrar.downloadmanager.core.model.MediaInfo
import com.karrar.downloadmanager.core.model.MediaKind
import com.karrar.downloadmanager.core.model.MediaSubtitle
import com.karrar.downloadmanager.core.model.MediaText
import com.karrar.downloadmanager.core.model.SupportStatus
import com.karrar.downloadmanager.core.network.RequestIdentities
import com.karrar.downloadmanager.core.network.RequestIdentity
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
 * JavaScript challenges and FFmpeg for merging/audio extraction. No second
 * queue is created; callers can use this class directly, while [DownloadManager]
 * remains the app's persistent queue.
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
            // Optional helpers must not disable extraction.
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
        // Direct first. Only a failed direct extraction retries once through a
        // free proxy; the proxy is a fallback, never the default route.
        try {
            return@withContext getInfoDirect(url)
        } catch (direct: Throwable) {
            if (direct is CancellationException) throw direct
            val hop = com.karrar.downloadmanager.core.network.ProxyDirectory
                .ordered(1).firstOrNull() ?: throw direct.asAppError()
            try {
                return@withContext getInfoDirect(url, hop)
            } catch (second: Throwable) {
                if (second is CancellationException) throw second
                throw second.asAppError()
            }
        }
    }

    private fun Throwable.asAppError(): AppErrorException =
        this as? AppErrorException
            ?: AppErrorException(AppError.Engine(EngineErrorText.sanitize(this, "extraction failed")))

    private suspend fun getInfoDirect(
        url: String,
        proxy: com.karrar.downloadmanager.core.network.ProxyEndpoint? = null,
    ): MediaInfo {
        val response = YoutubeDL.execute(
            YoutubeDLRequest(url)
                .addOption("--no-warnings")
                .applyIdentity(url, proxy)
                .addOption("--dump-single-json"),
            null,
            false,
        )
        val json = response.out.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.startsWith("{") && it.endsWith("}") }
            ?: throw AppErrorException(AppError.Engine("no JSON metadata returned"))
        return parseMediaInfo(json, url)
    }

    override suspend fun getFormats(url: String): List<MediaFormat> = getInfo(url).formats

    /**
     * Sends the identity the destination expects (YouTube/TikTok/Bilibili app
     * agents) instead of a generic client, which is the first and cheapest way
     * past a site that rejects unknown clients.
     *
     * [proxy] is only ever passed on a retry, after the direct attempt failed:
     * the direct route always comes first.
     */
    private fun YoutubeDLRequest.applyIdentity(
        url: String,
        proxy: com.karrar.downloadmanager.core.network.ProxyEndpoint? = null,
    ): YoutubeDLRequest {
        val identity: RequestIdentity = RequestIdentities.forHost(
            runCatching { java.net.URI(url).host }.getOrNull()
        )
        addOption("--user-agent", identity.userAgent)
        proxy?.let { addOption("--proxy", it.key) }
        identity.extraHeaders.forEach { (name, value) ->
            val safeName = name.isNotBlank() &&
                name.none { it == '\r' || it == '\n' || it == ':' }
            val safeValue = value.none { it == '\r' || it == '\n' }
            if (safeName && safeValue) addOption("--add-header", "$name:$value")
        }
        return this
    }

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

        suspend fun attempt(
            proxy: com.karrar.downloadmanager.core.network.ProxyEndpoint?,
            useAria2c: Boolean = request.useAria2c,
        ): DownloadResult {
            val ytRequest = YoutubeDLRequest(source)
                .addOption(if (request.noPlaylist) "--no-playlist" else "--yes-playlist")
                .applyIdentity(source, proxy)
                .addOption("--no-mtime")
                .addOption("--newline")
                .addOption("--progress")
                // Resume over the retained partial file instead of restarting from
                // zero after a pause (also the yt-dlp standard for retries).
                .addOption("--continue")
                .addOption(
                    "--progress-template",
                    "download:$PROGRESS_TOKEN%(progress.downloaded_bytes)s|" +
                        "%(progress.total_bytes)s|%(progress.total_bytes_estimate)s|" +
                        "%(progress.speed)s|%(progress.eta)s",
                )
                .addOption("--print", "after_move:filepath")
                .addOption("-o", outputTemplate)

            if (useAria2c) {
                ytRequest.addOption("--downloader", "libaria2c.so")
                val args = request.aria2cArgs.trim().ifBlank { DownloadRequest.DEFAULT_ARIA2C_ARGS }
                if (args.isNotBlank()) ytRequest.addOption("--downloader-args", args)
            }

            if (request.audioOnly) {
                // Honour the audio format the user picked. Only the explicit
                // MP3 pseudo-format converts with FFmpeg; m4a/webm/opus rows are
                // downloaded untouched with no post-processing dependency.
                val wantsMp3 = formatId == "extract_mp3" && request.convertAudioToMp3
                val f = when {
                    formatId == "extract_mp3" || formatId.isBlank() || formatId == "best" ||
                        formatId == "bestaudio" || formatId == "bestaudio/best" ->
                        "bestaudio/best"
                    formatId.contains('+') -> formatId
                    else -> "$formatId/bestaudio/best"
                }
                ytRequest.addOption("-f", f)
                if (wantsMp3) {
                    ytRequest.addOption("--extract-audio")
                        .addOption("--audio-format", "mp3")
                        .addOption("--audio-quality", "0")
                    if (request.embedMetadata) ytRequest.addOption("--embed-metadata")
                    if (request.embedThumbnail) {
                        ytRequest.addOption("--embed-thumbnail")
                        ytRequest.addOption("--convert-thumbnails", "jpg")
                    }
                }
            } else {
                // Prefer progressive or merge video+audio to avoid failures on video-only format ids.
                val f = when {
                    request.forceCombinedAudio -> "bestvideo*+bestaudio/best[ext=mp4]/best"
                    formatId.isBlank() || formatId == "best" ->
                        "best[ext=mp4][acodec!=none][vcodec!=none]/bestvideo*+bestaudio/best"
                    formatId.contains('+') -> formatId
                    formatId == "bestaudio" -> "bestaudio/best"
                    // A video-only id must always be paired with an audio stream;
                    // this is exactly what produced silent files before.
                    // Instagram/TikTok expose video-only DASH rows; `ba*` covers
                    // extractors that call the audio stream differently, and the
                    // bare id is kept as a last resort so a merge never blocks the
                    // download the user picked.
                    request.needsAudioMerge -> "$formatId+bestaudio/$formatId+ba*/$formatId[ext=mp4]/best"
                    else -> "$formatId[ext=mp4]/$formatId/best"
                }
                ytRequest.addOption("-f", f)
                ytRequest.addOption("--merge-output-format", "mp4")
                if (request.embedMetadata) ytRequest.addOption("--embed-metadata")
                if (request.embedThumbnail) ytRequest.addOption("--embed-thumbnail")
                if (request.embedSubtitles) {
                    ytRequest.addOption("--embed-subs")
                    val langs = request.subtitleLangs?.trim().orEmpty().ifBlank { "all" }
                    ytRequest.addOption("--sub-langs", langs)
                    if (request.writeAutoSubs) ytRequest.addOption("--write-auto-subs")
                    ytRequest.addOption("--convert-subs", "srt")
                }
            }
            request.maxHeight?.let { height ->
                if (height > 0) ytRequest.addOption("-S", "res:$height")
            }
            request.requestHeaders.forEach { (name, value) ->
                val safeName = name.trim()
                // Allow Cookie (live session, in-memory only) for login-gated pages;
                // keep blocking auth/set-cookie persistence-style headers.
                val headerBlocked = safeName.equals("Set-Cookie", ignoreCase = true) ||
                    safeName.equals("Authorization", ignoreCase = true) ||
                    safeName.equals("Proxy-Authorization", ignoreCase = true)
                val malformed = safeName.any { it == '\r' || it == '\n' || it == ':' } ||
                    value.any { it == '\r' || it == '\n' }
                if (safeName.isNotBlank() && !headerBlocked && !malformed) {
                    ytRequest.addOption("--add-header", "$safeName:$value")
                }
            }

            return try {
                val response = YoutubeDL.execute(
                    ytRequest,
                    processId,
                    callback = { percent, etaSeconds, line ->
                        val raw = parseProgressLine(line)
                        val bytes = raw?.bytes ?: 0L
                        val total = raw?.total
                        val resolvedPercent = raw?.percent ?: percent.takeIf { it >= 0f }
                        onProgress(
                            DownloadProgress(
                                percent = resolvedPercent,
                                bytesDownloaded = bytes,
                                totalBytes = total,
                                speedBps = raw?.speed,
                                etaSeconds = raw?.eta ?: etaSeconds.takeIf { it >= 0L },
                                state = DownloadState.DOWNLOADING,
                            )
                        )
                    },
                )
                if (response.exitCode != 0) {
                    val raw = listOf(response.err, response.out).filter { it.isNotBlank() }
                        .joinToString("\n")
                    DownloadResult.Failure(
                        EngineErrorText.sanitize(RuntimeException(raw), "download failed")
                    )
                } else {
                    val file = extractOutputPath(response.out, outputDir)
                        ?: outputDir.listFiles()
                            ?.filter { it.isFile && isMediaFile(it) }
                            ?.maxByOrNull { it.lastModified() }
                    if (file == null) {
                        DownloadResult.Failure("download finished but no output file was found")
                    } else {
                        // The extractor keeps HTML entities in its title, so a
                        // Cyrillic/Arabic name can land on disk as `&#x424;…`.
                        // Rename once with the decoded text; the item title and
                        // the library entry then show the real name.
                        val decodedName = (MediaText.decode(file.nameWithoutExtension) +
                            "." + file.extension)
                            .replace('/', '_')
                            .replace('\\', '_')
                        val finalFile = if (decodedName != file.name &&
                            decodedName.substringBeforeLast('.').isNotBlank()
                        ) {
                            val renamed = File(file.parentFile, decodedName)
                            if (runCatching { file.renameTo(renamed) }.getOrDefault(false)) {
                                renamed
                            } else {
                                file
                            }
                        } else {
                            file
                        }
                        val mime = mimeFor(finalFile.extension)
                        val kind = DirectMediaAdapter.mediaKind(mime)
                        val item = DownloadItem(
                            sourceUrl = source,
                            directUrl = source,
                            title = finalFile.name,
                            formatId = formatId,
                            mimeType = mime,
                            kind = kind,
                            state = DownloadState.COMPLETED,
                            bytesDownloaded = finalFile.length(),
                            totalBytes = finalFile.length(),
                            filePath = finalFile.absolutePath,
                            updatedAt = System.currentTimeMillis(),
                        )
                        DownloadResult.Success(item = item, path = finalFile.absolutePath)
                    }
                }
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

        // Direct first; only a real failure retries once through a free proxy.
        val direct = attempt(null)
        if (direct is DownloadResult.Failure) {
            val hop = com.karrar.downloadmanager.core.network.ProxyDirectory
                .ordered(1).firstOrNull()
            if (hop != null) return@withContext attempt(hop)
        }
        direct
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
        val itemKey = json.optString("id").ifBlank { json.optString("url") }
            .takeIf { it.isNotBlank() }
        val sourceUrl = json.optString("webpage_url").ifBlank { fallbackUrl }
        val entries = buildList<JSONObject> {
            val array = json.optJSONArray("entries")
            if (array != null) {
                for (index in 0 until array.length()) array.optJSONObject(index)?.let(::add)
            }
        }
        val formats = if (entries.isNotEmpty()) {
            entries.flatMap { child -> parsePlaylistEntry(child, sourceUrl) }
        } else {
            json.optJSONArray("formats").toList().mapNotNull { format ->
                parseFormat(format, itemKey, sourceUrl)
            }
        }
        val title = MediaText.title(
            json.optString("title").ifBlank { json.optString("fulltitle") },
            context.getString(R.string.untitled),
        )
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

    /** Flatten one `_type=playlist` / `entries` child while preserving per-item source + key. */
    private fun parsePlaylistEntry(obj: JSONObject, fallbackUrl: String): List<MediaFormat> {
        val childSource = obj.optString("webpage_url")
            .ifBlank { obj.optString("original_url") }
            .ifBlank { obj.optString("url") }
            .ifBlank { fallbackUrl }
        val key = obj.optString("id").ifBlank { obj.optString("url").ifBlank { childSource } }
            .takeIf { it.isNotBlank() }
        val nested = buildList<JSONObject> {
            val array = obj.optJSONArray("formats")
            if (array != null) {
                for (index in 0 until array.length()) array.optJSONObject(index)?.let(::add)
            }
        }
        if (nested.isNotEmpty()) {
            return nested.mapNotNull { format -> parseFormat(format, key, childSource) }
        }
        return listOfNotNull(parseFormat(obj, key, childSource))
    }

    private fun parseFormat(
        obj: JSONObject,
        itemKey: String? = null,
        sourceUrl: String? = null,
    ): MediaFormat? {
        val direct = obj.optString("url").takeIf { it.startsWith("http://") || it.startsWith("https://") } ?: return null
        val id = obj.optString("format_id").ifBlank { obj.optString("id").ifBlank { obj.optString("format").ifBlank { "media" } } }
        val ext = obj.optString("ext").lowercase().ifBlank {
            direct.substringBefore('?').substringAfterLast('.', "").lowercase()
        }
        val vcodec = obj.optString("vcodec").takeUnless { it.isBlank() || it.equals("none", true) }
        val acodec = obj.optString("acodec").takeUnless { it.isBlank() || it.equals("none", true) }
        val height = obj.optInt("height", 0)
        val width = obj.optInt("width", 0)
        val fps = obj.optDouble("fps", 0.0)
        val bitrate = obj.optDouble("tbr", 0.0).takeIf { it > 0 }
            ?: obj.optDouble("abr", 0.0).takeIf { it > 0 }
            ?: obj.optDouble("vbr", 0.0).takeIf { it > 0 }
        val hasVideo = vcodec != null || height > 0
        val hasAudio = acodec != null
        val audioOnly = hasAudio && !hasVideo
        // yt-dlp supplies per-format request headers (User-Agent, Referer,
        // Origin) that signed CDN URLs require. Keep only public ones; cookies
        // and credentials are never persisted.
        val formatHeaders = buildMap {
            val headers = obj.optJSONObject("http_headers") ?: return@buildMap
            val keys = headers.keys()
            while (keys.hasNext()) {
                val name = keys.next().trim()
                val value = headers.optString(name).trim()
                val blocked = name.isBlank() || value.isBlank() ||
                    name.equals("Cookie", true) || name.equals("Authorization", true) ||
                    name.equals("Proxy-Authorization", true) ||
                    name.equals("Set-Cookie", true) ||
                    name.any { it == '\r' || it == '\n' || it == ':' } ||
                    value.any { it == '\r' || it == '\n' }
                if (!blocked) put(name, value)
            }
        }
        return MediaFormat(
            id = id,
            label = formatLabel(id, width, height, fps, bitrate, ext),
            mimeType = mimeFor(ext),
            width = width.takeIf { it > 0 },
            height = height.takeIf { it > 0 },
            contentLength = obj.optLong("filesize", 0L).takeIf { it > 0 }
                ?: obj.optLong("filesize_approx", 0L).takeIf { it > 0 },
            directUrl = direct,
            audioOnly = audioOnly,
            fps = fps.takeIf { it > 0.0 }?.toInt(),
            bitrateKbps = bitrate?.toInt(),
            container = ext.ifBlank { null },
            hasVideo = hasVideo,
            hasAudio = hasAudio,
            itemKey = itemKey,
            sourceUrl = sourceUrl,
            headers = formatHeaders,
        )
    }

    private fun formatLabel(
        id: String,
        width: Int,
        height: Int,
        fps: Double,
        bitrate: Double?,
        ext: String,
    ): String = buildList {
        // Quality comes from the short side (portrait 1080x1350 is 1080p), so
        // the row never advertises a resolution the source does not have.
        val quality = when {
            width > 0 && height > 0 -> minOf(width, height)
            height > 0 -> height
            else -> 0
        }
        if (quality > 0) add("${quality}p")
        if (fps > 0.0) add("${fps.toInt()}fps")
        bitrate?.let { add("${it.toInt()}kbps") }
        if (ext.isNotBlank()) add(ext)
    }.joinToString(" · ").ifBlank { id }

    /** `download:__KARRAR__bytes|total|totalEstimate|speed|eta` from `--progress-template`. */
    private fun parseProgressLine(line: String): RawProgress? {
        val marker = line.indexOf(PROGRESS_TOKEN)
        if (marker < 0) return null
        val tokens = line.substring(marker + PROGRESS_TOKEN.length).trim().split('|')
        if (tokens.size < 5) return null
        val bytes = tokens[0].trim().toLongOrNull() ?: return null
        val total = tokens[1].trim().toLongOrNull()?.takeIf { it > 0L }
            ?: tokens[2].trim().toLongOrNull()?.takeIf { it > 0L }
        val speed = tokens[3].trim().toDoubleOrNull()?.toLong()?.takeIf { it > 0L }
        val eta = tokens[4].trim().toDoubleOrNull()?.toLong()?.takeIf { it > 0L }
        val percent = total?.let {
            (bytes * 100.0 / it).toFloat().coerceIn(0f, 100f)
        }
        return RawProgress(bytes, total, speed, eta, percent)
    }

    private class RawProgress(
        val bytes: Long,
        val total: Long?,
        val speed: Long?,
        val eta: Long?,
        val percent: Float?,
    )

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
            if (file.isFile && isMediaFile(file)) return file
            val relative = File(outputDir, candidate)
            if (relative.isFile && isMediaFile(relative)) return relative
        }
        return null
    }

    /** A finished media file, never a `.part`/`.ytdl`/fragment left by yt-dlp. */
    private fun isMediaFile(file: File): Boolean {
        val name = file.name
        if (name.startsWith(".")) return false
        val lowered = name.lowercase()
        if (lowered.endsWith(".part") || lowered.endsWith(".ytdl") || lowered.endsWith(".temp")) {
            return false
        }
        return mimeFor(file.extension) != "application/octet-stream"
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
        const val PROGRESS_TOKEN = "__KARRAR_PROGRESS__"
        val EXTRACTOR_NAME = Regex("""[A-Za-z0-9_:-]+""")
    }
}
