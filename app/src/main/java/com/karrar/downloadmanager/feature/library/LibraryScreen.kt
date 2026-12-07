package com.karrar.downloadmanager.feature.library

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.karrar.downloadmanager.R
import com.karrar.downloadmanager.core.designsystem.FloatingTopBar
import com.karrar.downloadmanager.core.designsystem.formatBytes
import com.karrar.downloadmanager.core.designsystem.listBottomInset
import com.karrar.downloadmanager.core.designsystem.listTopInset
import com.karrar.downloadmanager.core.model.LibraryItem
import com.karrar.downloadmanager.core.model.MediaKind

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(viewModel: LibraryViewModel, onOpen: (LibraryItem) -> Unit) {
    val items by viewModel.items.collectAsState()
    val query by viewModel.query.collectAsState()
    val filter by viewModel.filter.collectAsState()
    val selectedIds by viewModel.selectedIds.collectAsState()

    Box(Modifier.fillMaxSize()) {
    Column(
        Modifier
            .fillMaxSize()
            .imePadding()
            .padding(
                start = 16.dp,
                end = 16.dp,
                top = listTopInset() + 8.dp,
                bottom = listBottomInset(withNavigationBar = true),
            )
    ) {
        if (selectedIds.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    stringResource(R.string.library_selected_count, selectedIds.size),
                    style = MaterialTheme.typography.titleSmall,
                )
                Row {
                    TextButton(onClick = { viewModel.clearSelection() }) { Text(stringResource(R.string.cancel)) }
                    Button(onClick = { viewModel.deleteSelected() }) {
                        Icon(Icons.Filled.Delete, contentDescription = null)
                        Text(" ${stringResource(R.string.delete)}")
                    }
                }
            }
        }
        OutlinedTextField(
            value = query,
            onValueChange = viewModel::onQuery,
            label = { Text(stringResource(R.string.search)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = MaterialTheme.shapes.large,
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = filter == null,
                onClick = { viewModel.onFilter(null) },
                label = { Text(stringResource(R.string.all)) },
            )
            kindChip(MediaKind.VIDEO, R.string.video, filter, viewModel)
            kindChip(MediaKind.AUDIO, R.string.audio, filter, viewModel)
            kindChip(MediaKind.IMAGE, R.string.image, filter, viewModel)
        }

        if (items.isEmpty()) {
            Text(
                stringResource(R.string.library_empty),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(top = 24.dp),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(items, key = { it.id }) { item ->
                    val isSelected = item.id in selectedIds
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem()
                            .animateContentSize()
                            .combinedClickable(
                                onClick = {
                                    if (selectedIds.isNotEmpty()) viewModel.toggleSelection(item.id)
                                    else onOpen(item)
                                },
                                onLongClick = { viewModel.toggleSelection(item.id) },
                            ),
                        shape = MaterialTheme.shapes.largeIncreased,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (selectedIds.isNotEmpty() || isSelected) {
                                Checkbox(checked = isSelected, onCheckedChange = { viewModel.toggleSelection(item.id) })
                            }
                            val thumb = item.thumbnailUrl
                            if (!thumb.isNullOrBlank()) {
                                AsyncImage(
                                    model = thumb,
                                    contentDescription = null,
                                    modifier = Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)),
                                    contentScale = ContentScale.Crop,
                                )
                            }
                            Column(Modifier.weight(1f).padding(start = if (selectedIds.isNotEmpty() || !thumb.isNullOrBlank()) 8.dp else 0.dp)) {
                                Text(item.title, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${stringResource(kindLabel(item.kind))} · ${formatBytes(item.sizeBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            if (selectedIds.isEmpty()) {
                                IconButton(onClick = { viewModel.delete(item) }) {
                                    Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.delete))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    FloatingTopBar(
        title = stringResource(R.string.library_title),
        modifier = Modifier.align(Alignment.TopCenter),
    )
    }
}

@Composable
private fun kindChip(
    kind: MediaKind,
    label: Int,
    current: MediaKind?,
    viewModel: LibraryViewModel,
) {
    FilterChip(
        selected = current == kind,
        onClick = { viewModel.onFilter(if (current == kind) null else kind) },
        label = { Text(stringResource(label)) },
    )
}

@Composable
private fun kindLabel(kind: MediaKind): Int = when (kind) {
    MediaKind.VIDEO -> R.string.video
    MediaKind.AUDIO -> R.string.audio
    MediaKind.IMAGE -> R.string.image
    MediaKind.OTHER -> R.string.unknown
}
