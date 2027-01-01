package com.karrar.downloadmanager.feature.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.zIndex
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.karrar.downloadmanager.R
import com.karrar.downloadmanager.core.designsystem.AppNoticeBar
import com.karrar.downloadmanager.core.designsystem.LiquidMotion
import com.karrar.downloadmanager.core.designsystem.NoBreakMixedDirectionText
import com.karrar.downloadmanager.core.designsystem.MotionTokens
import com.karrar.downloadmanager.core.designsystem.ResolutionBadge
import com.karrar.downloadmanager.core.designsystem.formatBytes
import com.karrar.downloadmanager.core.designsystem.formatFileSize
import com.karrar.downloadmanager.core.designsystem.ltrIsolate
import com.karrar.downloadmanager.core.designsystem.luminousAura
import com.karrar.downloadmanager.core.designsystem.navigationBarsBottom
import com.karrar.downloadmanager.core.designsystem.centered
import com.karrar.downloadmanager.core.designsystem.formatDuration
import com.karrar.downloadmanager.core.designsystem.statusBarsTop
import com.karrar.downloadmanager.core.model.FormatClassifier
import com.karrar.downloadmanager.core.model.GroupedFormats
import com.karrar.downloadmanager.core.model.MediaFormat
import com.karrar.downloadmanager.core.model.MediaInfo
import kotlin.math.absoluteValue

const val EXTRACT_MP3_FORMAT_ID = "extract_mp3"

