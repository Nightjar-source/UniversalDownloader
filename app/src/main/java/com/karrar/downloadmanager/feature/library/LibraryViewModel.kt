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

class LibraryViewModel(
    repository: LibraryRepository,
    scope: CoroutineScope,
) : ViewModel() {
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _filter = MutableStateFlow<MediaKind?>(null)
    val filter: StateFlow<MediaKind?> = _filter.asStateFlow()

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
}
