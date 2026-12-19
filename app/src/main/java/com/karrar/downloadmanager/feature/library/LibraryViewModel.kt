package com.karrar.downloadmanager.feature.library

import android.content.Context
import android.content.IntentSender
import androidx.lifecycle.ViewModel
import com.karrar.downloadmanager.R
import com.karrar.downloadmanager.core.database.LibraryRepository
import com.karrar.downloadmanager.core.model.LibraryItem
import com.karrar.downloadmanager.core.model.MediaKind
import com.karrar.downloadmanager.core.storage.DeletionResult
import com.karrar.downloadmanager.core.storage.MediaDeletion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LibraryViewModel(
    private val repository: LibraryRepository,
    private val scope: CoroutineScope,
    private val appContext: Context,
) : ViewModel() {
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _filter = MutableStateFlow<MediaKind?>(null)
    val filter: StateFlow<MediaKind?> = _filter.asStateFlow()

    private val _selectedIds = MutableStateFlow<Set<Long>>(emptySet())
    val selectedIds: StateFlow<Set<Long>> = _selectedIds.asStateFlow()

    private val _deletionPermissionRequest = MutableStateFlow<DeletionPermissionRequest?>(null)
    val deletionPermissionRequest: StateFlow<DeletionPermissionRequest?> = _deletionPermissionRequest.asStateFlow()

    private val _deletionMessage = MutableStateFlow<Int?>(null)
    val deletionMessage: StateFlow<Int?> = _deletionMessage.asStateFlow()

    val all: StateFlow<List<LibraryItem>> = repository.all.stateIn(
        scope, SharingStarted.WhileSubscribed(5_000), emptyList()
    )

    val items: StateFlow<List<LibraryItem>> = combine(all, _query, _filter) { list, q, kind ->
        list.filter { item ->
            val exists = !isLocalMissing(item.filePath)
            exists && (kind == null || item.kind == kind) &&
                (q.isBlank() || item.title.contains(q, ignoreCase = true))
        }
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        scope.launch {
            all.collect { list ->
                val missing = list.filter { isLocalMissing(it.filePath) }
                if (missing.isNotEmpty()) {
                    missing.forEach { repository.delete(it.id) }
                }
            }
        }
    }

    private fun isLocalMissing(path: String): Boolean {
        if (path.isBlank()) return false
        val local = when {
            path.startsWith("file:") -> path.removePrefix("file:")
            path.startsWith("/") -> path
            else -> return false
        }
        return !java.io.File(local).exists()
    }

    fun onQuery(value: String) { _query.value = value }
    fun onFilter(kind: MediaKind?) { _filter.value = kind }

    fun toggleSelection(id: Long) {
        _selectedIds.value = if (id in _selectedIds.value) _selectedIds.value - id else _selectedIds.value + id
    }

    fun clearSelection() { _selectedIds.value = emptySet() }

    /** Remove from app library only; keep the physical file. */
    fun deleteFromApp(item: LibraryItem) = remove(listOf(item), deleteFile = false)

    /** Remove from app library and delete the physical file / MediaStore row. */
    fun deleteFromPhone(item: LibraryItem) = remove(listOf(item), deleteFile = true)

    /** Backwards-compatible app-only delete. UI uses explicit confirmation. */
    fun delete(item: LibraryItem) = deleteFromApp(item)

    fun deleteSelectedFromApp() = removeSelected(deleteFile = false)
    fun deleteSelectedFromPhone() = removeSelected(deleteFile = true)

    /** Backwards-compatible bulk app-only delete. UI uses explicit confirmation. */
    fun deleteSelected() = deleteSelectedFromApp()

    fun retryAfterDeletionPermission() {
        val request = _deletionPermissionRequest.value ?: return
        _deletionPermissionRequest.value = null
        remove(request.retryItems, deleteFile = true, clearSelection = false)
    }

    fun cancelDeletionPermission() {
        _deletionPermissionRequest.value = null
        _deletionMessage.value = R.string.library_delete_failed
    }

    fun clearDeletionMessage() { _deletionMessage.value = null }

    private fun removeSelected(deleteFile: Boolean) {
        val ids = _selectedIds.value
        scope.launch {
            val toDelete = all.value.filter { it.id in ids }
            removeNow(toDelete, deleteFile, clearSelection = true)
        }
    }

    private fun remove(items: List<LibraryItem>, deleteFile: Boolean, clearSelection: Boolean = true) {
        scope.launch { removeNow(items, deleteFile, clearSelection) }
    }

    private suspend fun removeNow(items: List<LibraryItem>, deleteFile: Boolean, clearSelection: Boolean) {
        val permissionItems = mutableListOf<LibraryItem>()
        val failedItems = mutableListOf<LibraryItem>()
        var permissionIntentSender: IntentSender? = null

        items.forEach { item ->
            if (!deleteFile) {
                repository.delete(item.id)
                return@forEach
            }

            when (val result = MediaDeletion.delete(appContext, item.filePath)) {
                DeletionResult.Deleted,
                DeletionResult.AlreadyGone -> repository.delete(item.id)
                is DeletionResult.PermissionRequired -> {
                    permissionIntentSender = result.intentSender
                    permissionItems += item
                }
                is DeletionResult.Failed -> failedItems += item
            }
        }

        val intentSender = permissionIntentSender
        if (intentSender != null && permissionItems.isNotEmpty()) {
            _deletionPermissionRequest.value = DeletionPermissionRequest(
                intentSender = intentSender,
                retryItems = permissionItems.toList(),
            )
        }

        if (failedItems.isNotEmpty()) {
            _deletionMessage.value = R.string.library_delete_failed
        }

        if (clearSelection) {
            _selectedIds.value = if (failedItems.isEmpty() && permissionItems.isEmpty()) {
                emptySet()
            } else {
                (failedItems + permissionItems).mapTo(mutableSetOf()) { it.id }
            }
        }
    }
}

data class DeletionPermissionRequest(
    val intentSender: IntentSender,
    val retryItems: List<LibraryItem>,
)
