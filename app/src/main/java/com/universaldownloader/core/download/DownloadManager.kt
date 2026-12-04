package com.universaldownloader.core.download

import android.content.Context
import com.universaldownloader.core.database.DownloadRepository
import com.universaldownloader.core.database.LibraryRepository
import com.universaldownloader.core.model.AppError
import com.universaldownloader.core.model.AppErrorException
import com.universaldownloader.core.model.DownloadItem
import com.universaldownloader.core.model.DownloadState
import com.universaldownloader.core.model.LibraryItem
import com.universaldownloader.core.model.MediaFormat
import com.universaldownloader.core.model.MediaInfo
import com.universaldownloader.core.model.Outcome
import com.universaldownloader.core.network.NetworkMonitor
import com.universaldownloader.core.security.Redactor
import com.universaldownloader.core.storage.SafeFileNames
import com.universaldownloader.feature.settings.SettingsRepository
import com.universaldownloader.platform.adapters.DirectMediaAdapter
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
                if (count > 0) DownloadService.start(context) else DownloadService.stop(context)
            }
        }
    }

    suspend fun enqueue(info: MediaInfo, format: MediaFormat): Outcome<DownloadItem> {
        if (info.status == com.universaldownloader.core.model.SupportStatus.UNAVAILABLE ||
            info.status == com.universaldownloader.core.model.SupportStatus.DISABLED
        ) return Outcome.Failure(AppError.PlatformUnavailable)

        val duplicate = repository.findDuplicate(info.sourceUrl, format.id)
        if (duplicate != null && duplicate.state != DownloadState.FAILED &&
            duplicate.state != DownloadState.CANCELLED
        ) return Outcome.Failure(AppError.Duplicate)

        val mime = format.mimeType.ifEmpty { "application/octet-stream" }
        val kind = DirectMediaAdapter.mediaKind(mime)
        val title = SafeFileNames.withExtension(info.title, mime)
        val item = DownloadItem(
            sourceUrl = info.sourceUrl,
            directUrl = format.directUrl,
            title = title,
            formatId = format.id,
            mimeType = mime,
            kind = kind,
            state = DownloadState.QUEUED,
            totalBytes = format.contentLength,
        )
        val id = repository.insert(item)
        launch(id)
        return Outcome.Success(item.copy(id = id))
    }

    fun pause(id: Long) {
        if (!active.containsKey(id)) return
        pauseSignals.getOrPut(id) { CompletableDeferred() }
    }

    fun resume(id: Long) {
        pauseSignals.remove(id)?.complete(Unit)
    }

    fun cancel(id: Long) {
        active[id]?.cancel(CancellationException("cancelled by user"))
        pauseSignals.remove(id)?.complete(Unit)
    }

    fun retry(id: Long) {
        scope.launch {
            val item = repository.get(id) ?: return@launch
            val updated = item.copy(state = DownloadState.QUEUED, error = null, attempts = 0)
            repository.update(updated)
            launch(id)
        }
    }

    fun delete(id: Long) {
        cancel(id)
        scope.launch {
            val item = repository.get(id) ?: return@launch
            item.filePath?.let { File(it).delete() }
            tempFile(id).delete()
            repository.delete(id)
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
        val builder = Request.Builder()
            .url(item.directUrl)
            .header("Accept", "*/*")
            // Public CDNs commonly require the page as referer; it is the URL the
            // user already supplied, never a credential or a cookie.
            .header("Referer", item.sourceUrl)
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
            library.add(
                LibraryItem(
                    title = item.title.substringBeforeLast('.', item.title),
                    filePath = finalFile.absolutePath,
                    mimeType = item.mimeType,
                    kind = item.kind,
                    sizeBytes = finalFile.length(),
                    addedAt = now(),
                    sourceUrl = item.sourceUrl,
                )
            )
            repository.update(
                repository.get(item.id)?.copy(
                    state = DownloadState.COMPLETED,
                    filePath = finalFile.absolutePath,
                    bytesDownloaded = finalFile.length(),
                    speedBps = null,
                    etaSeconds = null,
                    updatedAt = now(),
                ) ?: item
            )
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

    private suspend fun fail(item: DownloadItem, error: AppError, retryable: Boolean) {
        repository.update(
            item.copy(
                state = DownloadState.FAILED,
                error = error,
                updatedAt = now(),
                attempts = if (retryable) item.attempts else item.attempts,
            )
        )
    }

    fun tempFile(id: Long): File = File(destDir(), ".$id.part")

    fun destDir(): File = context.getExternalFilesDir("Downloads")?.apply { mkdirs() }
        ?: File(context.filesDir, "Downloads").apply { mkdirs() }

    fun sharePath(path: String): String = Redactor.redact(path)

    private fun now() = System.currentTimeMillis()

    private class PauseSignal(val bytesRead: Long) : Exception()
}
