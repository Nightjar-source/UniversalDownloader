package com.karrar.downloadmanager.feature.library

import androidx.lifecycle.ViewModel
import com.karrar.downloadmanager.core.database.LibraryRepository
import com.karrar.downloadmanager.core.model.LibraryItem
import com.karrar.downloadmanager.core.model.MediaKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

class LibraryViewModel(
    private val repository: LibraryRepository,
    private val scope: CoroutineScope,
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

    fun delete(item: LibraryItem) {
        scope.launch {
            if (item.filePath.startsWith("/")) {
                runCatching { File(item.filePath).delete() }
            }
            repository.delete(item.id)
        }
    }

    fun deleteSelected() {
        scope.launch {
            val toDelete = all.value.filter { it.id in _selectedIds.value }
            toDelete.forEach { item ->
                if (item.filePath.startsWith("/")) {
                    runCatching { File(item.filePath).delete() }
                }
                repository.delete(item.id)
            }
            _selectedIds.value = emptySet()
        }
    }
}
