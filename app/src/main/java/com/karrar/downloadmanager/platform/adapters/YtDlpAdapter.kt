package com.karrar.downloadmanager.platform.adapters

import android.content.Context
import com.karrar.downloadmanager.R
import com.karrar.downloadmanager.core.model.AppError
import com.karrar.downloadmanager.core.model.MediaFormat
import com.karrar.downloadmanager.core.model.MediaInfo
import com.karrar.downloadmanager.core.model.Outcome
import com.karrar.downloadmanager.core.model.PlatformCapabilities
import com.karrar.downloadmanager.core.model.PlaylistEntry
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
import org.json.JSONObject
import java.io.File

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

    private val prefs by lazy {
        context.getSharedPreferences("engine_state", Context.MODE_PRIVATE)
    }

    /**
     * Oldest official STABLE yt-dlp release this build is validated against.
     * Extractor sets go stale within weeks (YouTube above all), so a build that
     * ships an older engine refreshes it from the official release feed on first
     * launch — same feed the in-app update button uses, STABLE channel only.
     */
    private val minStableVersion = "2026.12.06"

    /** Bounded refresh attempts per process: a failing link must never stall in a loop. */
    @Volatile
    private var refreshAttempts = 0

    /** Non-null when the last initialization attempt failed. Shown verbatim in the UI. */
    val initializationError: String?
        get() = initFailure

    val isReady: Boolean
        get() = ready

    private fun ensureInitialized() {
        if (ready) return
        synchronized(this) {
            if (ready) return
            // FFmpeg/aria2c are optional helpers: a failure there must not disable
            // extraction. aria2c is used when yt-dlp is asked for libaria2c.so.
            runCatching { FFmpeg.getInstance().init(context) }
            runCatching { Aria2c.getInstance().init(context) }
            try {
                YoutubeDL.getInstance().init(context)
                ready = true
                initFailure = null
            } catch (first: Throwable) {
                // A first run that was killed mid-extraction leaves a truncated
                // Python tree, and every later launch fails the same way. Wipe
                // the runtime once and retry before reporting the failure.
                if (resetRuntime()) {
                    try {
                        YoutubeDL.getInstance().init(context)
                        ready = true
                        initFailure = null
                    } catch (second: Throwable) {
                        initFailure = EngineErrorText.sanitize(second, "engine initialization failed")
                    }
                } else {
                    initFailure = EngineErrorText.sanitize(first, "engine initialization failed")
                }
            }
        }
    }

    /** Deletes the extracted runtime; true only when there was something to delete. */
    private fun resetRuntime(): Boolean = runCatching {
        val dir = File(context.noBackupFilesDir, RUNTIME_DIR)
        val existed = dir.exists()
        if (existed) dir.deleteRecursively()
        existed
    }.getOrDefault(false)

    /**
     * Asks the bundled binary itself for its version (`--version`). Reading the
     * library preference is not proof that the runtime starts, and an engine
     * that cannot start is exactly the failure this app has to detect.
     */
    private fun probeVersion(): String? = runCatching {
        val response = YoutubeDL.execute(
            YoutubeDLRequest("https://example.com").addOption("--version"),
            null,
            false,
        )
        if (response.exitCode != 0) return@runCatching null
        response.out.lineSequence()
            .map { it.trim() }
            .firstOrNull { VERSION.matches(it) }
    }.getOrNull()

    /** What the updater recorded. Cheap: no engine process is started. */
    private fun prefVersion(): String? = runCatching { YoutubeDL.versionName(context) }
        .getOrNull()
        ?.takeIf { VERSION.matches(it.trim()) }

    /** Whatever version can be established: the binary first, the preference last. */
    private fun engineVersion(): String? = probeVersion() ?: prefVersion()

    /** True when the running extractor set predates the validated release. */
    private fun isStale(version: String?): Boolean {
        if (version.isNullOrBlank()) return true
        val have = version.split('.', '-').mapNotNull { it.toIntOrNull() }
        val want = minStableVersion.split('.').mapNotNull { it.toIntOrNull() }
        for (i in 0 until maxOf(have.size, want.size)) {
            val left = have.getOrElse(i) { 0 }
            val right = want.getOrElse(i) { 0 }
            if (left != right) return left < right
        }
        return false
    }

    /**
     * Refreshes the bundled extractor from yt-dlp's official STABLE release feed
     * when it is older than [minStableVersion]. Runs at most once per validated
     * release, never blocks the UI and never fails the call: when the network is
     * unavailable the bundled engine simply keeps running.
     */
    suspend fun refreshIfStale(): Boolean = withContext(Dispatchers.IO) {
        ensureInitialized()
        if (!ready || !isStale(prefVersion())) return@withContext false
        val key = "stable_$minStableVersion"
        if (prefs.getBoolean(key, false) || refreshAttempts >= 3) return@withContext false
        refreshAttempts++
        val updated = try {
            YoutubeDL.updateYoutubeDL(context, YoutubeDL.UpdateChannel.STABLE)
            true
        } catch (t: Throwable) {
            false
        }
        if (updated) prefs.edit().putBoolean(key, true).apply()
        updated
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
            val first = extractOnce(url)
            // A stale extractor set is the usual reason every link fails at once.
            // Refresh it from the official feed and give the same link a second try.
            if (first is Outcome.Failure && refreshIfStale()) {
                extractOnce(url)
            } else {
                first
            }
        }

    private fun isPlaylistUrl(url: HttpUrl): Boolean {
        val u = url.toString().lowercase()
        val host = url.host.lowercase()
        return u.contains("list=") ||
            host.contains("youtube") && (u.contains("/playlist") || u.contains("/feed/") || u.contains("/@")) && u.contains("list=") ||
            u.contains("/playlist") ||
            u.contains("/sets/") && host.contains("soundcloud")
    }

    private suspend fun extractOnce(url: HttpUrl): Outcome<MediaInfo> {
        try {
            val playlistMode = isPlaylistUrl(url)
            if (playlistMode) {
                val request = YoutubeDLRequest(url.toString())
                    .addOption("--flat-playlist")
                    .addOption("--yes-playlist")
                    .addOption("--dump-single-json")
                    .addOption("--skip-download")
                val response = YoutubeDL.getInstance().execute(request)
                val body = response.out.lineSequence().lastOrNull { it.trim().startsWith("{") } ?: response.out
                val root = JSONObject(body)
                val entriesArr = root.optJSONArray("entries")
                val entries = buildList {
                    if (entriesArr != null) {
                        for (i in 0 until entriesArr.length().coerceAtMost(200)) {
                            val e = entriesArr.optJSONObject(i) ?: continue
                            val id = e.optString("id").takeIf { it.isNotBlank() }
                            val entryUrl = e.optString("url").takeIf { it.startsWith("http") }
                                ?: e.optString("webpage_url").takeIf { it.startsWith("http") }
                                ?: id?.let { "https://www.youtube.com/watch?v=$it" }
                                ?: continue
                            add(
                                PlaylistEntry(
                                    url = entryUrl,
                                    title = e.optString("title").ifBlank { "Item ${i + 1}" },
                                    thumbnailUrl = e.optString("thumbnail").takeIf { it.isNotBlank() },
                                    durationMs = e.optLong("duration").takeIf { it > 0 }?.times(1000L),
                                    index = i + 1,
                                )
                            )
                        }
                    }
                }
                val title = root.optString("title").ifBlank { context.getString(R.string.untitled) }
                val thumb = root.optString("thumbnail").takeIf { it.isNotBlank() }
                val formatsOrPlaceholder = listOf(
                    MediaFormat(
                        id = "best",
                        label = "Best available",
                        mimeType = "video/mp4",
                        directUrl = url.toString(),
                        hasVideo = true,
                        hasAudio = true,
                    )
                )
                return Outcome.Success(
                    MediaInfo(
                        platformId = platformId,
                        title = title,
                        sourceUrl = url.toString(),
                        thumbnailUrl = thumb,
                        durationMs = null,
                        formats = formatsOrPlaceholder,
                        status = SupportStatus.EXPERIMENTAL,
                        limitation = "Playlist detected; can download all items.",
                        uploader = root.optString("uploader").takeIf { it.isNotBlank() },
                        extractor = root.optString("extractor").takeIf { it.isNotBlank() },
                        playlistEntries = entries.ifEmpty { listOf(PlaylistEntry(url = url.toString(), title = title)) },
                    )
                )
            }

            val request = YoutubeDLRequest(url.toString())
                .addOption("--no-playlist")
            val info = YoutubeDL.getInfo(request)
            val formats = info.formats.orEmpty().mapNotNull { f ->
                val id = f.formatId?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val direct = f.url?.takeIf { it.startsWith("http") } ?: return@mapNotNull null
                val ext = f.ext?.lowercase().orEmpty()
                val vcodec = f.vcodec?.takeUnless { it.isBlank() || it.equals("none", true) }
                val acodec = f.acodec?.takeUnless { it.isBlank() || it.equals("none", true) }
                val hasVideo = vcodec != null || f.height > 0
                val hasAudio = acodec != null
                val audioOnly = hasAudio && !hasVideo
                val bitrate = when {
                    f.tbr > 0 -> f.tbr
                    f.abr > 0 -> f.abr
                    f.asr > 0 -> f.asr
                    else -> 0
                }
                // A portrait clip is 1080x1350, not "1350p". Quality is named by
                // the short side, so the label is the source's real 1080p instead
                // of a number the app derived from the longest edge.
                val quality = when {
                    f.width > 0 && f.height > 0 -> minOf(f.width, f.height)
                    f.height > 0 -> f.height
                    else -> 0
                }
                MediaFormat(
                    id = id,
                    label = buildList {
                        if (quality > 0) add("${quality}p")
                        if (f.fps > 0) add("${f.fps}fps")
                        if (bitrate > 0) add("${bitrate}kbps")
                        if (ext.isNotBlank()) add(ext)
                    }.joinToString(" · ").ifBlank { id },
                    mimeType = ext.toMime(),
                    width = f.width.takeIf { it > 0 },
                    height = f.height.takeIf { it > 0 },
                    contentLength = f.fileSize.takeIf { it > 0 }
                        ?: f.fileSizeApproximate.takeIf { it > 0 },
                    directUrl = direct,
                    audioOnly = audioOnly,
                    fps = f.fps.takeIf { it > 0 },
                    bitrateKbps = bitrate.takeIf { it > 0 },
                    container = ext.ifBlank { null },
                    hasVideo = hasVideo,
                    hasAudio = hasAudio,
                )
            }
            val effectiveFormats = formats.ifEmpty { directFallback(info) }
            val playlistDetected = playlistMode || info.extractor?.contains("playlist", true) == true
            if (effectiveFormats.isEmpty() && !playlistDetected) {
                return Outcome.Failure(
                    AppError.Engine("no downloadable formats were returned for this link")
                )
            }
            val formatsOrPlaceholder = if (effectiveFormats.isEmpty() && playlistDetected) {
                listOf(
                    MediaFormat(
                        id = "best",
                        label = "Best available",
                        mimeType = "video/mp4",
                        directUrl = url.toString(),
                        hasVideo = true,
                        hasAudio = true,
                    )
                )
            } else effectiveFormats

            return Outcome.Success(
                MediaInfo(
                    platformId = platformId,
                    title = info.title?.takeIf { it.isNotBlank() }
                        ?: context.getString(R.string.untitled),
                    sourceUrl = url.toString(),
                    thumbnailUrl = info.thumbnail?.takeIf { it.isNotBlank() },
                    durationMs = info.duration?.takeIf { it > 0 }?.times(1000L),
                    formats = formatsOrPlaceholder,
                    status = SupportStatus.EXPERIMENTAL,
                    limitation = if (playlistDetected) "Playlist detected; can be downloaded as full playlist."
                    else "yt-dlp engine result; platform not individually verified.",
                    description = info.description?.takeIf { it.isNotBlank() },
                    uploader = info.uploader?.takeIf { it.isNotBlank() },
                    extractor = info.extractor?.takeIf { it.isNotBlank() }
                        ?: info.extractorKey?.takeIf { it.isNotBlank() },
                    playlistEntries = if (playlistDetected) listOf(PlaylistEntry(url = url.toString(), title = info.title ?: "Playlist")) else emptyList(),
                )
            )
        } catch (t: Throwable) {
            return Outcome.Failure(
                AppError.Engine(EngineErrorText.sanitize(t, fallback = "extraction failed"))
            )
        }
    }

    /** Version reported by the bundled extractor, or null when it never started. */
    suspend fun versionName(): String? = withContext(Dispatchers.IO) {
        ensureInitialized()
        if (!ready) return@withContext null
        engineVersion()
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
            val msg = when {
                t is java.net.SocketTimeoutException ||
                    t.cause is java.net.SocketTimeoutException ||
                    t.message?.contains("SocketTimeoutException", ignoreCase = true) == true ->
                    "تعذر الاتصال بخادم تحديث المحرك (GitHub). تحقق من الشبكة أو جرّب لاحقاً."
                t is java.net.UnknownHostException || t.cause is java.net.UnknownHostException ->
                    "تعذر الوصول إلى خادم تحديث المحرك. تحقق من الاتصال."
                else -> EngineErrorText.sanitize(t, "engine update failed")
            }
            Outcome.Failure(AppError.Engine(msg))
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
                label = ext.uppercase().ifBlank { "MEDIA" },
                mimeType = mime,
                directUrl = direct,
                audioOnly = mime.startsWith("audio/"),
                container = ext.ifBlank { null },
                hasVideo = mime.startsWith("video/"),
                hasAudio = mime.startsWith("audio/"),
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
        val VERSION = Regex("^\\d{4}\\.\\d{2}\\.\\d{2}(\\.\\d+)?$")
        const val RUNTIME_DIR = "youtubedl-android"
    }
}
