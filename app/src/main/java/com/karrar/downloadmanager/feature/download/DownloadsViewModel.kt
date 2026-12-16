package com.karrar.downloadmanager.feature.download

import androidx.lifecycle.ViewModel
import com.karrar.downloadmanager.R
import com.karrar.downloadmanager.core.download.DownloadManager
import com.karrar.downloadmanager.core.download.LinkAnalyzer
import com.karrar.downloadmanager.core.model.DownloadItem
import com.karrar.downloadmanager.core.model.MediaFormat
import com.karrar.downloadmanager.core.model.MediaInfo
import com.karrar.downloadmanager.core.model.Outcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class DownloadsViewModel(
    private val manager: DownloadManager,
    private val analyzer: LinkAnalyzer,
    private val scope: CoroutineScope,
    private val sniffer: com.karrar.downloadmanager.core.download.WebViewMediaSniffer? = null,
) : ViewModel() {
    val items: StateFlow<List<DownloadItem>> = manager.items.stateIn(
        scope, SharingStarted.WhileSubscribed(5_000), emptyList()
    )

    /** One-shot confirmation shown as a toast (resource id). */
    private val _message = MutableStateFlow<Int?>(null)
    val message: StateFlow<Int?> = _message

    /** Source being re-analysed for a quality change, and its result. */
    private val _redownloadLoading = MutableStateFlow(false)
    val redownloadLoading: StateFlow<Boolean> = _redownloadLoading

    private val _redownloadMedia = MutableStateFlow<MediaInfo?>(null)
    val redownloadMedia: StateFlow<MediaInfo?> = _redownloadMedia

    /** Monotonic guard so a stale analysis result is ignored. */
    private var analysisToken = 0

    fun pause(id: Long) = manager.pause(id)
    fun resume(id: Long) = manager.resume(id)
    fun cancel(id: Long) = manager.cancel(id)
    fun retry(id: Long) = manager.retry(id)

    /**
     * Both actions only forget the entry inside the app. The downloaded file
     * stays on the device (Downloads/KarrarTubeDownload, gallery, studio).
     */
    fun dismiss(id: Long) {
        manager.delete(id)
        _message.value = R.string.removed_from_app_file_kept
    }

    fun delete(id: Long) {
        manager.delete(id)
        _message.value = R.string.removed_from_app_file_kept
    }

    /**
     * Re-reads the saved source URL and opens the same format picker as home, so
     * the user can pick another quality without searching for the link again.
     * Only the source link is used; nothing is queued until a format is tapped.
     *
     * A request token guards the three states (loading / formats ready / error):
     * a late result from an older tap can never overwrite the current one, and
     * the previous error is cleared before a new attempt so the picker and the
     * "could not fetch formats" notice can never appear together.
     */
    fun changeFormat(item: DownloadItem) {
        if (item.sourceUrl.isBlank()) {
            _message.value = R.string.no_source_link
            return
        }
        val token = ++analysisToken
        _message.value = null
        _redownloadMedia.value = null
        _redownloadLoading.value = true
        scope.launch {
            try {
                val direct = analyzer.analyze(item.sourceUrl)
                val directGrouped = (direct as? Outcome.Success)?.value
                    ?.let { com.karrar.downloadmanager.core.model.FormatClassifier.group(it.formats) }
                val directPlayable = directGrouped != null &&
                    (directGrouped.videos.isNotEmpty() || directGrouped.audios.isNotEmpty())
                val result = if (direct is Outcome.Success && directPlayable) {
                    direct
                } else {
                    val sniffed = runCatching {
                        sniffer?.sniff(item.sourceUrl)
                    }.getOrNull()
                    if (sniffed != null) Outcome.Success(sniffed) else direct
                }
                when (result) {
                    is Outcome.Success -> if (token == analysisToken) {
                        _redownloadMedia.value = result.value
                        _message.value = null
                    }
                    is Outcome.Failure -> if (token == analysisToken) {
                        _message.value = R.string.analysis_failed
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (token == analysisToken) _message.value = R.string.analysis_failed
            } finally {
                if (token == analysisToken) _redownloadLoading.value = false
            }
        }
    }

    fun download(format: MediaFormat) {
        val info = _redownloadMedia.value ?: return
        scope.launch {
            when (val result = manager.enqueue(info, format)) {
                is Outcome.Success -> {
                    _message.value = R.string.download_added
                    _redownloadMedia.value = null
                }
                is Outcome.Failure -> _message.value = R.string.analysis_failed
            }
        }
    }

    fun downloadAll(formats: List<MediaFormat>) {
        val info = _redownloadMedia.value ?: return
        if (formats.isEmpty()) return
        scope.launch {
            when (val result = manager.enqueueAll(info, formats)) {
                is Outcome.Success -> {
                    _message.value = R.string.download_added
                    _redownloadMedia.value = null
                }
                is Outcome.Failure -> _message.value = R.string.analysis_failed
            }
        }
    }

    fun closeRedownload() {
        analysisToken++
        _redownloadMedia.value = null
        _redownloadLoading.value = false
    }

    fun clearMessage() { _message.value = null }

    fun pauseAll() = manager.pauseAll()
    fun resumeAll() = manager.resumeAll()
    fun stopAll() = manager.cancelAll()
    fun dismissAll() = manager.dismissAll()
}
