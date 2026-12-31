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
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.draw.clipToBounds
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
import com.karrar.downloadmanager.core.designsystem.DissolvingBox
import com.karrar.downloadmanager.core.designsystem.FloatingTopBar
import com.karrar.downloadmanager.core.designsystem.MaterialGlassDefaults
import com.karrar.downloadmanager.core.designsystem.expressiveSelectionScale
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material3.Surface
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.launch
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
    val bottomInset = listBottomInset(withNavigationBar = true)
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    var dissolvingIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var bulkDissolving by remember { mutableStateOf(false) }
    LaunchedEffect(bulkDissolving) {
        if (bulkDissolving) {
            kotlinx.coroutines.delay(410L)
            bulkDissolving = false
            dissolvingIds = emptySet()
            viewModel.deleteSelectedFromApp()
        }
    }
    val controlsCollapsed by remember {
        derivedStateOf {
            gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 96
        }
    }
    val emptyText = when {
        query.isNotBlank() -> R.string.library_no_results
        filter == MediaKind.VIDEO -> R.string.library_empty_videos
        filter == MediaKind.AUDIO -> R.string.library_empty_audio
        filter == MediaKind.IMAGE -> R.string.library_empty_images
        else -> R.string.library_empty
    }

    Box(Modifier.fillMaxSize()) {
        // Content scrolls edge-to-edge underneath the detached floating top bar
        // and status strip. Search & category chips morph into compact pill icons
        // beside the title when scrolled down, and expand back smoothly at the top.
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 340.dp),
            state = gridState,
            modifier = Modifier
                .fillMaxSize()
                .imePadding(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = topInset + 4.dp,
                bottom = bottomInset,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "library-controls", span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(animationSpec = spring(dampingRatio = 0.92f, stiffness = 420f)),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (selectedIds.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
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
                                Button(
                                    shapes = androidx.compose.material3.ButtonDefaults.shapes(),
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
                            .horizontalScroll(rememberScrollState()),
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
                    Spacer(Modifier.size(2.dp))
                }
            }
            if (items.isEmpty()) {
                item(key = "library-empty", span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 56.dp, bottom = 24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(emptyText),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 32.dp),
                        )
                    }
                }
            }
            items(items, key = { it.id }) { item ->
                    val isSelected = item.id in selectedIds
                    val isDissolving = item.id in dissolvingIds
                    val cardShape = MaterialTheme.shapes.largeIncreased
                    DissolvingBox(
                        dissolving = isDissolving,
                        seed = item.id.toInt(),
                        onDissolved = {
                            if (!bulkDissolving) {
                                dissolvingIds = dissolvingIds - item.id
                                viewModel.deleteFromApp(item)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem(
                                fadeInSpec = spring(dampingRatio = 0.85f, stiffness = 360f),
                                fadeOutSpec = spring(dampingRatio = 0.92f, stiffness = 460f),
                                placementSpec = spring(dampingRatio = 0.88f, stiffness = 400f),
                            ),
                    ) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .expressiveSelectionScale(isSelected)
                            .clip(cardShape)
                            .combinedClickable(
                                onClick = {
                                    if (selectedIds.isNotEmpty()) viewModel.toggleSelection(item.id)
                                    else onOpen(item)
                                },
                                onLongClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    viewModel.toggleSelection(item.id)
                                },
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
        FloatingTopBar(
            title = stringResource(R.string.library_title),
            scrolled = controlsCollapsed,
            actions = {
                AnimatedVisibility(
                    visible = controlsCollapsed,
                    enter = expandHorizontally(
                        expandFrom = Alignment.End,
                        animationSpec = spring(dampingRatio = 0.80f, stiffness = 300f),
                    ) + fadeIn(
                        animationSpec = spring(stiffness = 340f),
                    ) + scaleIn(
                        initialScale = 0.78f,
                        animationSpec = spring(dampingRatio = 0.74f, stiffness = 320f),
                    ),
                    exit = shrinkHorizontally(
                        shrinkTowards = Alignment.End,
                        animationSpec = spring(dampingRatio = 0.86f, stiffness = 360f),
                    ) + fadeOut(
                        animationSpec = spring(stiffness = 420f),
                    ) + scaleOut(
                        targetScale = 0.78f,
                        animationSpec = spring(dampingRatio = 0.86f, stiffness = 360f),
                    ),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        com.karrar.downloadmanager.core.designsystem.ExpressiveCircleNavButton(
                            onClick = { scope.launch { gridState.animateScrollToItem(0) } },
                        ) {
                            Icon(
                                Icons.Filled.Search,
                                contentDescription = stringResource(R.string.search),
                                tint = if (query.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        com.karrar.downloadmanager.core.designsystem.ExpressiveCircleNavButton(
                            onClick = { scope.launch { gridState.animateScrollToItem(0) } },
                        ) {
                            Icon(
                                Icons.Filled.FilterList,
                                contentDescription = stringResource(R.string.all),
                                tint = if (filter != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            },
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
            if (item == null) {
                dissolvingIds = dissolvingIds + selectedIds
                bulkDissolving = true
            } else {
                dissolvingIds = dissolvingIds + item.id
            }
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

