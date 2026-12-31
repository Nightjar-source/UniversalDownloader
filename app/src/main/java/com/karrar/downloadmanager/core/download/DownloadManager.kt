package com.karrar.downloadmanager.core.download

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.CookieManager
import androidx.core.content.ContextCompat
import com.karrar.downloadmanager.R
import com.karrar.downloadmanager.core.database.DownloadRepository
import com.karrar.downloadmanager.core.database.LibraryRepository
import com.karrar.downloadmanager.core.model.AppError
import com.karrar.downloadmanager.core.model.AppErrorException
import com.karrar.downloadmanager.core.model.AppSettings
import com.karrar.downloadmanager.core.model.DownloadItem
import com.karrar.downloadmanager.core.model.DownloadState
import com.karrar.downloadmanager.core.model.LibraryItem
import com.karrar.downloadmanager.core.model.MediaFormat
import com.karrar.downloadmanager.core.model.MediaInfo
import com.karrar.downloadmanager.core.model.MediaKind
import com.karrar.downloadmanager.core.model.MediaText
import com.karrar.downloadmanager.core.model.mayRequireLogin
import com.karrar.downloadmanager.core.model.Outcome
import com.karrar.downloadmanager.core.model.SupportStatus
import com.karrar.downloadmanager.core.network.NetworkMonitor
import com.karrar.downloadmanager.core.security.Redactor
import com.karrar.downloadmanager.core.storage.SafeFileNames
import com.karrar.downloadmanager.feature.settings.SettingsRepository
import com.karrar.downloadmanager.platform.adapters.DirectMediaAdapter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Collections

/**
 * Persistent, user-initiated download engine.
 *
 * This object is the single source of truth for transfer control: the Downloads
 * screen, the notification actions and the share overlay all call the same
 * [pause]/[resume]/[cancel]/[delete] functions. Progress and speed are measured
 * from bytes actually read; never estimated or fabricated.
 */
