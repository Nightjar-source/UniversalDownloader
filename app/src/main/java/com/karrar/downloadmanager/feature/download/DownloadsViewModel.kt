package com.karrar.downloadmanager.feature.download

import android.content.IntentSender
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

    private val _deletionPermissionRequest = MutableStateFlow<DownloadsDeletionPermission?>(null)
    val deletionPermissionRequest: StateFlow<DownloadsDeletionPermission?> = _deletionPermissionRequest

    private val _deletionMessage = MutableStateFlow<Int?>(null)
    val deletionMessage: StateFlow<Int?> = _deletionMessage

    fun pause(id: Long) = manager.pause(id)
    fun resume(id: Long) = manager.resume(id)
    fun cancel(id: Long) = manager.cancel(id)
    fun stop(id: Long) = manager.cancel(id)
    fun dismiss(id: Long) = manager.dismiss(id)
    fun retry(id: Long) = manager.retry(id)
    fun delete(id: Long) = manager.delete(id) { intentSender ->
        _deletionPermissionRequest.value = DownloadsDeletionPermission(intentSender, id)
    }

    /** Called when the user approved the system delete dialog. */
    fun retryAfterDeletionPermission() {
        val request = _deletionPermissionRequest.value ?: return
        _deletionPermissionRequest.value = null
        manager.delete(request.id) { intentSender ->
            // A second approval round would loop forever; surface a failure instead.
            _deletionMessage.value = R.string.delete_failed
        }
    }

    fun cancelDeletionPermission() {
        _deletionPermissionRequest.value = null
        _deletionMessage.value = R.string.delete_failed
    }

    fun clearDeletionMessage() { _deletionMessage.value = null }

    fun pauseAll() = manager.pauseAll()
    fun resumeAll() = manager.resumeAll()
    fun stopAll() = manager.cancelAll()
    fun dismissAll() = manager.dismissAll()
}

data class DownloadsDeletionPermission(
    val intentSender: IntentSender,
    val id: Long,
)
