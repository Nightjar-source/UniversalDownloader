package com.karrar.downloadmanager.feature.download

import androidx.lifecycle.ViewModel
import com.karrar.downloadmanager.R
import com.karrar.downloadmanager.core.download.DownloadManager
import com.karrar.downloadmanager.core.model.DownloadItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

class DownloadsViewModel(
    private val manager: DownloadManager,
    scope: CoroutineScope,
) : ViewModel() {
    val items: StateFlow<List<DownloadItem>> = manager.items.stateIn(
        scope, SharingStarted.WhileSubscribed(5_000), emptyList()
    )

    /** One-shot confirmation shown as a toast (resource id). */
    private val _deletionMessage = MutableStateFlow<Int?>(null)
    val deletionMessage: StateFlow<Int?> = _deletionMessage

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
        _deletionMessage.value = R.string.removed_from_app_file_kept
    }

    fun delete(id: Long) {
        manager.delete(id)
        _deletionMessage.value = R.string.removed_from_app_file_kept
    }

    fun clearDeletionMessage() { _deletionMessage.value = null }

    fun pauseAll() = manager.pauseAll()
    fun resumeAll() = manager.resumeAll()
    fun stopAll() = manager.cancelAll()
    fun dismissAll() = manager.dismissAll()
}