class DownloadManager(
    private val context: Context,
    private val repository: DownloadRepository,
    private val library: LibraryRepository,
    private val client: OkHttpClient,
    private val network: NetworkMonitor,
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
    /** Real extraction engine. The queue/persistence remains owned by this manager. */
    private val mediaExtractionEngine: MediaExtractionEngine? = null,
    /** Re-resolve a page once when a signed CDN link expired. */
    private val analyzer: LinkAnalyzer? = null,
) {
    val items = repository.all
    private val active = mutableMapOf<Long, Job>()
    private val pauseSignals = mutableMapOf<Long, CompletableDeferred<Unit>>()

    /** Live HTTP calls so pause/stop interrupts the socket instead of waiting for it. */
    private val httpCalls: MutableMap<Long, Call> =
        Collections.synchronizedMap(mutableMapOf<Long, Call>())

    /** Ids the user explicitly stopped; a failed/interrupted transfer must not retry. */
    private val cancelRequested: MutableSet<Long> =
        Collections.synchronizedSet(mutableSetOf<Long>())

    private val _activeCount = MutableStateFlow(0)
    val activeCount: StateFlow<Int> = _activeCount.asStateFlow()

    private val maxBytes = 4L * 1024 * 1024 * 1024 // 4 GiB safety ceiling
    private val bufferSize = 64 * 1024

    init {
        scope.launch {
            // Work that was running when the process died cannot be resumed
            // silently: mark it FAILED so the user makes an explicit choice.
            repository.recoverInterrupted()
        }
        scope.launch {
            activeCount.collect { count ->
                if (count > 0) {
                    // A background start restriction must never crash the UI; the
                    // transfer itself continues and the in-app list still updates.
                    runCatching { DownloadService.start(context) }
                    DownloadService.updateSummary(context, count)
                } else {
                    DownloadService.cancelSummary(context)
                    DownloadService.stop(context)
                }
            }
        }
    }

    suspend fun enqueue(
        info: MediaInfo,
        format: MediaFormat,
        outputTitleSuffix: String? = null,
    ): Outcome<DownloadItem> {
        if (info.status == SupportStatus.UNAVAILABLE || info.status == SupportStatus.DISABLED) {
            return Outcome.Failure(AppError.PlatformUnavailable)
        }

        val mime = format.mimeType.ifEmpty { "application/octet-stream" }
        val kind = DirectMediaAdapter.mediaKind(mime)
        val title = SafeFileNames.withExtension(
            MediaText.decode(info.title) + outputTitleSuffix.orEmpty(),
            mime,
        )

        // The page the media belongs to is the only valid Referer. A direct image
        // URL used as its own referer is rejected by most CDNs with 403, which is
        // why image downloads inside posts used to fail.
        val pageUrl = format.sourceUrl?.takeIf { it.isHttpUrl() }
            ?: info.sourceUrl.takeIf { it.isHttpUrl() }
        val itemSourceUrl = pageUrl ?: format.directUrl

        val persistedFormatId = if (kind == MediaKind.IMAGE) "direct" else format.id
        // An image has no format id of its own, so its identity is its own URL.
        val duplicateKey = if (kind == MediaKind.IMAGE) format.directUrl else itemSourceUrl

        val duplicate = repository.findDuplicate(duplicateKey, persistedFormatId)
        if (duplicate != null && duplicate.state != DownloadState.FAILED &&
            duplicate.state != DownloadState.CANCELLED
        ) {
            // A completed record whose file was deleted by the user/device is not a
            // real duplicate: clear the stale row and allow a fresh download.
            val staleLocal = duplicate.filePath
            val missingFile = duplicate.state == DownloadState.COMPLETED &&
                (staleLocal.isNullOrBlank() || !java.io.File(staleLocal).exists())
            if (missingFile) {
                repository.delete(duplicate.id)
            } else {
                val dupLabel = format.label.substringBefore(" · ").trim().ifBlank {
                    format.container?.uppercase().orEmpty()
                }.ifBlank { null }
                return Outcome.Failure(AppError.Duplicate(dupLabel))
            }
        }

        // What may persist in Room: only public per-format request headers.
        // Session cookies are NOT stored. `Cookie`, `Authorization`,
        // `Proxy-Authorization` are filtered out here, in `HeaderCodec`, and
        // again at request time; session cookies are attached at request time
        // from CookieManager for the destination/source URLs only, and are
        // never written to disk. CDN-link validity comes from session
        // cookies, never from persisted credentials.
        val requestHeaders = sanitizedPersistedHeaders(format.headers)

        val item = DownloadItem(
            sourceUrl = itemSourceUrl,
            directUrl = format.directUrl,
            title = title,
            formatId = persistedFormatId,
            mimeType = mime,
            kind = kind,
            state = DownloadState.QUEUED,
            totalBytes = format.contentLength,
            thumbnailUrl = format.thumbnailUrl ?: info.thumbnailUrl,
            requestHeaders = requestHeaders,
            needsAudioMerge = format.hasVideo && !format.hasAudio,
            width = format.width,
            height = format.height,
        )
        val id = repository.insert(item)
        launch(id)
        return Outcome.Success(item.copy(id = id))
    }

    /** Enqueue every item in a mixed/multi-media post without sacrificing alternate formats of one item. */
    suspend fun enqueueAll(info: MediaInfo, formats: List<MediaFormat>): Outcome<List<DownloadItem>> {
        val selected = formats
            .filter { it.directUrl.isNotBlank() || it.sourceUrl?.isHttpUrl() == true }
            .distinctBy { (it.itemKey ?: it.directUrl.ifBlank { it.id }) + "|" + it.mimeType }
        if (selected.isEmpty()) return Outcome.Failure(AppError.Unknown)

        val added = mutableListOf<DownloadItem>()
        var lastFailure: AppError? = null
        val mixed = selected.size > 1
        selected.forEachIndexed { index, format ->
            val result = enqueue(
                info = info,
                format = format,
                outputTitleSuffix = if (mixed) " ${index + 1}" else null,
            )
            when (result) {
                is Outcome.Success -> added += result.value
                is Outcome.Failure -> lastFailure = result.error
            }
        }
        return if (added.isEmpty()) {
            Outcome.Failure(lastFailure ?: AppError.Duplicate())
        } else {
            Outcome.Success(added)
        }
    }

    /** Enqueue all playlist items (one click). */
    suspend fun enqueuePlaylist(
        info: MediaInfo,
        preferred: MediaFormat? = null,
    ): Outcome<List<DownloadItem>> {
        val entries = info.playlistEntries
        if (entries.isEmpty()) return Outcome.Failure(AppError.Unknown)
        val added = mutableListOf<DownloadItem>()
        var lastFailure: AppError? = null
        entries.forEachIndexed { idx, entry ->
            val source = entry.url.takeIf { it.isHttpUrl() } ?: return@forEachIndexed
            val title = entry.title.ifBlank { info.title }
            val format = (preferred ?: info.formats.firstOrNull() ?: MediaFormat(
                id = "best",
                label = "Best available",
                mimeType = "video/mp4",
                directUrl = source,
                hasVideo = true,
                hasAudio = true,
            )).copy(
                id = if ((preferred?.id ?: "best") == "best") "best" else (preferred?.id ?: "best"),
                directUrl = source,
                sourceUrl = source,
                thumbnailUrl = entry.thumbnailUrl ?: info.thumbnailUrl,
                itemKey = "playlist-${entry.index ?: (idx + 1)}",
            )
            val entryInfo = info.copy(
                title = title,
                sourceUrl = source,
                thumbnailUrl = entry.thumbnailUrl ?: info.thumbnailUrl,
                playlistEntries = emptyList(),
            )
            when (val result = enqueue(entryInfo, format, outputTitleSuffix = " ${(entry.index ?: (idx + 1))}")) {
                is Outcome.Success -> added += result.value
                is Outcome.Failure -> lastFailure = result.error
            }
        }
        return if (added.isEmpty()) Outcome.Failure(lastFailure ?: AppError.Unknown) else Outcome.Success(added)
    }

    /**
     * Pause: interrupt the socket / kill the yt-dlp process, keep the partial
     * file, mark the row PAUSED. The job stays alive waiting on the signal, and
     * [resume] either completes that signal or relaunches the job after process
     * death. This is why pause now always does something, even when the item is
     * not in the in-memory active map.
     */
    fun pause(id: Long) {
        if (pauseSignals.containsKey(id)) return
        pauseSignals[id] = CompletableDeferred()
        interrupt(id)
        scope.launch {
            val current = repository.get(id) ?: return@launch
            if (current.state == DownloadState.COMPLETED ||
                current.state == DownloadState.CANCELLED
            ) return@launch
            val paused = current.copy(
                state = DownloadState.PAUSED,
                speedBps = null,
                etaSeconds = null,
                updatedAt = now(),
            )
            repository.update(paused)
            DownloadService.notifyPaused(
                context = context,
                downloadId = paused.id,
                fileName = paused.title,
                bytesDownloaded = paused.bytesDownloaded,
                totalBytes = paused.totalBytes,
            )
        }
    }

    /** Resume from the retained partial file, or relaunch a job lost to process death. */
    fun resume(id: Long) {
        pauseSignals.remove(id)?.complete(Unit)
        scope.launch {
            val current = repository.get(id) ?: return@launch
            if (current.state == DownloadState.COMPLETED) return@launch
            if (!active.containsKey(id)) {
                cancelRequested.remove(id)
                repository.update(
                    current.copy(
                        state = DownloadState.QUEUED,
                        error = null,
                        attempts = 0,
                        speedBps = null,
                        etaSeconds = null,
                        updatedAt = now(),
                    )
                )
                launch(id)
            } else {
                DownloadService.updateProgress(
                    context = context,
                    downloadId = current.id,
                    fileName = current.title,
                    bytesDownloaded = current.bytesDownloaded,
                    totalBytes = current.totalBytes,
                    speedBps = null,
                    etaSeconds = null,
                )
            }
        }
    }

    /** Stop: interrupt, drop the partial file and mark the row CANCELLED. */
    fun cancel(id: Long) {
        cancelRequested += id
        pauseSignals.remove(id)?.complete(Unit)
        interrupt(id)
        DownloadService.cancelProgress(context, id)
        active[id]?.cancel(CancellationException("cancelled by user"))
        scope.launch {
            withContext(Dispatchers.IO) {
                tempFile(id).delete()
                workDir(id).deleteRecursively()
            }
            val current = repository.get(id) ?: return@launch
            if (current.state == DownloadState.COMPLETED) return@launch
            repository.update(
                current.copy(
                    state = DownloadState.CANCELLED,
                    error = AppError.Interrupted,
                    speedBps = null,
                    etaSeconds = null,
                    updatedAt = now(),
                )
            )
        }
    }

    /**
     * "Hide" and "delete" in this app mean: forget the entry here, never touch
     * the device. A file already exported to `Downloads/KarrarTubeDownload`
     * stays in the gallery, the studio and the file manager. Only app-private
     * partial data (`.part`/work dir) is dropped, and any in-flight work is
     * stopped first so nothing recreates it.
     */
    fun dismiss(id: Long) = removeFromApp(id)

    fun delete(id: Long) = removeFromApp(id)

    private fun removeFromApp(id: Long) {
        scope.launch {
            cancelRequested += id
            pauseSignals.remove(id)?.complete(Unit)
            interrupt(id)
            DownloadService.cancelProgress(context, id)

            val running = active[id]
            running?.cancel(CancellationException("removed from app"))
            if (running != null) withTimeoutOrNull(RESTART_WAIT_MS) { running.join() }
            cancelRequested.remove(id)
            active.remove(id)

            withContext(Dispatchers.IO) {
                // App-private temp data only; the exported media file is kept.
                tempFile(id).delete()
                workDir(id).deleteRecursively()
            }
            repository.delete(id)
        }
    }

    fun pauseAll() {
        active.keys.toList().forEach(::pause)
    }

    fun resumeAll() {
        scope.launch {
            val resumable = repository.all.first()
                .filter { it.state == DownloadState.PAUSED || it.state == DownloadState.QUEUED }
                .map { it.id }
            (active.keys + pauseSignals.keys + resumable).toSet().forEach(::resume)
        }
    }

    fun cancelAll() {
        scope.launch {
            val running = repository.all.first()
                .filter {
                    it.state == DownloadState.QUEUED ||
                        it.state == DownloadState.RESOLVING ||
                        it.state == DownloadState.DOWNLOADING ||
                        it.state == DownloadState.MERGING ||
                        it.state == DownloadState.PAUSED
                }
                .map { it.id }
            (active.keys + pauseSignals.keys + running).toSet().forEach(::cancel)
        }
    }

    fun dismissAll() {
        DownloadService.cancelAllNotifications(context)
    }

    fun retry(id: Long) {
        scope.launch {
            val item = repository.get(id) ?: return@launch
            cancelRequested.remove(id)
            DownloadService.resetProgress(id)
            repository.update(
                item.copy(
                    state = DownloadState.QUEUED,
                    error = null,
                    attempts = 0,
                    speedBps = null,
                    etaSeconds = null,
                    updatedAt = now(),
                )
            )
            val running = active[id]
            if (running != null) {
                running.cancel(CancellationException("retrying"))
                withTimeoutOrNull(RESTART_WAIT_MS) { running.join() }
            }
            launch(id)
        }
    }

    /** Interrupt whatever is running right now without losing the partial file. */
    private fun interrupt(id: Long) {
        httpCalls.remove(id)?.cancel()
        mediaExtractionEngine?.let { engine ->
            scope.launch { runCatching { engine.cancel(id.toString()) } }
        }
    }

    private fun launch(id: Long) {
        if (active.containsKey(id)) return
        val job = scope.launch {
            try {
                runDownload(id)
            } finally {
                active.remove(id)
                pauseSignals.remove(id)
                httpCalls.remove(id)
                cancelRequested.remove(id)
                _activeCount.value = active.size
            }
        }
        active[id] = job
        _activeCount.value = active.size
    }

    private suspend fun runDownload(id: Long) {
        var item = repository.get(id) ?: return
        if (item.state == DownloadState.COMPLETED || item.state == DownloadState.CANCELLED) return

        val net = network.status.first()
        if (!net.online) return fail(item, AppError.Network, retryable = true)
        if (settings.settings.first().wifiOnly && !net.onWifi) {
            return fail(item, AppError.WifiRequired, retryable = true)
        }

        var attempts = item.attempts
        var reResolvedOnce = false
        while (true) {
            item = repository.get(id) ?: return
            if (cancelRequested.remove(id)) return markCancelled(id)

            val signal = pauseSignals[id]
            if (signal != null) {
                markPaused(item)
                signal.await()
                continue
            }

            repository.update(item.copy(state = DownloadState.DOWNLOADING, updatedAt = now()))
            DownloadService.updateProgress(
                context = context,
                downloadId = item.id,
                fileName = item.title,
                bytesDownloaded = item.bytesDownloaded,
                totalBytes = item.totalBytes,
                speedBps = null,
                etaSeconds = null,
            )
            try {
                // Blocking socket/engine work must never run on the main thread:
                // a stalled transfer used to freeze the whole UI.
                withContext(Dispatchers.IO) {
                    transfer(
                        item,
                        onProgress = { bytes ->
                            val current = repository.get(id)
                            if (current != null) {
                                repository.update(current.copy(bytesDownloaded = bytes, updatedAt = now()))
                            }
                        },
                    )
                }
                return
            } catch (e: PauseSignal) {
                val current = repository.get(id) ?: item
                markPaused(
                    current.copy(
                        bytesDownloaded = maxOf(e.bytesRead, current.bytesDownloaded),
                    )
                )
                pauseSignals[id]?.await()
                continue
            } catch (e: CancellationException) {
                return markCancelled(id)
            } catch (e: Exception) {
                // A socket interrupted by pause/stop surfaces as IOException, but
                // it is not a failure: honour the user's intent first.
                if (pauseSignals[id] != null) {
                    markPaused(repository.get(id) ?: item)
                    pauseSignals[id]?.await()
                    continue
                }
                if (cancelRequested.remove(id)) return markCancelled(id)

                // A signed CDN link can expire or need refreshed cookies:
                // re-resolve the page ONCE for a real expired/forbidden
                // response, grab a fresh URL + public headers, drop partial
                // bytes, and try again. Never a loop, never a second re-resolve.
                if (!reResolvedOnce &&
                    e is AppErrorException &&
                    e.error is AppError.Http &&
                    e.error.code in RE_RESOLVE_CODES &&
                    canRefreshSignedUrl(item) &&
                    refreshSignedUrl(item)
                ) {
                    reResolvedOnce = true
                    continue
                }

                attempts += 1
                val error = when (e) {
                    is AppErrorException -> e.error
                    is java.net.SocketTimeoutException -> AppError.Timeout
                    is IOException -> AppError.Network
                    else -> AppError.FileError
                }
                if (attempts <= MAX_AUTO_RETRIES) {
                    repository.update(
                        repository.get(id)?.copy(attempts = attempts, updatedAt = now()) ?: return
                    )
                    delay(1000L * (1L shl (attempts - 1)))
                    continue
                }
                return fail(item.copy(attempts = attempts), error, retryable = false)
            }
        }
    }

    private fun canRefreshSignedUrl(item: DownloadItem): Boolean {
        if (analyzer == null) return false
        if (item.formatId == "direct" || item.formatId.startsWith("page-") ||
            item.formatId.startsWith("threads-") || item.formatId == "extract_mp3"
        ) return false
        if (item.sourceUrl == item.directUrl) return false
        return item.sourceUrl.isHttpUrl()
    }

    /**
     * One fast re-read of a Meta/Threads/Facebook post when its CDN link answers
     * 416 even from byte 0. Picks the live progressive MP4 closest to the
     * originally chosen resolution, so a 1080p failure can fall back to 720p
     * instead of leaving the user with a failed download.
     */
    private suspend fun refreshMetaDirectUrl(item: DownloadItem): DownloadItem? {
        val repoAnalyzer = analyzer ?: return null
        val source = item.sourceUrl
        val adapterId = when {
            source.contains("instagram.com", ignoreCase = true) ||
                source.contains("instagr.am", ignoreCase = true) -> "instagram"
            source.contains("threads.", ignoreCase = true) -> "threads"
            source.contains("facebook.com", ignoreCase = true) ||
                source.contains("fb.watch", ignoreCase = true) -> "facebook"
            else -> return null
        }
        val outcome = withTimeoutOrNull(8_000L) {
            runCatching { repoAnalyzer.analyzeWith(adapterId, source) }.getOrNull()
        } ?: return null
        val info = (outcome as? Outcome.Success)?.value ?: return null
        val targetHeight = item.height ?: 0
        val chosen = info.formats
            .filter {
                it.hasVideo && it.hasAudio && it.directUrl.isHttpUrl() &&
                    it.container.equals("mp4", ignoreCase = true) &&
                    it.directUrl != item.directUrl
            }
            .minByOrNull { candidate ->
                val height = candidate.height ?: 0
                when {
                    targetHeight <= 0 -> -height
                    height == targetHeight -> 0
                    height < targetHeight -> targetHeight - height + 1_000
                    else -> height - targetHeight + 3_000
                }
            } ?: return null
        val updated = item.copy(
            directUrl = chosen.directUrl,
            requestHeaders = sanitizedPersistedHeaders(chosen.headers),
            totalBytes = chosen.contentLength ?: item.totalBytes,
            width = chosen.width ?: item.width,
            height = chosen.height ?: item.height,
            updatedAt = now(),
        )
        repository.update(updated)
        withContext(Dispatchers.IO) { tempFile(item.id).delete() }
        return updated
    }

    private suspend fun refreshSignedUrl(item: DownloadItem): Boolean {
        val repoAnalyzer = analyzer ?: return false
        val result = runCatching { repoAnalyzer.analyze(item.sourceUrl) }.getOrNull() ?: return false
        val info = (result as? Outcome.Success)?.value ?: return false
        val format = info.formats.firstOrNull { it.id == item.formatId } ?: return false
        if (format.directUrl.isBlank()) return false
        if (format.directUrl == item.directUrl) return false
        val updated = item.copy(
            directUrl = format.directUrl,
            requestHeaders = sanitizedPersistedHeaders(format.headers),
            totalBytes = format.contentLength ?: item.totalBytes,
            updatedAt = now(),
        )
        repository.update(updated)
        // The partial bytes belong to the previous signed URL; resume would
        // append a different rendition. Start the refreshed file cleanly.
        withContext(Dispatchers.IO) { tempFile(item.id).delete() }
        return true
    }

    /** Live session cookie for [url], read from the in-app browser. Never persisted. */
    private fun sessionCookie(url: String?): String? {
        if (url.isNullOrBlank() || !url.isHttpUrl()) return null
        return runCatching { CookieManager.getInstance().getCookie(url) }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
    }

    /** What is safe to persist per download: public headers only. */
    private fun sanitizedPersistedHeaders(headers: Map<String, String>): Map<String, String> =
        headers.filterKeys { name -> name.lowercase(java.util.Locale.US) !in BLOCKED_PERSISTED_HEADERS }

    private suspend fun transfer(
        item: DownloadItem,
        onProgress: suspend (Long) -> Unit,
        allowResume: Boolean = true,
    ) {
        val appSettings = runCatching { settings.settings.first() }.getOrDefault(AppSettings())
        val engine = mediaExtractionEngine
        if (engine != null && shouldUseEngine(item, appSettings.aria2cEnabled)) {
            try {
                transferWithEngine(engine, item, appSettings, onProgress)
                return
            } catch (e: AppErrorException) {
                // The engine re-reads the page; Instagram and friends can refuse
                // it minutes after a successful analysis. A progressive, already
                // resolved URL is a real file, so fall back to it directly instead
                // of failing a download the user already started.
                if (item.needsAudioMerge || !item.directUrl.isHttpUrl()) throw e
                withContext(Dispatchers.IO) { workDir(item.id).deleteRecursively() }
            }
        }

        val temp = tempFile(item.id)
        // Resume from what is actually on disk, not from a lagging DB counter.
        // A signed CDN can reject a stale Range with HTTP 416; the 416 branch
        // below clears the partial file and retries once without Resume.
        val resumeFrom = if (allowResume) {
            withContext(Dispatchers.IO) { if (temp.isFile) temp.length() else 0L }
        } else {
            withContext(Dispatchers.IO) { if (temp.isFile) temp.delete() }
            0L
        }
        val builder = Request.Builder()
            .url(item.directUrl)
            .header("Accept", "*/*")
            .header("User-Agent", USER_AGENT)
        // Public CDNs commonly require the page as referer; it is the URL the
        // user already supplied, never a credential or a cookie. A direct media
        // link must never be used as its own referer: CDNs (Snapchat, images)
        // reject that with 403, so host identity headers take over instead.
        if (item.sourceUrl.isHttpUrl() && item.sourceUrl != item.directUrl) {
            builder.header("Referer", item.sourceUrl)
        }
        // Only public per-format headers were persisted; re-filter defensively
        // (older Room rows might contain a Cookie/Authorization value).
        sanitizedPersistedHeaders(item.requestHeaders).forEach { (name, value) -> builder.header(name, value) }
        // Session cookies are attached at request time only, fetched live for
        // the destination (then source); they are never read back from disk.
        if (builder.build().header("Cookie") == null) {
            val sessionCookie = sessionCookie(item.directUrl) ?: sessionCookie(item.sourceUrl)
            if (!sessionCookie.isNullOrBlank()) builder.header("Cookie", sessionCookie)
        }
        if (resumeFrom > 0L) builder.header("Range", "bytes=$resumeFrom-")

        val call = client.newCall(builder.build())
        httpCalls[item.id] = call
        try {
            call.execute().use { response ->
                if (response.code == 416) {
                    if (allowResume) {
                        // The CDN says the requested byte range is no longer
                        // satisfiable (expired signed URL / wrong partial). Retry
                        // once from byte 0 instead of failing the download.
                        withContext(Dispatchers.IO) { temp.delete() }
                        transfer(item, onProgress, allowResume = false)
                        return
                    }
                    // Even byte 0 was rejected: the signed Meta CDN link expired
                    // between analysis and download. Re-read the public post once
                    // with the fast HTML adapter for a fresh progressive URL.
                    val refreshed = refreshMetaDirectUrl(item)
                    if (refreshed != null) {
                        transfer(refreshed, onProgress, allowResume = false)
                        return
                    }
                }
                if (!response.isSuccessful && response.code != 206) {
                    throw AppErrorException(AppError.Http(response.code))
                }
                val body = response.body ?: throw IOException("empty body")
                val responseType = response.header("Content-Type")
                    ?.substringBefore(';')?.trim()?.lowercase().orEmpty()
                if (responseType.startsWith("text/") || responseType.contains("html")) {
                    throw AppErrorException(
                        AppError.Engine(context.getString(R.string.error_server_page))
                    )
                }
                // CDNs often serve images from extension-less paths; the response
                // type is the only real evidence of what was downloaded.
                val finalMime = if (SafeFileNames.isAllowedMediaMime(responseType) &&
                    !SafeFileNames.isAllowedMediaMime(item.mimeType)
                ) responseType else item.mimeType

                val rangeTotal = response.header("Content-Range")
                    ?.substringAfterLast('/', "")
                    ?.toLongOrNull()
                val declared = when {
                    response.code == 206 && rangeTotal != null -> rangeTotal
                    response.code == 206 -> resumeFrom + body.contentLength()
                    else -> body.contentLength().takeIf { it >= 0 }
                }
                val append = response.code == 206 && resumeFrom > 0L
                val expectedStart = if (append) resumeFrom else 0L

                val free = File(destDir().path).usableSpace
                if (declared != null && declared > free) throw AppErrorException(AppError.LowStorage)
                if (declared != null && declared > maxBytes) throw AppErrorException(AppError.Oversize)

                if (!append && temp.isFile) temp.delete()
                val out = FileOutputStream(temp, append)
                var bytes = expectedStart
                var lastReport = 0L
                var smoothedSpeed = 0L
                var windowStart = System.currentTimeMillis()
                var windowBytes = 0L
                try {
                    body.byteStream().use { input ->
                        val buf = ByteArray(bufferSize)
                        while (true) {
                            if (pauseSignals[item.id] != null) throw PauseSignal(bytes)
                            val read = input.read(buf)
                            if (read == -1) break
                            if (bytes + read > maxBytes) throw AppErrorException(AppError.Oversize)
                            out.write(buf, 0, read)
                            bytes += read
                            windowBytes += read
                            val now = System.currentTimeMillis()
                            val elapsed = now - windowStart
                            if (elapsed >= 500L) {
                                smoothedSpeed = (windowBytes * 1000L) / elapsed
                                windowBytes = 0
                                windowStart = now
                            }
                            if (now - lastReport >= 400L || bytes == declared) {
                                lastReport = now
                                val current = repository.get(item.id) ?: break
                                val eta = if (smoothedSpeed > 0 && declared != null && declared > bytes) {
                                    (declared - bytes) / smoothedSpeed
                                } else null
                                repository.update(
                                    current.copy(
                                        bytesDownloaded = bytes,
                                        totalBytes = declared,
                                        speedBps = smoothedSpeed.takeIf { it > 0 },
                                        etaSeconds = eta,
                                        updatedAt = now,
                                    )
                                )
                                DownloadService.updateProgress(
                                    context = context,
                                    downloadId = item.id,
                                    fileName = item.title,
                                    bytesDownloaded = bytes,
                                    totalBytes = declared,
                                    speedBps = smoothedSpeed.takeIf { it > 0 },
                                    etaSeconds = eta,
                                )
                                onProgress(bytes)
                            }
                        }
                    }
                } finally {
                    out.flush()
                    out.close()
                }

                if (declared != null && bytes != declared) throw IOException("incomplete transfer")
                repository.update(
                    repository.get(item.id)?.copy(bytesDownloaded = bytes, totalBytes = declared) ?: item
                )

                val finalFile = withContext(Dispatchers.IO) {
                    uniqueFile(destDir(), item.title)
                }
                atomicMove(temp, finalFile)
                // Capture the size BEFORE exporting/deleting the app-private copy.
                val storedSize = finalFile.length()
                val exportedUri = exportToMediaStore(finalFile, finalFile.name, finalMime)
                val storedPath = exportedUri ?: finalFile.absolutePath
                if (exportedUri != null) runCatching { finalFile.delete() }
                library.add(
                    LibraryItem(
                        title = SafeFileNames.displayName(finalFile.name),
                        filePath = storedPath,
                        mimeType = finalMime,
                        kind = DirectMediaAdapter.mediaKind(finalMime),
                        sizeBytes = storedSize,
                        addedAt = now(),
                        sourceUrl = item.sourceUrl,
                        thumbnailUrl = item.thumbnailUrl,
                    )
                )
                repository.update(
                    repository.get(item.id)?.copy(
                        title = finalFile.name,
                        state = DownloadState.COMPLETED,
                        filePath = storedPath,
                        mimeType = finalMime,
                        kind = DirectMediaAdapter.mediaKind(finalMime),
                        bytesDownloaded = storedSize,
                        speedBps = null,
                        etaSeconds = null,
                        updatedAt = now(),
                    ) ?: item
                )
                DownloadService.notifyComplete(
                    context,
                    item.id,
                    finalFile.name,
                    contentText = if (exportedUri == null) {
                        context.getString(R.string.download_location_app_private, finalFile.name)
                    } else null,
                )
                DownloadCompletions.publish(item.id, SafeFileNames.displayName(finalFile.name))
            }
        } finally {
            httpCalls.remove(item.id)
        }
    }

    private fun shouldUseEngine(item: DownloadItem, aria2cEnabled: Boolean): Boolean {
        // Explicit conversions always go through yt-dlp + FFmpeg.
        if (item.formatId == "extract_mp3") return true
        if (item.formatId == "playlist-best") return true
        if (item.formatId == "custom-command") return true
        // Threads exposes a progressive MP4 that already resolved to a signed CDN
        // URL; re-running yt-dlp on the post URL would fail with "Unsupported URL".
        if (item.formatId.startsWith("threads-")) return false
        if (item.formatId.startsWith("http-")) return false

        // A progressive file already carries both tracks and its resolved URL is
        // the real file. Re-running yt-dlp on the post (Instagram/Threads/CDN)
        // re-extracts and often fails with HTTP 416 or "Unsupported URL".
        // Captured session headers travel with the item, so the direct request
        // stays valid without the engine and is much faster.
        if (!item.needsAudioMerge && item.directUrl.isHttpUrl()) return false
        if (item.directUrl == item.sourceUrl) return false
        return item.sourceUrl.isHttpUrl()
    }

    private suspend fun transferWithEngine(
        engine: MediaExtractionEngine,
        item: DownloadItem,
        appSettings: AppSettings,
        onProgress: suspend (Long) -> Unit,
    ) {
        repository.update(item.copy(state = DownloadState.DOWNLOADING, updatedAt = now()))
        val work = workDir(item.id)
        withContext(Dispatchers.IO) { work.mkdirs() }

        val isPlaylistJob = item.formatId == "playlist-best"
        val liveCookie = sessionCookie(item.directUrl) ?: sessionCookie(item.sourceUrl)
        val engineHeaders = sanitizedPersistedHeaders(item.requestHeaders).toMutableMap().apply {
            if (!liveCookie.isNullOrBlank() && keys.none { it.equals("Cookie", true) }) {
                put("Cookie", liveCookie)
            }
        }
        fun request(formatId: String, forceCombinedAudio: Boolean = false, noPlaylist: Boolean = !isPlaylistJob) =
            DownloadRequest(
                id = item.id.toString(),
                url = item.sourceUrl,
                formatId = if (formatId == "playlist-best") "best" else formatId,
                outputDir = work.absolutePath,
                audioOnly = item.kind == MediaKind.AUDIO,
                needsAudioMerge = item.needsAudioMerge,
                forceCombinedAudio = forceCombinedAudio,
                requestHeaders = engineHeaders,
                useAria2c = appSettings.aria2cEnabled,
                embedMetadata = appSettings.embedMetadata,
                embedThumbnail = appSettings.embedThumbnail,
                embedSubtitles = appSettings.embedSubtitles,
                subtitleLangs = appSettings.subtitleLangs,
                noPlaylist = noPlaylist,
            )

        var result = engine.download(
            request = request(item.formatId),
            onProgress = engineProgress(item, onProgress),
        )
        // MP3 conversion needs FFmpeg; when it fails, fall back to the original
        // best audio stream (usually m4a/webm) so the user still gets the audio.
        var mp3FellBackToStream = false
        if (result is DownloadResult.Failure && item.formatId == "extract_mp3") {
            withContext(Dispatchers.IO) { work.listFiles()?.forEach { it.delete() } }
            mp3FellBackToStream = true
            result = engine.download(
                request = request("bestaudio/best"),
                onProgress = engineProgress(item, onProgress),
            )
        }
        // Last resort: the engine fetched the raw audio stream, but its own MP3
        // conversion step failed. Convert locally with the bundled Smear
        // processor — which itself passes anything it cannot handle to the
        // bundled FFmpeg — so an explicit MP3 request still yields an MP3.
        val rawStream = (result as? DownloadResult.Success)?.takeIf { mp3FellBackToStream }
        if (rawStream != null &&
            appSettings.smearEngineEnabled &&
            SmearProcessor.isAvailable(context)
        ) {
            val rawAudio = File(rawStream.path)
            val converted = SmearProcessor.toMp3(context, rawAudio)
            if (converted != null && converted != rawAudio) {
                withContext(Dispatchers.IO) { runCatching { rawAudio.delete() } }
                result = DownloadResult.Success(rawStream.item, converted.absolutePath)
            }
        }
        // Some IG/FB/Threads formats need merge/ffmpeg and fail on devices without it.
        // Fall back to the best ready-to-play progressive format instead of failing hard.
        if (result is DownloadResult.Failure && item.formatId != "extract_mp3" && item.kind == MediaKind.VIDEO) {
            withContext(Dispatchers.IO) { work.listFiles()?.forEach { it.delete() } }
            result = engine.download(
                request = request("best[ext=mp4][acodec!=none][vcodec!=none]/best[acodec!=none][vcodec!=none]/best"),
                onProgress = engineProgress(item, onProgress),
            )
        }
        // If aria2c failed for an engine-capable source, retry once without it.
        if (result is DownloadResult.Failure && appSettings.aria2cEnabled) {
            withContext(Dispatchers.IO) { work.listFiles()?.forEach { it.delete() } }
            result = engine.download(
                request = request(item.formatId).copy(useAria2c = false),
                onProgress = engineProgress(item, onProgress),
            )
        }
        result = ensureAudioTrack(engine, item, work, result, appSettings, onProgress)

        when (result) {
            is DownloadResult.Success -> {
                val produced = File(result.path)
                val finalFile = try {
                    withContext(Dispatchers.IO) {
                        val ext = produced.extension.ifBlank {
                            android.webkit.MimeTypeMap.getSingleton()
                                .getExtensionFromMimeType(item.mimeType)
                                ?: "bin"
                        }
                        val preferred = when {
                            item.title.isNotBlank() && item.title != produced.nameWithoutExtension ->
                                SafeFileNames.withExtension(item.title, ext)
                            else -> SafeFileNames.sanitize(produced.name)
                        }
                        val target = uniqueFile(destDir(), preferred)
                        atomicMove(produced, target)
                        work.deleteRecursively()
                        target
                    }
                } catch (e: IOException) {
                    throw AppErrorException(AppError.FileError)
                }
                // The engine may post-process to a different container (audio ->
                // mp3, merge -> mp4), so the stored MIME follows the real file.
                val mime = mimeForFile(finalFile.name) ?: item.mimeType
                val current = repository.get(item.id) ?: item
                // Capture the size BEFORE exporting/deleting the app-private copy.
                val storedSize = finalFile.length()
                val exportedUri = exportToMediaStore(finalFile, finalFile.name, mime)
                val storedPath = exportedUri ?: finalFile.absolutePath
                if (exportedUri != null) runCatching { finalFile.delete() }
                val completed = current.copy(
                    title = finalFile.name,
                    state = DownloadState.COMPLETED,
                    filePath = storedPath,
                    mimeType = mime,
                    kind = DirectMediaAdapter.mediaKind(mime),
                    bytesDownloaded = storedSize,
                    totalBytes = storedSize,
                    speedBps = null,
                    etaSeconds = null,
                    updatedAt = now(),
                )
                library.add(
                    LibraryItem(
                        title = SafeFileNames.displayName(completed.title),
                        filePath = storedPath,
                        mimeType = completed.mimeType,
                        kind = completed.kind,
                        sizeBytes = storedSize,
                        addedAt = now(),
                        sourceUrl = completed.sourceUrl,
                        thumbnailUrl = completed.thumbnailUrl,
                    )
                )
                repository.update(completed)
                DownloadService.notifyComplete(
                    context,
                    completed.id,
                    completed.title,
                    contentText = if (exportedUri == null) {
                        context.getString(R.string.download_location_app_private, completed.title)
                    } else null,
                )
                DownloadCompletions.publish(completed.id, SafeFileNames.displayName(completed.title))
            }
            is DownloadResult.Failure -> throw AppErrorException(AppError.Engine(result.message))
            DownloadResult.Cancelled -> {
                if (pauseSignals[item.id] != null) throw PauseSignal(0L)
                throw CancellationException("cancelled")
            }
        }
    }

    /**
     * A completed video must really contain an audio track. If the first attempt
     * produced a silent file (video-only DASH or a failed merge), retry once with
     * a forced video+audio merge; if that is silent too, fail honestly instead of
     * declaring a mute file complete.
     */
    private suspend fun ensureAudioTrack(
        engine: MediaExtractionEngine,
        item: DownloadItem,
        work: File,
        result: DownloadResult,
        appSettings: AppSettings,
        onProgress: suspend (Long) -> Unit,
    ): DownloadResult {
        val success = result as? DownloadResult.Success ?: return result
        if (!expectsAudio(item)) return result
        val hasAudio = withContext(Dispatchers.IO) { AudioTrackProbe.hasAudioTrack(success.path) }
        if (hasAudio != false) return result

        withContext(Dispatchers.IO) { runCatching { File(success.path).delete() } }
        repository.update(item.copy(state = DownloadState.MERGING, updatedAt = now()))
        val retried = engine.download(
            request = DownloadRequest(
                id = item.id.toString(),
                url = item.sourceUrl,
                formatId = item.formatId,
                outputDir = work.absolutePath,
                audioOnly = false,
                needsAudioMerge = true,
                forceCombinedAudio = true,
                requestHeaders = sanitizedPersistedHeaders(item.requestHeaders),
                useAria2c = appSettings.aria2cEnabled,
                embedMetadata = appSettings.embedMetadata,
                embedThumbnail = appSettings.embedThumbnail,
                embedSubtitles = appSettings.embedSubtitles,
                subtitleLangs = appSettings.subtitleLangs,
            ),
            onProgress = engineProgress(item, onProgress),
        )
        val merged = retried as? DownloadResult.Success ?: return retried
        val mergedHasAudio = withContext(Dispatchers.IO) { AudioTrackProbe.hasAudioTrack(merged.path) }
        if (mergedHasAudio == false) {
            withContext(Dispatchers.IO) { runCatching { File(merged.path).delete() } }
            return DownloadResult.Failure(context.getString(R.string.audio_track_missing))
        }
        return merged
    }

    private fun expectsAudio(item: DownloadItem): Boolean =
        item.kind == MediaKind.VIDEO || item.needsAudioMerge

    private fun engineProgress(
        item: DownloadItem,
        onProgress: suspend (Long) -> Unit,
    ): (DownloadProgress) -> Unit = { progress ->
        scope.launch {
            val current = repository.get(item.id)
            val inactive = current != null &&
                (current.state == DownloadState.COMPLETED ||
                    current.state == DownloadState.FAILED ||
                    current.state == DownloadState.CANCELLED ||
                    current.state == DownloadState.PAUSED)
            if (current != null && !inactive) {
                repository.update(
                    current.copy(
                        bytesDownloaded = progress.bytesDownloaded,
                        totalBytes = progress.totalBytes,
                        speedBps = progress.speedBps,
                        etaSeconds = progress.etaSeconds,
                        updatedAt = now(),
                    )
                )
                DownloadService.updateProgress(
                    context = context,
                    downloadId = current.id,
                    fileName = current.title,
                    bytesDownloaded = progress.bytesDownloaded,
                    totalBytes = progress.totalBytes,
                    speedBps = progress.speedBps,
                    etaSeconds = progress.etaSeconds,
                )
                onProgress(progress.bytesDownloaded)
            }
        }
    }

    /**
     * Atomic same-filesystem rename where the platform allows it, with a
     * copy+delete fallback. minSdk 24 -> no java.nio.file.Files (API 26).
     */
    private fun atomicMove(source: File, target: File) {
        if (target.exists() && !target.delete() && target.exists()) {
            throw IOException("unable to replace target")
        }
        if (source.renameTo(target)) return
        // Fallback: copy to a sibling temp name then rename to keep it atomic.
        val sibling = File(target.parentFile, target.name + ".incoming")
        try {
            source.inputStream().use { input ->
                sibling.outputStream().use { output -> input.copyTo(output) }
            }
            if (!sibling.renameTo(target)) {
                source.copyTo(target, overwrite = true)
                sibling.delete()
            }
            source.delete()
        } catch (e: IOException) {
            sibling.delete()
            throw e
        }
    }

    private fun mimeForFile(name: String): String? = when (name.substringAfterLast('.', "").lowercase()) {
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
        else -> null
    }

    private suspend fun markPaused(item: DownloadItem): DownloadItem {
        val current = repository.get(item.id) ?: item
        val paused = current.copy(
            state = DownloadState.PAUSED,
            speedBps = null,
            etaSeconds = null,
            updatedAt = now(),
        )
        repository.update(paused)
        DownloadService.notifyPaused(
            context = context,
            downloadId = paused.id,
            fileName = paused.title,
            bytesDownloaded = paused.bytesDownloaded,
            totalBytes = paused.totalBytes,
        )
        return paused
    }

    private suspend fun markCancelled(id: Long) {
        val current = repository.get(id) ?: return
        if (current.state == DownloadState.COMPLETED ||
            current.state == DownloadState.CANCELLED
        ) {
            DownloadService.cancelProgress(context, id)
            return
        }
        repository.update(
            current.copy(
                state = DownloadState.CANCELLED,
                error = AppError.Interrupted,
                speedBps = null,
                etaSeconds = null,
                updatedAt = now(),
            )
        )
        DownloadService.cancelProgress(context, id)
        withContext(Dispatchers.IO) {
            tempFile(id).delete()
            workDir(id).deleteRecursively()
        }
    }

    private suspend fun fail(item: DownloadItem, error: AppError, retryable: Boolean) {
        repository.update(
            item.copy(
                state = DownloadState.FAILED,
                error = error,
                speedBps = null,
                etaSeconds = null,
                updatedAt = now(),
                attempts = if (retryable) item.attempts else item.attempts,
            )
        )
        DownloadService.notifyFailed(context, item.id, item.title, null)
        // The in-app notice bar is driven by this inbox; the system
        // notification alone is easy to miss while the app is foreground.
        com.karrar.downloadmanager.core.network.DownloadFailures.publish(
            sourceUrl = item.sourceUrl,
            loginRequired = error.mayRequireLogin(),
        )
    }

    fun tempFile(id: Long): File = File(destDir(), ".$id.part")

    /** Isolated working directory: keeps yt-dlp partials/fragments out of the library. */
    fun workDir(id: Long): File = File(destDir(), ".work-$id")

    private fun exportToMediaStore(source: File, displayName: String, mimeType: String): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return exportToPublicDownloadsLegacy(source, displayName, mimeType)
        }
        return try {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType.ifEmpty { "application/octet-stream" })
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/KarrarTubeDownload")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
            resolver.openOutputStream(uri)?.use { out ->
                source.inputStream().use { it.copyTo(out) }
            } ?: run { resolver.delete(uri, null, null); return null }
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            uri.toString()
        } catch (_: Exception) {
            null
        }
    }

    /** API 24-28 has no scoped `MediaStore.Downloads`; copy into visible shared Downloads when allowed. */
    private fun exportToPublicDownloadsLegacy(source: File, displayName: String, mimeType: String): String? {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_EXTERNAL_STORAGE,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return null

        var target: File? = null
        return try {
            val directory = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "KarrarTubeDownload",
            ).apply { mkdirs() }
            if (!directory.isDirectory) return null
            val output = uniqueFile(directory, displayName.ifBlank { "download" })
            target = output
            source.inputStream().use { input ->
                output.outputStream().use { outputStream -> input.copyTo(outputStream) }
            }
            MediaScannerConnection.scanFile(
                context,
                arrayOf(output.absolutePath),
                arrayOf(mimeType.ifBlank { "application/octet-stream" }),
                null,
            )
            output.absolutePath
        } catch (_: Exception) {
            target?.let { runCatching { it.delete() } }
            null
        }
    }

    private fun uniqueFile(directory: File, displayName: String): File {
        val first = File(directory, displayName)
        if (!first.exists()) return first
        val base = displayName.substringBeforeLast('.', displayName)
        val extension = displayName.substringAfterLast('.', "").takeIf { it.isNotBlank() }?.let { ".$it" }.orEmpty()
        var counter = 1
        while (true) {
            val candidate = File(directory, "$base ($counter)$extension")
            if (!candidate.exists()) return candidate
            counter += 1
        }
    }

    fun destDir(): File = context.getExternalFilesDir("Downloads")?.apply { mkdirs() }
        ?: File(context.filesDir, "Downloads").apply { mkdirs() }

    fun sharePath(path: String): String = Redactor.redact(path)

    private fun now() = System.currentTimeMillis()

    private fun String?.isHttpUrl(): Boolean =
        this != null && (startsWith("http://", true) || startsWith("https://", true))

    private class PauseSignal(val bytesRead: Long) : Exception()

    private companion object {
        /** Mobile Chrome UA: public CDNs reject the default OkHttp agent. */
        val USER_AGENT =
            com.karrar.downloadmanager.core.network.RequestIdentities.CHROME_ANDROID
        const val MAX_AUTO_RETRIES = 3
        const val RESTART_WAIT_MS = 4_000L

        val BLOCKED_PERSISTED_HEADERS = setOf(
            "cookie",
            "authorization",
            "proxy-authorization",
            "set-cookie",
        )

        /** HTTP responses that justify one re-resolve of a signed CDN link. */
        val RE_RESOLVE_CODES = setOf(401, 403, 410)
    }
}