/**
 * Shared format picker: one bottom sheet for the home flow and the in-app
 * browser flow. Video is listed best-first (resolution, then combined
 * audio+video, then fps/bitrate), followed by audio and images. Storyboard /
 * HTML pseudo-formats never appear; technical leftovers sit behind a separate
 * "other formats" dialog. Any audio/video source can be converted to MP3.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormatPickerSheet(
    info: MediaInfo,
    onDismiss: () -> Unit,
    onDownload: (MediaFormat) -> Unit,
    onDownloadAll: (List<MediaFormat>) -> Unit,
    onDownloadPlaylist: (() -> Unit)? = null,
    /** Opens the current link in the in-app browser to try another quality. */
    onOpenBrowser: (() -> Unit)? = null,
    notice: String? = null,
    noticeKind: com.karrar.downloadmanager.core.designsystem.NoticeKind = com.karrar.downloadmanager.core.designsystem.NoticeKind.INFO,
    onDismissNotice: () -> Unit = {},
) {
    val grouped = remember(info) { FormatClassifier.group(info.formats) }
    // Distinct items of a multi-post; the picker numbers them so two videos from
    // the same carousel are never confused. Single-post pages stay unnumbered.
    val itemKeys = remember(info) {
        info.formats.mapNotNull { it.itemKey?.takeIf { key -> key.isNotBlank() } }.distinct()
    }
    val allFormats = remember(info) { preferredDownloadFormats(info) }
    val sourceHeaders = remember(info) {
        info.formats.firstOrNull { it.headers.isNotEmpty() }?.headers.orEmpty()
    }
    val canExtractMp3 = remember(info) {
        info.formats.any { it.hasVideo || it.hasAudio || it.audioOnly }
    }
    val mp3Format = remember(sourceHeaders) {
        MediaFormat(
            id = EXTRACT_MP3_FORMAT_ID,
            label = "MP3",
            mimeType = "audio/mpeg",
            directUrl = "",
            audioOnly = true,
            container = "mp3",
            hasVideo = false,
            hasAudio = true,
            headers = sourceHeaders,
        )
    }
    val audioFormats = if (canExtractMp3 && grouped.audios.none { it.id == EXTRACT_MP3_FORMAT_ID }) {
        grouped.audios + mp3Format
    } else grouped.audios
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showOther by remember { mutableStateOf(false) }
    var showImageSlideshow by remember(info) { mutableStateOf(false) }
    // Video is open first; audio and images are collapsed so the sheet opens on
    // the meaningful choice instead of a wall of rows. Nothing is ever queued
    // without a tap.
    var videoExpanded by rememberSaveable(info.sourceUrl) { mutableStateOf(true) }
    var audioExpanded by rememberSaveable(info.sourceUrl) { mutableStateOf(false) }
    var imagesExpanded by rememberSaveable(info.sourceUrl) { mutableStateOf(false) }
    var selectedImageIds by remember(info.sourceUrl) { mutableStateOf(setOf<String>()) }
    var selectedVideoIds by remember(info.sourceUrl) { mutableStateOf(setOf<String>()) }
    val selectedVideoCount = remember(grouped.videos, selectedVideoIds) {
        grouped.videos.filter { it.id in selectedVideoIds }
            .map { it.itemKey?.takeIf { k -> k.isNotBlank() } ?: it.directUrl }
            .distinct().size
    }
    val selectedImageCount = remember(grouped.images, selectedImageIds) {
        grouped.images.filter { it.id in selectedImageIds }
            .map { it.itemKey?.takeIf { k -> k.isNotBlank() } ?: it.directUrl }
            .distinct().size
    }

    LaunchedEffect(notice, noticeKind) {
        val message = notice ?: return@LaunchedEffect
        com.karrar.downloadmanager.core.designsystem.AppNotices.show(message, noticeKind)
        onDismissNotice()
    }
    // A Popup from AppRoot sits *under* the ModalBottomSheet dialog window, so
    // while this full-screen sheet is open it hosts the exact same AppNoticeBar
    // inside its own window, above the sheet content.
    androidx.compose.runtime.DisposableEffect(Unit) {
        com.karrar.downloadmanager.core.designsystem.AppNotices.setSheetHost(true)
        onDispose { com.karrar.downloadmanager.core.designsystem.AppNotices.setSheetHost(false) }
    }
    val globalNotice by com.karrar.downloadmanager.core.designsystem.AppNotices.current.collectAsState()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        scrimColor = androidx.compose.ui.graphics.Color.Transparent,
        // True edge-to-edge sheet: content and the top notice scroll/draw behind
        // the system bars (M3 Expressive), with insets applied by content padding.
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        // A full-height sheet has no peek state to drag to, so the handle is
        // dead space: the title starts right below the status bar instead.
        dragHandle = null,
    ) {
        Box(Modifier.fillMaxWidth()) {
            AppNoticeBar(
                message = globalNotice?.message,
                onDismiss = { com.karrar.downloadmanager.core.designsystem.AppNotices.consume() },
                kind = globalNotice?.kind ?: com.karrar.downloadmanager.core.designsystem.NoticeKind.INFO,
                embedded = true,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = statusBarsTop() + 8.dp, start = 16.dp, end = 16.dp)
                    .zIndex(2f),
            )
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = statusBarsTop() + 20.dp,
                    bottom = 24.dp + navigationBarsBottom(),
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
            item {
                Text(
                    text = stringResource(R.string.choose_quality),
                    style = MaterialTheme.typography.headlineSmall,
                )
                if (info.isPlaylist && onDownloadPlaylist != null) {
                    Spacer(Modifier.height(8.dp))
                    val playlistShape = CircleShape
                    Button(
                        onClick = onDownloadPlaylist,
                        modifier = Modifier.fillMaxWidth().luminousAura(playlistShape),
                        shapes = androidx.compose.material3.ButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null)
                        Spacer(Modifier.size(8.dp))
                        Text(stringResource(R.string.download_all_playlist, info.playlistEntries.size))
                    }
                }
                if (allFormats.size > 1) {
                    Spacer(Modifier.height(8.dp))
                    val allShape = CircleShape
                    OutlinedButton(
                        onClick = { onDownloadAll(allFormats) },
                        modifier = Modifier.fillMaxWidth().luminousAura(allShape),
                        shapes = androidx.compose.material3.ButtonDefaults.shapes(),
                        border = null,
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null)
                        Spacer(Modifier.size(8.dp))
                        Text(stringResource(R.string.download_all))
                    }
                }
                if (onOpenBrowser != null) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = onOpenBrowser,
                        modifier = Modifier.fillMaxWidth().luminousAura(CircleShape),
                        shapes = androidx.compose.material3.ButtonDefaults.shapes(),
                        border = null,
                    ) {
                        Icon(Icons.Filled.OpenInBrowser, contentDescription = null)
                        Spacer(Modifier.size(8.dp))
                        Text(
                            text = stringResource(R.string.formats_open_in_browser),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
                if (grouped.images.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Button(shapes = androidx.compose.material3.ButtonDefaults.shapes(), 
                        onClick = { showImageSlideshow = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Filled.Image, contentDescription = null)
                        Spacer(Modifier.size(8.dp))
                        Text(stringResource(R.string.view_all_images, grouped.images.size))
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!info.thumbnailUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = info.thumbnailUrl,
                            contentDescription = null,
                            modifier = Modifier
                                .size(96.dp)
                                .clip(RoundedCornerShape(20.dp)),
                            contentScale = ContentScale.Crop,
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = info.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val meta = listOfNotNull(
                            info.uploader,
                            info.durationMs?.takeIf { it > 0 }
                                ?.let { formatDuration(it / 1000L) },
                            info.extractor,
                        ).joinToString(" · ")
                        if (meta.isNotBlank()) {
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        // Where this video/audio/image comes from, so a link
                        // from an unknown site is still named before downloading.
                        val sourceHost = info.sourceUrl
                            .substringAfter("://", "")
                            .substringBefore('/')
                            .substringBefore('?')
                            .takeIf { it.isNotBlank() }
                        if (sourceHost != null) {
                            Text(
                                text = stringResource(R.string.formats_source, sourceHost),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
            }

            if (grouped.isEmpty) {
                item {
                    Text(
                        text = stringResource(R.string.no_formats),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                }
            }

            section(
                titleRes = R.string.formats_video,
                icon = Icons.Filled.VideoFile,
                formats = grouped.videos,
                bestId = grouped.videos.firstOrNull()?.id,
                expanded = videoExpanded,
                thumbnailUrl = info.thumbnailUrl,
                itemKeys = itemKeys,
                itemCount = grouped.videoItemCount,
                onToggle = { videoExpanded = !videoExpanded },
                onDownload = onDownload,
                selectable = grouped.videoItemCount > 1,
                selectedIds = selectedVideoIds,
                selectedItemCount = selectedVideoCount,
                onToggleSelect = { f ->
                    selectedVideoIds = selectedVideoIds.toMutableSet().apply {
                        if (!add(f.id)) remove(f.id)
                    }
                },
                onDownloadSelected = { selected -> if (selected.isNotEmpty()) onDownloadAll(selected) },
                onDownloadAll = if (grouped.videoItemCount > 1) ({ list -> onDownloadAll(list) }) else null,
            )
            section(
                titleRes = R.string.formats_audio,
                icon = Icons.Filled.AudioFile,
                formats = audioFormats,
                bestId = grouped.audios.firstOrNull()?.id,
                expanded = audioExpanded,
                thumbnailUrl = info.thumbnailUrl,
                itemKeys = itemKeys,
                itemCount = grouped.audioItemCount,
                onToggle = { audioExpanded = !audioExpanded },
                onDownload = onDownload,
            )
            section(
                titleRes = R.string.formats_images,
                icon = Icons.Filled.Image,
                formats = grouped.images,
                bestId = grouped.images.firstOrNull()?.id,
                expanded = imagesExpanded,
                thumbnailUrl = info.thumbnailUrl,
                itemKeys = itemKeys,
                itemCount = grouped.imageItemCount,
                onToggle = { imagesExpanded = !imagesExpanded },
                onDownload = onDownload,
                selectable = grouped.imageItemCount > 1,
                selectedIds = selectedImageIds,
                selectedItemCount = selectedImageCount,
                onToggleSelect = { f ->
                    selectedImageIds = selectedImageIds.toMutableSet().apply {
                        if (!add(f.id)) remove(f.id)
                    }
                },
                onDownloadSelected = { selected -> if (selected.isNotEmpty()) onDownloadAll(selected) },
                onDownloadAll = if (grouped.imageItemCount > 1) ({ list -> onDownloadAll(list) }) else null,
            )
            if (grouped.others.isNotEmpty()) {
                item {
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), 
                        onClick = { showOther = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Filled.MoreHoriz, contentDescription = null)
                        Spacer(Modifier.size(8.dp))
                        Text(
                            stringResource(R.string.formats_other, grouped.others.size),
                        )
                    }
                }
            }
        }
        }
    }

    if (showImageSlideshow && grouped.images.isNotEmpty()) {
        ImageSlideshowDialog(
            images = grouped.images,
            onDismiss = { showImageSlideshow = false },
            onDownloadAllImages = { onDownloadAll(grouped.images) },
        )
    }

    if (showOther) {
        OtherFormatsDialog(
            formats = grouped.others,
            onDismiss = { showOther = false },
            onDownload = { format ->
                showOther = false
                onDownload(format)
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
private fun androidx.compose.foundation.lazy.LazyListScope.section(
    titleRes: Int,
    icon: ImageVector,
    formats: List<MediaFormat>,
    bestId: String?,
    expanded: Boolean,
    thumbnailUrl: String?,
    itemKeys: List<String>,
    itemCount: Int,
    onToggle: () -> Unit,
    onDownload: (MediaFormat) -> Unit,
    selectable: Boolean = false,
    selectedIds: Set<String> = emptySet(),
    selectedItemCount: Int = 0,
    onToggleSelect: (MediaFormat) -> Unit = {},
    onDownloadSelected: (List<MediaFormat>) -> Unit = {},
    onDownloadAll: ((List<MediaFormat>) -> Unit)? = null,
) {
    if (formats.isEmpty()) return
    item(key = "header-$titleRes") {
        // A soft spring, not a timed rotation: the chevron settles with a tiny
        // overshoot the way M3E toggles do, and reverses mid-flight if tapped.
        val rotation by animateFloatAsState(
            targetValue = if (expanded) 180f else 0f,
            animationSpec = spring(
                dampingRatio = MotionTokens.PressDampingRatio,
                stiffness = MotionTokens.PopStiffness,
            ),
            label = "section-chevron",
        )
        Surface(
            onClick = onToggle,
            shape = MaterialTheme.shapes.large,
            // A soft recessed plate, so the tap indicator is the card outline
            // itself instead of a full-width rectangle across the sheet.
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
                .animateItem(
                    placementSpec = spring(
                        dampingRatio = MotionTokens.PageDampingRatio,
                        stiffness = MotionTokens.LiquidStiffness,
                    ),
                )
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 2.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = stringResource(titleRes),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                ) {
                    Text(
                        text = itemCount.coerceAtLeast(1).toString(),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                Icon(
                    androidx.compose.material.icons.Icons.Filled.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.rotate(rotation),
                )
            }
        }
    }
    // The whole group grows out of its header on one spring and shrinks back on
    // collapse, moving the sections below in the same motion instead of
    // inserting rows one frame at a time. This is the "liquid" part of the
    // picker: no snap, no height jump.
    item(key = "body-$titleRes") {
        // Body size animation lives ONLY in AnimatedVisibility; adding
        // `animateItem` here would run a second spring on the same height and
        // produce a jump. The header above keeps `animateItem` for placement.
        AnimatedVisibility(
            visible = expanded,
            enter = LiquidMotion.accordionEnter(),
            exit = LiquidMotion.accordionExit(),
        ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (selectable && itemCount > 1) {
                        val selected = formats.filter { selectedIds.contains(it.id) }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(),
                                onClick = { onDownloadSelected(selected) },
                                enabled = selected.isNotEmpty(),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    stringResource(
                                        R.string.download_selected_count,
                                        selectedItemCount,
                                    )
                                )
                            }
                            if (onDownloadAll != null) {
                                TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = { onDownloadAll(formats) }) {
                                    Text(stringResource(R.string.download_all))
                                }
                            }
                        }
                    } else if (onDownloadAll != null && itemCount > 1) {
                        TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = { onDownloadAll(formats) }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.download_all_count, itemCount))
                        }
                    }
                    formats.forEach { format ->
                        val isSelected = selectedIds.contains(format.id)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (selectable) {
                                val selectLabel = stringResource(R.string.format_select_item)
                                TooltipBox(
                                    positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
                                    tooltip = {
                                        PlainTooltip(shape = CircleShape) { Text(selectLabel) }
                                    },
                                    state = rememberTooltipState(),
                                ) {
                                    FilledTonalIconToggleButton(
                                        checked = isSelected,
                                        onCheckedChange = { onToggleSelect(format) },
                                        shapes = IconButtonDefaults.toggleableShapes(),
                                    ) {
                                        Icon(
                                            imageVector = if (isSelected) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                                            contentDescription = selectLabel,
                                        )
                                    }
                                }
                            }
                            Box(Modifier.weight(1f)) {
                                FormatRow(
                                    format = format,
                                    isBest = format.id == bestId,
                                    thumbnailUrl = thumbnailUrl,
                                    itemNumber = if (itemKeys.size > 1) {
                                        itemKeys.indexOf(format.itemKey).takeIf { it >= 0 }?.plus(1)
                                    } else {
                                        null
                                    },
                                    onDownload = { onDownload(format) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

/**
 * A small SnapTube-style preview per quality row: the item thumbnail for video,
 * the image itself for photos, and a matching glyph when the extractor gave no
 * picture. It never invents artwork.
 */
@Composable
private fun FormatThumb(format: MediaFormat, thumbnailUrl: String?) {
    val model = when {
        format.kind == com.karrar.downloadmanager.core.model.MediaKind.IMAGE -> format.directUrl
        else -> thumbnailUrl
    }
    Box(
        modifier = Modifier
            .size(width = 64.dp, height = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        if (!model.isNullOrBlank()) {
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = when (format.kind) {
                    com.karrar.downloadmanager.core.model.MediaKind.AUDIO -> Icons.Filled.AudioFile
                    com.karrar.downloadmanager.core.model.MediaKind.IMAGE -> Icons.Filled.Image
                    else -> Icons.Filled.VideoFile
                },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * One format row. The information shown is deliberately the same data the
 * extractor reports (label, exact size with its KB/MB/GB unit, bitrate,
 * container, resolution) — the layout itself is our own.
 *
 * The "best/recommended" marker owns a full line of its own, so it can never be
 * squeezed between the format name and the download button.
 */
@Composable
private fun FormatRow(
    format: MediaFormat,
    isBest: Boolean,
    thumbnailUrl: String?,
    itemNumber: Int?,
    onDownload: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Video rows are named by the source's quality (short side), so the title is
    // a clean "1080p" instead of the extractor's raw "1350p · 956kbps · mp4"
    // string that used to be cut off mid-word. The facts below keep the rest.
    val quality = if (format.hasVideo) FormatClassifier.qualityHeight(format) else 0
    val title = when {
        quality > 0 -> "${quality}p"
        else -> format.label.ifBlank {
            format.container?.uppercase() ?: format.mimeType
        }
    }
    val sizeText = format.contentLength?.takeIf { it > 0L }
        ?.let { ltrIsolate(formatFileSize(it)) }
    val bitrateText = format.bitrateKbps?.takeIf { it > 0 }?.let { ltrIsolate("$it kbps") }
    val fpsText = format.fps?.takeIf { it > 0 }?.let { ltrIsolate("$it fps") }
    val containerText = format.container?.uppercase()?.takeIf { it.isNotBlank() }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.largeIncreased,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 1.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FormatThumb(format = format, thumbnailUrl = thumbnailUrl)
                Column(Modifier.weight(1f)) {
                    NoBreakMixedDirectionText(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (itemNumber != null) {
                        Spacer(Modifier.size(2.dp))
                        Text(
                            text = stringResource(R.string.item_number, itemNumber),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                        )
                    }
                    ResolutionBadge(format.width, format.height)
                    val kindLabel = when (format.kind) {
                        com.karrar.downloadmanager.core.model.MediaKind.AUDIO -> R.string.formats_audio
                        com.karrar.downloadmanager.core.model.MediaKind.IMAGE -> R.string.formats_images
                        else -> null
                    }
                    if (kindLabel != null) {
                        Spacer(Modifier.size(4.dp))
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ) {
                            Text(
                                text = stringResource(kindLabel),
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                    if (isBest) {
                        Spacer(Modifier.size(4.dp))
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    Icons.Filled.Star,
                                    contentDescription = null,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = stringResource(R.string.formats_best),
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
                Button(
                    onClick = onDownload,
                    shapes = androidx.compose.material3.ButtonDefaults.shapes(),
                    modifier = if (isBest) Modifier.luminousAura(CircleShape) else Modifier,
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(stringResource(R.string.download))
                }
            }
            // Details span the full card width on their own lines, so long
            // "1256 kbps · 12.4 MB · MP4" strings can never be squeezed into
            // "1256 kbps · M..." beside the thumbnail and download button.
            val secondary = listOfNotNull(bitrateText, fpsText, containerText)
                .distinct()
                .joinToString(" · ")
            val details = listOfNotNull(sizeText, secondary.ifBlank { null })
                .joinToString("  ·  ")
            Text(
                text = details.ifBlank { stringResource(R.string.unknown_size) },
                style = MaterialTheme.typography.bodySmall.copy(
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                modifier = Modifier.fillMaxWidth(),
                maxLines = 2,
                softWrap = true,
            )
        }
    }
}

@Composable
private fun ImageSlideshowDialog(
    images: List<MediaFormat>,
    onDismiss: () -> Unit,
    onDownloadAllImages: () -> Unit,
) {
    val pagerState = rememberPagerState(pageCount = { images.size })
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.image_slideshow),
                style = MaterialTheme.typography.headlineSmall.centered(),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 430.dp),
                ) { page ->
                    // Neighbouring photos shrink and fade as they leave the
                    // centre, so swiping pulses instead of sliding flat.
                    val distance = (
                        (pagerState.currentPage - page) +
                            pagerState.currentPageOffsetFraction
                        ).absoluteValue.coerceIn(0f, 1f)
                    val scale = 1f - distance * 0.09f
                    AsyncImage(
                        model = images[page].directUrl,
                        contentDescription = images[page].label,
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                alpha = 0.55f + (1f - distance) * 0.45f
                            }
                            .clip(RoundedCornerShape(20.dp)),
                        contentScale = ContentScale.Fit,
                    )
                }
                Text(
                    stringResource(R.string.page_count, pagerState.currentPage + 1, images.size),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
            }
        },
        confirmButton = {
            Button(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = onDownloadAllImages) {
                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(6.dp))
                Text(stringResource(R.string.download_all_images), maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = onDismiss) {
                Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.cancel), maxLines = 1, softWrap = false)
            }
        },
        shape = MaterialTheme.shapes.extraLarge,
    )
}

@Composable
private fun OtherFormatsDialog(
    formats: List<MediaFormat>,
    onDismiss: () -> Unit,
    onDownload: (MediaFormat) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        title = {
            Text(
                text = stringResource(R.string.formats_other_title),
                style = MaterialTheme.typography.headlineSmall.centered(),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.formats_other_desc),
                    style = MaterialTheme.typography.bodySmall.centered(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                )
                formats.take(30).forEach { format ->
                    val detail = listOfNotNull(
                        format.container?.uppercase(),
                        format.contentLength?.let { formatBytes(it) },
                    ).joinToString(" · ")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = format.label,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (detail.isNotBlank()) {
                                Text(
                                    text = detail,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), 
                            onClick = { onDownload(format) },
                        ) {
                            Icon(
                                Icons.Filled.Download,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(stringResource(R.string.download), maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = onDismiss) {
                Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.close), maxLines = 1, softWrap = false)
            }
        },
    )
}





