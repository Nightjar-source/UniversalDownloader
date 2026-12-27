package com.karrar.downloadmanager.feature.library

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import com.karrar.downloadmanager.core.designsystem.AppNoticeBar
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.karrar.downloadmanager.R
import com.karrar.downloadmanager.core.designsystem.FloatingTopBar
import com.karrar.downloadmanager.core.designsystem.BidiText
import com.karrar.downloadmanager.core.designsystem.LiquidMotion
import com.karrar.downloadmanager.core.designsystem.MediaDetailsDialog
import com.karrar.downloadmanager.core.designsystem.SourceActionsMenu
import com.karrar.downloadmanager.core.designsystem.centered
import com.karrar.downloadmanager.core.designsystem.formatBytes
import com.karrar.downloadmanager.core.designsystem.mediaTransitionKey
import com.karrar.downloadmanager.core.designsystem.sharedMediaElement
import com.karrar.downloadmanager.core.designsystem.listBottomInset
import com.karrar.downloadmanager.core.designsystem.listTopInset
import com.karrar.downloadmanager.core.model.LibraryItem
import com.karrar.downloadmanager.core.model.MediaKind

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    onOpen: (LibraryItem) -> Unit,
    onOpenBrowser: (String) -> Unit = {},
) {
    val items by viewModel.items.collectAsState()
    val query by viewModel.query.collectAsState()
    val filter by viewModel.filter.collectAsState()
    val selectedIds by viewModel.selectedIds.collectAsState()
    val deletionPermissionRequest by viewModel.deletionPermissionRequest.collectAsState()
    val deletionMessage by viewModel.deletionMessage.collectAsState()
    var pendingDelete by remember { mutableStateOf<PendingDelete?>(null) }
    var detailsItem by remember { mutableStateOf<LibraryItem?>(null) }
    val selectedName = stringResource(R.string.library_selected_count, selectedIds.size)
    val resources = LocalResources.current


    val deletionPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) viewModel.retryAfterDeletionPermission()
        else viewModel.cancelDeletionPermission()
    }

    LaunchedEffect(deletionPermissionRequest) {
        val request = deletionPermissionRequest ?: return@LaunchedEffect
        deletionPermissionLauncher.launch(
            IntentSenderRequest.Builder(request.intentSender).build(),
        )
    }

    LaunchedEffect(deletionMessage) {
        val message = deletionMessage ?: return@LaunchedEffect
        com.karrar.downloadmanager.core.designsystem.AppNotices.show(resources.getString(message))
        viewModel.clearDeletionMessage()
    }

    val gridState = rememberLazyGridState()
    val topInset = listTopInset()
    // Real measured header height keeps the first cards clear of the search
    // field and chips; before it measures, the static inset is the floor.
    var headerHeightPx by remember { mutableStateOf(0) }
    var headerHidden by remember { mutableStateOf(false) }
    LaunchedEffect(gridState) {
        // Hide search/chips on a downward swipe so the grid is edge-to-edge;
        // bring them back on any upward swipe, even from mid-list. The header
        // slides over the grid instead of resizing it, so toggling never jumps.
        var lastIndex = 0
        var lastOffset = 0
        snapshotFlow {
            gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset
        }.collect { (index, offset) ->
            val delta = when {
                index > lastIndex -> 1
                index < lastIndex -> -1
                else -> offset - lastOffset
            }
            if (delta > 4) headerHidden = true
            else if (delta < -4) headerHidden = false
            lastIndex = index
            lastOffset = offset
        }
    }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val headerShiftPx by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (headerHidden && query.isBlank() && selectedIds.isEmpty()) with(density) { 220.dp.toPx() } else 0f,
        animationSpec = spring(dampingRatio = 0.92f, stiffness = 420f),
        label = "libraryHeaderShift",
    )
    val headerHeight = with(density) { headerHeightPx.toDp() }
    val gridTopPadding = maxOf(topInset + 8.dp, headerHeight + 8.dp)
    val bottomInset = listBottomInset(withNavigationBar = true)
    val emptyText = when {
        query.isNotBlank() -> R.string.library_no_results
        filter == MediaKind.VIDEO -> R.string.library_empty_videos
        filter == MediaKind.AUDIO -> R.string.library_empty_audio
        filter == MediaKind.IMAGE -> R.string.library_empty_images
        else -> R.string.library_empty
    }

    Box(Modifier.fillMaxSize()) {
    Column(
        Modifier
            .fillMaxSize()
            .imePadding()
    ) {
        if (items.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(emptyText),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 32.dp, vertical = 24.dp),
                )
            }
        } else {
            // Adaptive collection: one column on a phone, two or more on a
            // tablet, unfolded foldable or landscape window. The grid itself is
            // edge-to-edge: only content padding keeps the first and last cards
            // clear of the floating chrome, so mid-scroll cards run underneath
            // the status bar and the bottom navigation bar.
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 340.dp),
                state = gridState,
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = gridTopPadding,
                    bottom = bottomInset,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(items, key = { it.id }) { item ->
                    val isSelected = item.id in selectedIds
                    val cardShape = MaterialTheme.shapes.largeIncreased
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem(
                                fadeInSpec = spring(dampingRatio = 0.9f, stiffness = 380f),
                                fadeOutSpec = spring(dampingRatio = 0.92f, stiffness = 480f),
                                placementSpec = spring(dampingRatio = 0.9f, stiffness = 420f),
                            )
                            // Clip first so the ripple, pressed and focus states
                            // take the card's own corners instead of a rectangle.
                            .clip(cardShape)
                            .combinedClickable(
                                onClick = {
                                    if (selectedIds.isNotEmpty()) viewModel.toggleSelection(item.id)
                                    else onOpen(item)
                                },
                                onLongClick = { viewModel.toggleSelection(item.id) },
                            ),
                        shape = cardShape,
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                        ),
                        border = if (isSelected) {
                            BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                        } else {
                            null
                        },
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (selectedIds.isNotEmpty() || isSelected) {
                                Checkbox(checked = isSelected, onCheckedChange = { viewModel.toggleSelection(item.id) })
                            }
                            val thumb = when {
                                item.kind == com.karrar.downloadmanager.core.model.MediaKind.IMAGE && item.filePath.isNotBlank() -> item.filePath
                                !item.thumbnailUrl.isNullOrBlank() -> item.thumbnailUrl
                                else -> null
                            }
                            val thumbModifier = Modifier
                                .sharedMediaElement(mediaTransitionKey(item.id))
                                .size(56.dp)
                                .clip(RoundedCornerShape(12.dp))
                            if (!thumb.isNullOrBlank()) {
                                AsyncImage(
                                    model = if (thumb.startsWith("/")) java.io.File(thumb) else thumb,
                                    contentDescription = null,
                                    modifier = thumbModifier,
                                    contentScale = ContentScale.Crop,
                                )
                            } else if (item.kind == com.karrar.downloadmanager.core.model.MediaKind.VIDEO &&
                                item.filePath.isNotBlank() && item.filePath.startsWith("/")
                            ) {
                                com.karrar.downloadmanager.core.designsystem.VideoFirstFrame(
                                    path = item.filePath,
                                    modifier = thumbModifier,
                                )
                            }
                            val hasVisual = !thumb.isNullOrBlank() || (
                                item.kind == com.karrar.downloadmanager.core.model.MediaKind.VIDEO &&
                                    item.filePath.startsWith("/")
                                )
                            Column(Modifier.weight(1f).padding(start = if (selectedIds.isNotEmpty() || hasVisual) 8.dp else 0.dp)) {
                                BidiText(
                                    text = item.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "${stringResource(kindLabel(item.kind))} · ${com.karrar.downloadmanager.core.designsystem.ltrIsolate(formatBytes(item.sizeBytes))}",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            if (selectedIds.isEmpty()) {
                                SourceActionsMenu(
                                    sourceUrl = item.sourceUrl,
                                    title = item.title,
                                    filePath = item.filePath,
                                    onOpenInBrowser = onOpenBrowser,
                                    onDetails = { detailsItem = item },
                                    onRemoveFromApp = {
                                        pendingDelete = PendingDelete(item = item, name = item.title)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    Column(
        Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .graphicsLayer { translationY = -headerShiftPx }
            .zIndex(1f)
            .onSizeChanged { headerHeightPx = it.height }
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.94f))
            .padding(start = 16.dp, end = 16.dp, top = topInset, bottom = 8.dp),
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
                        TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = { viewModel.clearSelection() }) {
                            Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.cancel))
                        }
                        Button(shapes = androidx.compose.material3.ButtonDefaults.shapes(),
                            onClick = { pendingDelete = PendingDelete(item = null, name = selectedName) },
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.delete))
                        }
                    }
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = viewModel::onQuery,
                label = { Text(stringResource(R.string.search)) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = MaterialTheme.shapes.large,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = filter == null,
                    onClick = { viewModel.onFilter(null) },
                    label = { Text(stringResource(R.string.all)) },
                    leadingIcon = { Icon(Icons.Filled.Apps, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    shapes = FilterChipDefaults.shapes(),
                )
                kindChip(MediaKind.VIDEO, R.string.video, Icons.Filled.Movie, filter, viewModel)
                kindChip(MediaKind.AUDIO, R.string.audio, Icons.Filled.MusicNote, filter, viewModel)
                kindChip(MediaKind.IMAGE, R.string.image, Icons.Filled.Image, filter, viewModel)
            }
    }
    FloatingTopBar(
        title = stringResource(R.string.library_title),
        modifier = Modifier.align(Alignment.TopCenter),
    )
    }

    val details = detailsItem
    if (details != null) {
        MediaDetailsDialog(
            title = details.title,
            sourceUrl = details.sourceUrl,
            filePath = details.filePath,
            addedAt = details.addedAt,
            sizeBytes = details.sizeBytes,
            mimeType = details.mimeType,
            onDismiss = { detailsItem = null },
        )
    }

    val pending = pendingDelete
    if (pending != null) {
        val closeDialog = { pendingDelete = null }
        val applyDeleteFromApp = {
            val item = pending.item
            if (item == null) viewModel.deleteSelectedFromApp()
            else viewModel.deleteFromApp(item)
            closeDialog()
        }
        val applyDeleteFromPhone = {
            val item = pending.item
            if (item == null) viewModel.deleteSelectedFromPhone()
            else viewModel.deleteFromPhone(item)
            closeDialog()
        }
        AlertDialog(
            onDismissRequest = closeDialog,
            icon = { Icon(Icons.Filled.Delete, contentDescription = null) },
            title = {
                Text(
                    text = stringResource(R.string.library_delete_confirm_title),
                    style = MaterialTheme.typography.headlineSmall.centered(),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = stringResource(R.string.library_delete_confirm_text, pending.name),
                        style = MaterialTheme.typography.bodyMedium.centered(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = stringResource(R.string.library_delete_phone_warning),
                        style = MaterialTheme.typography.bodySmall.centered(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(shapes = androidx.compose.material3.ButtonDefaults.shapes(), 
                        onClick = applyDeleteFromApp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.library_delete_from_app))
                    }
                    Button(shapes = androidx.compose.material3.ButtonDefaults.shapes(), 
                        onClick = applyDeleteFromPhone,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        ),
                    ) {
                        Icon(Icons.Filled.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.library_delete_from_phone))
                    }
                }
            },
            confirmButton = {},
            shape = MaterialTheme.shapes.extraLarge,
        )
    }
}

private data class PendingDelete(
    val item: LibraryItem?,
    val name: String,
)

@Composable
private fun kindChip(
    kind: MediaKind,
    label: Int,
    icon: ImageVector,
    current: MediaKind?,
    viewModel: LibraryViewModel,
) {
    FilterChip(
        selected = current == kind,
        onClick = { viewModel.onFilter(if (current == kind) null else kind) },
        label = { Text(stringResource(label)) },
        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) },
        shapes = FilterChipDefaults.shapes(),
    )
}

@Composable
private fun kindLabel(kind: MediaKind): Int = when (kind) {
    MediaKind.VIDEO -> R.string.video
    MediaKind.AUDIO -> R.string.audio
    MediaKind.IMAGE -> R.string.image
    MediaKind.OTHER -> R.string.unknown
}

