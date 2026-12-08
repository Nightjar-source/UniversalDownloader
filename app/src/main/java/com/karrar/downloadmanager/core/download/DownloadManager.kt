package com.karrar.downloadmanager.core.download

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.karrar.downloadmanager.R
import com.karrar.downloadmanager.core.database.DownloadRepository
import com.karrar.downloadmanager.core.database.LibraryRepository
import com.karrar.downloadmanager.core.model.AppError
import com.karrar.downloadmanager.core.model.AppErrorException
import com.karrar.downloadmanager.core.model.DownloadItem
import com.karrar.downloadmanager.core.model.DownloadState
import com.karrar.downloadmanager.core.model.LibraryItem
import com.karrar.downloadmanager.core.model.MediaFormat
import com.karrar.downloadmanager.core.model.MediaInfo
import com.karrar.downloadmanager.core.model.Outcome
import com.karrar.downloadmanager.core.network.NetworkMonitor
import com.karrar.downloadmanager.core.security.Redactor
import com.karrar.downloadmanager.core.storage.MediaDeletion
import com.karrar.downloadmanager.core.storage.SafeFileNames
import com.karrar.downloadmanager.feature.settings.SettingsRepository
import com.karrar.downloadmanager.platform.adapters.DirectMediaAdapter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Persistent, user-initiated download engine.
 * Progress and speed are measured from bytes actually read; never estimated or fabricated.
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
) {
    val items = repository.all
    private val active = mutableMapOf<Long, Job>()
    private val pauseSignals = mutableMapOf<Long, CompletableDeferred<Unit>>()
    private val _activeCount = MutableStateFlow(0)
    val activeCount: StateFlow<Int> = _activeCount.asStateFlow()

    private val maxBytes = 4L * 1024 * 1024 * 1024 // 4 GiB safety ceiling
    private val bufferSize = 64 * 1024

    init {
        scope.launch {
            repository.recoverInterrupted()
            items.first().forEach { item ->
                if (item.state == DownloadState.PAUSED && item.bytesDownloaded == 0L) {
                    // Preserve explicit user pause; nothing to reconcile.
                    return@forEach
                }
            }
        }
        scope.launch {
            activeCount.collect { count ->
                if (count > 0) {
                    // A background start restriction must never crash the UI; the
                    // transfer itself continues and the in-app list still updates.
                    runCatching { DownloadService.start(context) }
                    DownloadService.updateSummary(context, count)
                } else {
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
        if (info.status == com.karrar.downloadmanager.core.model.SupportStatus.UNAVAILABLE ||
            info.status == com.karrar.downloadmanager.core.model.SupportStatus.DISABLED
        ) return Outcome.Failure(AppError.PlatformUnavailable)

        val mime = format.mimeType.ifEmpty { "application/octet-stream" }
        val kind = DirectMediaAdapter.mediaKind(mime)
        val title = SafeFileNames.withExtension(info.title + outputTitleSuffix.orEmpty(), mime)
        val itemSourceUrl = if (kind == com.karrar.downloadmanager.core.model.MediaKind.IMAGE) {
            format.directUrl
        } else {
            format.sourceUrl?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
                ?: info.sourceUrl
        }
        val persistedFormatId = if (kind == com.karrar.downloadmanager.core.model.MediaKind.IMAGE) {
            "direct"
        } else {
            format.id
        }

        val duplicate = repository.findDuplicate(itemSourceUrl, persistedFormatId)
        if (duplicate != null && duplicate.state != DownloadState.FAILED &&
            duplicate.state != DownloadState.CANCELLED
        ) return Outcome.Failure(AppError.Duplicate)

        val item = DownloadItem(
            sourceUrl = itemSourceUrl,
            directUrl = format.directUrl,
            title = title,
            formatId = persistedFormatId,
            mimeType = mime,
            kind = kind,
            state = DownloadState.QUEUED,
            totalBytes = format.contentLength,
            thumbnailUrl = info.thumbnailUrl,
            requestHeaders = format.headers,
            needsAudioMerge = format.hasVideo && !format.hasAudio,
        )
        val id = repository.insert(item)
        launch(id)
        return Outcome.Success(item.copy(id = id))
    }

    /** Enqueue every item in a mixed/multi-media post without sacrificing alternate formats of one item. */
    suspend fun enqueueAll(info: MediaInfo, formats: List<MediaFormat>): Outcome<List<DownloadItem>> {
        val selected = formats
            .filter { it.directUrl.isNotBlank() }
            .distinctBy { it.directUrl.ifBlank { it.id } + "|" + it.mimeType }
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
            Outcome.Failure(lastFailure ?: AppError.Duplicate)
        } else {
            Outcome.Success(added)
        }
    }

    fun pause(id: Long) {
        if (!active.containsKey(id)) return
        pauseSignals.getOrPut(id) { CompletableDeferred() }
        scope.launch {
            val current = repository.get(id)
            DownloadService.notifyPaused(
                context = context,
                downloadId = id,
                fileName = current?.title,
                bytesDownloaded = current?.bytesDownloaded ?: 0L,
                totalBytes = current?.totalBytes,
            )
        }
        mediaExtractionEngine?.let { engine ->
            scope.launch { runCatching { engine.cancel(id.toString()) } }
        }
    }

    fun resume(id: Long) {
        pauseSignals.remove(id)?.complete(Unit)
        scope.launch {
            val current = repository.get(id)
            if (current != null) {
                DownloadService.updateProgress(
                    context = context,
                    downloadId = current.id,
                    fileName = current.title,
                    bytesDownloaded = current.bytesDownloaded,
                    totalBytes = current.totalBytes,
                    speedBps = current.speedBps,
                    etaSeconds = current.etaSeconds,
                )
            }
        }
    }

    fun cancel(id: Long) {
        active[id]?.cancel(CancellationException("cancelled by user"))
        pauseSignals.remove(id)?.complete(Unit)
        DownloadService.cancelProgress(context, id)
        mediaExtractionEngine?.let { engine ->
            scope.launch { runCatching { engine.cancel(id.toString()) } }
        }
    }

    fun dismiss(id: Long) {
        DownloadService.cancelProgress(context, id)
    }

    fun pauseAll() {
        active.keys.toList().forEach(::pause)
    }

    fun resumeAll() {
        (active.keys + pauseSignals.keys).toList().forEach(::resume)
    }

    fun cancelAll() {
        (active.keys + pauseSignals.keys).toList().forEach(::cancel)
    }

    fun dismissAll() {
        DownloadService.cancelAllNotifications(context)
    }

    fun retry(id: Long) {
        scope.launch {
            val item = repository.get(id) ?: return@launch
            DownloadService.resetProgress(id)
            val updated = item.copy(state = DownloadState.QUEUED, error = null, attempts = 0)
            repository.update(updated)
            launch(id)
        }
    }

    fun delete(id: Long, onPermissionRequired: (android.content.IntentSender) -> Unit = {}) {
        cancel(id)
        scope.launch {
            val item = repository.get(id) ?: return@launch
            when (val result = MediaDeletion.delete(context, item.filePath)) {
                com.karrar.downloadmanager.core.storage.DeletionResult.Deleted,
                com.karrar.downloadmanager.core.storage.DeletionResult.AlreadyGone -> repository.delete(id)
                is com.karrar.downloadmanager.core.storage.DeletionResult.PermissionRequired ->
                    onPermissionRequired(result.intentSender)
                is com.karrar.downloadmanager.core.storage.DeletionResult.Failed -> Unit
            }
            tempFile(id).delete()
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
                _activeCount.value = active.size
            }
        }
        active[id] = job
        _activeCount.value = active.size
    }

    private suspend fun runDownload(id: Long) {
        var item = repository.get(id) ?: return
        val net = network.status.first()
        if (!net.online) return fail(item, AppError.Network, retryable = true)
        if (settings.settings.first().wifiOnly && !net.onWifi) {
            return fail(item, AppError.WifiRequired, retryable = true)
        }

        var startFrom = 0L
        var attempts = item.attempts
        while (true) {
            item = repository.get(id) ?: return
            val signal = pauseSignals[id]
            if (signal != null) {
                repository.update(item.copy(state = DownloadState.PAUSED, updatedAt = now()))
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
                transfer(item, startFrom) { bytes ->
                    val current = repository.get(id) ?: return@transfer
                    repository.update(current.copy(bytesDownloaded = bytes, updatedAt = now()))
                }
                return
            } catch (e: PauseSignal) {
                startFrom = e.bytesRead
                repository.update(
                    repository.get(id)?.copy(
                        state = DownloadState.PAUSED,
                        bytesDownloaded = e.bytesRead,
                        updatedAt = now()
                    ) ?: return
                )
                pauseSignals[id]?.await()
                continue
            } catch (e: CancellationException) {
                tempFile(id).delete()
                repository.update(
                    repository.get(id)?.copy(
                        state = DownloadState.CANCELLED,
                        error = AppError.Interrupted,
                        updatedAt = now()
                    ) ?: return
                )
                DownloadService.cancelProgress(context, id)
                return
            } catch (e: Exception) {
                attempts += 1
                val error = when (e) {
                    is AppErrorException -> e.error
                    is java.net.SocketTimeoutException -> AppError.Timeout
                    is IOException -> AppError.Network
                    else -> AppError.FileError
                }
                if (attempts <= 3) {
                    repository.update(
                        repository.get(id)?.copy(attempts = attempts, updatedAt = now()) ?: return
                    )
                    delay(1000L * (1L shl (attempts - 1)))
                    startFrom = repository.get(id)?.bytesDownloaded ?: 0L
                    continue
                }
                return fail(item.copy(attempts = attempts), error, retryable = false)
            }
        }
    }

    private suspend fun transfer(
        item: DownloadItem,
        startFrom: Long,
        onProgress: suspend (Long) -> Unit,
    ) {
        val engine = mediaExtractionEngine
        if (engine != null && shouldUseEngine(item)) {
            transferWithEngine(engine, item, onProgress)
            return
        }

        val builder = Request.Builder()
            .url(item.directUrl)
            .header("Accept", "*/*")
            .header("User-Agent", USER_AGENT)
            // Public CDNs commonly require the page as referer; it is the URL the
            // user already supplied, never a credential or a cookie.
            .header("Referer", item.sourceUrl)
        item.requestHeaders.forEach { (name, value) -> builder.header(name, value) }
        if (startFrom > 0) builder.header("Range", "bytes=$startFrom-")
        client.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful && response.code != 206) {
                throw AppErrorException(AppError.Http(response.code))
            }
            val body = response.body ?: throw IOException("empty body")
            val rangeTotal = response.header("Content-Range")
                ?.substringAfterLast('/', "")
                ?.toLongOrNull()
            val declared = when {
                response.code == 206 && rangeTotal != null -> rangeTotal
                response.code == 206 -> startFrom + body.contentLength()
                else -> body.contentLength().takeIf { it >= 0 }
            }
            val append = response.code == 206 && startFrom > 0
            val expectedStart = if (append) startFrom else 0L

            val free = File(destDir().path).usableSpace
            if (declared != null && declared > free) throw AppErrorException(AppError.LowStorage)
            if (declared != null && declared > maxBytes) throw AppErrorException(AppError.Oversize)

            val temp = tempFile(item.id)
            if (!append && temp.exists()) temp.delete()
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

            val finalFile = File(destDir(), item.title)
            atomicMove(temp, finalFile)
            // Capture the size BEFORE exporting/deleting the app-private copy.
            val storedSize = finalFile.length()
            val exportedUri = exportToMediaStore(finalFile, finalFile.name, item.mimeType)
            val storedPath = exportedUri ?: finalFile.absolutePath
            if (exportedUri != null) runCatching { finalFile.delete() }
            library.add(
                LibraryItem(
                    title = item.title.substringBeforeLast('.', item.title),
                    filePath = storedPath,
                    mimeType = item.mimeType,
                    kind = item.kind,
                    sizeBytes = storedSize,
                    addedAt = now(),
                    sourceUrl = item.sourceUrl,
                    thumbnailUrl = item.thumbnailUrl,
                )
            )
            repository.update(
                repository.get(item.id)?.copy(
                    state = DownloadState.COMPLETED,
                    filePath = storedPath,
                    bytesDownloaded = storedSize,
                    speedBps = null,
                    etaSeconds = null,
                    updatedAt = now(),
                ) ?: item
            )
            DownloadService.notifyComplete(
                context,
                item.id,
                item.title,
                contentText = if (exportedUri == null) {
                    context.getString(R.string.download_location_app_private, item.title)
                } else null,
            )
        }
    }

    private fun shouldUseEngine(item: DownloadItem): Boolean {
        if (item.formatId == "direct" || item.formatId.startsWith("page-")) return false
        // Direct CDN media that needs its own request headers (e.g. Douyin) must
        // be fetched by OkHttp, not re-extracted from the page by yt-dlp. The
        // explicit MP3 extraction always uses yt-dlp + FFmpeg with headers.
        if (item.requestHeaders.isNotEmpty() && item.formatId != "extract_mp3") return false
        if (item.directUrl == item.sourceUrl) return false
        return item.sourceUrl.startsWith("http://", true) || item.sourceUrl.startsWith("https://", true)
    }

    private suspend fun transferWithEngine(
        engine: MediaExtractionEngine,
        item: DownloadItem,
        onProgress: suspend (Long) -> Unit,
    ) {
        repository.update(item.copy(state = DownloadState.DOWNLOADING, updatedAt = now()))
        val result = engine.download(
            DownloadRequest(
                id = item.id.toString(),
                url = item.sourceUrl,
                formatId = item.formatId,
                outputDir = destDir().absolutePath,
                audioOnly = item.kind == com.karrar.downloadmanager.core.model.MediaKind.AUDIO,
                needsAudioMerge = item.needsAudioMerge,
                requestHeaders = item.requestHeaders,
            ),
            onProgress = { progress ->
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
            },
        )

        when (result) {
            is DownloadResult.Success -> {
                val finalFile = File(result.path)
                val current = repository.get(item.id) ?: item
                // The engine may post-process to a different container (audio ->
                // mp3, merge -> mp4), so the stored MIME follows the real file.
                val mime = mimeForFile(finalFile.name) ?: current.mimeType
                // Capture the size BEFORE exporting/deleting the app-private copy.
                val storedSize = finalFile.length()
                val exportedUri = exportToMediaStore(finalFile, finalFile.name, mime)
                val storedPath = exportedUri ?: finalFile.absolutePath
                if (exportedUri != null) runCatching { finalFile.delete() }
                val completed = current.copy(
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
                        title = completed.title.substringBeforeLast('.', completed.title),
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
            }
            is DownloadResult.Failure -> throw AppErrorException(AppError.Engine(result.message))
            DownloadResult.Cancelled -> {
                if (pauseSignals[item.id] != null) throw PauseSignal(0L)
                throw CancellationException("cancelled")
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

    private suspend fun fail(item: DownloadItem, error: AppError, retryable: Boolean) {
        repository.update(
            item.copy(
                state = DownloadState.FAILED,
                error = error,
                updatedAt = now(),
                attempts = if (retryable) item.attempts else item.attempts,
            )
        )
        DownloadService.notifyFailed(context, item.id, item.title, null)
    }

    fun tempFile(id: Long): File = File(destDir(), ".$id.part")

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
            val output = uniquePublicFile(directory, displayName.ifBlank { "download" })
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

    private fun uniquePublicFile(directory: File, displayName: String): File {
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

    private class PauseSignal(val bytesRead: Long) : Exception()

    private companion object {
        /** Mobile Chrome UA: public CDNs reject the default OkHttp agent. */
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"
    }
}
