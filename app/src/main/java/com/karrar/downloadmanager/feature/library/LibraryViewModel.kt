package com.karrar.downloadmanager.feature.library

import android.content.Context
import androidx.lifecycle.ViewModel
import com.karrar.downloadmanager.core.database.LibraryRepository
import com.karrar.downloadmanager.core.model.LibraryItem
import com.karrar.downloadmanager.core.model.MediaKind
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

    val all: StateFlow<List<LibraryItem>> = repository.all.stateIn(
        scope, SharingStarted.WhileSubscribed(5_000), emptyList()
    )

    val items: StateFlow<List<LibraryItem>> = combine(all, _query, _filter) { list, q, kind ->
        list.filter { item ->
            (kind == null || item.kind == kind) &&
                (q.isBlank() || item.title.contains(q, ignoreCase = true))
        }
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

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

    /** Backwards-compatible app-only bulk delete. UI uses explicit confirmation. */
    fun deleteSelected() = deleteSelectedFromApp()

    private fun removeSelected(deleteFile: Boolean) {
        val ids = _selectedIds.value
        scope.launch {
            val toDelete = all.value.filter { it.id in ids }
            remove(toDelete, deleteFile, clearSelection = true)
        }
    }

    private fun remove(items: List<LibraryItem>, deleteFile: Boolean, clearSelection: Boolean = true) {
        scope.launch {
            items.forEach { item ->
                if (deleteFile) MediaDeletion.delete(appContext, item.filePath)
                repository.delete(item.id)
            }
            if (clearSelection) _selectedIds.value = emptySet()
        }
    }
}
