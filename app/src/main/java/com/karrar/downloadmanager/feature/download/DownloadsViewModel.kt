package com.karrar.downloadmanager.feature.download

import androidx.lifecycle.ViewModel
import com.karrar.downloadmanager.core.download.DownloadManager
import com.karrar.downloadmanager.core.model.DownloadItem
import kotlinx.coroutines.CoroutineScope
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

    fun pause(id: Long) = manager.pause(id)
    fun resume(id: Long) = manager.resume(id)
    fun cancel(id: Long) = manager.cancel(id)
    fun stop(id: Long) = manager.cancel(id)
    fun dismiss(id: Long) = manager.dismiss(id)
    fun retry(id: Long) = manager.retry(id)
    fun delete(id: Long) = manager.delete(id)
    fun pauseAll() = manager.pauseAll()
    fun resumeAll() = manager.resumeAll()
    fun stopAll() = manager.cancelAll()
    fun dismissAll() = manager.dismissAll()
}
