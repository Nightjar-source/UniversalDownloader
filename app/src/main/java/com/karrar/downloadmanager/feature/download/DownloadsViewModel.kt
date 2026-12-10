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

    fun pause(id: Long) = manager.pause(id)
    fun resume(id: Long) = manager.resume(id)
    fun cancel(id: Long) = manager.cancel(id)
    fun stop(id: Long) = manager.cancel(id)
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
     */
    fun changeFormat(item: DownloadItem) {
        if (item.sourceUrl.isBlank()) {
            _message.value = R.string.no_source_link
            return
        }
        scope.launch {
            _redownloadLoading.value = true
            try {
                when (val result = analyzer.analyze(item.sourceUrl)) {
                    is Outcome.Success -> _redownloadMedia.value = result.value
                    is Outcome.Failure -> _message.value = R.string.analysis_failed
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _message.value = R.string.analysis_failed
            } finally {
                _redownloadLoading.value = false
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
        _redownloadMedia.value = null
    }

    fun clearMessage() { _message.value = null }

    fun pauseAll() = manager.pauseAll()
    fun resumeAll() = manager.resumeAll()
    fun stopAll() = manager.cancelAll()
    fun dismissAll() = manager.dismissAll()
}
