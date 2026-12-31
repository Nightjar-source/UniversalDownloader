package com.karrar.downloadmanager.feature.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.karrar.downloadmanager.R
import com.karrar.downloadmanager.core.designsystem.AppNoticeBar
import com.karrar.downloadmanager.core.designsystem.FetchingPill
import com.karrar.downloadmanager.core.designsystem.FloatingTopBar
import com.karrar.downloadmanager.core.designsystem.LiquidMotion
import com.karrar.downloadmanager.core.designsystem.MotionTokens
import com.karrar.downloadmanager.core.designsystem.NoBreakMixedDirectionText
import com.karrar.downloadmanager.core.designsystem.luminousAura
import com.karrar.downloadmanager.core.designsystem.SourceActionsMenu
import com.karrar.downloadmanager.core.designsystem.errorLabel
import com.karrar.downloadmanager.core.designsystem.formatBytes
import com.karrar.downloadmanager.core.designsystem.formatDuration
import com.karrar.downloadmanager.core.designsystem.listBottomInset
import com.karrar.downloadmanager.core.designsystem.listTopInset
import com.karrar.downloadmanager.core.model.FormatClassifier

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onShowPlatforms: () -> Unit,
    onOpenBrowser: (String) -> Unit,
    onOpenHistory: () -> Unit,
    onRequestNotifications: () -> Unit,
) {
    val input by viewModel.input.collectAsState()
    val loading by viewModel.loading.collectAsState()
    val media by viewModel.media.collectAsState()
    val error by viewModel.error.collectAsState()
    val notice by viewModel.notice.collectAsState()
    val sheetOpen by viewModel.sheetOpen.collectAsState()
    val history by viewModel.historyEntries.collectAsState(initial = emptyList())
    val clipboard = LocalClipboardManager.current
    val grouped = remember(media) { media?.let { FormatClassifier.group(it.formats) } }

    // Every notice goes through AppNotices; the open format sheet hosts the
    // same bar in its own window so feedback is never hidden beneath it.
    val errorText = error?.let { errorLabel(it) }
    val activeNoticeText = notice?.let { stringResource(it) } ?: errorText
    androidx.compose.runtime.LaunchedEffect(activeNoticeText) {
        val text = activeNoticeText ?: return@LaunchedEffect
        com.karrar.downloadmanager.core.designsystem.AppNotices.show(text)
        if (notice != null) viewModel.consumeNotice() else viewModel.clearError()
    }

    val listState = rememberLazyListState()
    val topBarScrolled by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0
        }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                // A single IME inset owner: the scaffold is gone, so the list
                // alone moves above the keyboard (no second padding band).
                .imePadding(),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = listTopInset() + 12.dp,
                bottom = listBottomInset(withNavigationBar = true),
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Text(
                    stringResource(R.string.home_title),
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    stringResource(R.string.home_version, com.karrar.downloadmanager.BuildConfig.VERSION_NAME),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.home_subtitle),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            item {
                OutlinedTextField(
                    value = input,
                    onValueChange = viewModel::onInput,
                    label = { Text(stringResource(R.string.home_input_label)) },
                    placeholder = { Text(stringResource(R.string.home_input_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = MaterialTheme.shapes.large,
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilledTonalButton(
                        onClick = { viewModel.onInput(clipboard.getText()?.text ?: "") },
                        shape = CircleShape,
                        modifier = Modifier.weight(1f).height(44.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                    ) {
                        ButtonGlyph(Icons.Filled.ContentPaste)
                        Text(stringResource(R.string.home_paste), maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = viewModel::clearInput,
                        enabled = input.isNotEmpty(),
                        shape = CircleShape,
                        modifier = Modifier.weight(1f).height(44.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                    ) {
                        ButtonGlyph(Icons.Filled.Clear)
                        Text(stringResource(R.string.home_clear), maxLines = 1, softWrap = false)
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(shapes = androidx.compose.material3.ButtonDefaults.shapes(), 
                        onClick = {
                            onRequestNotifications()
                            viewModel.analyze()
                        },
                        enabled = !loading && input.isNotBlank(),
                        modifier = Modifier.weight(1f).height(56.dp),
                    ) {
                        if (loading) {
                            LoadingIndicator(modifier = Modifier.size(20.dp))
                        } else {
                            ButtonGlyph(Icons.Filled.CloudDownload)
                            Text(
                                text = stringResource(R.string.home_inspect),
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                    com.karrar.downloadmanager.core.designsystem.TooltipIconButton(
                        tooltip = stringResource(R.string.home_open_browser),
                        onClick = {
                            val url = input.trim()
                            if (url.startsWith("http://") || url.startsWith("https://")) {
                                onOpenBrowser(url)
                            }
                        },
                        enabled = input.trim().let {
                            it.startsWith("http://") || it.startsWith("https://")
                        },
                        modifier = Modifier.size(56.dp),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(),
                    ) {
                        Icon(
                            Icons.Filled.OpenInBrowser,
                            contentDescription = stringResource(R.string.home_open_browser),
                        )
                    }
                }
            }

            item {
                if (error != null) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        ),
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        val message = errorLabel(error)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                message,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f).padding(16.dp),
                            )
                            if (input.trim().startsWith("http://") || input.trim().startsWith("https://")) {
                                TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = { onOpenBrowser(input.trim()) }) {
                                    ButtonGlyph(Icons.Filled.OpenInBrowser)
                                    Text(
                                        text = stringResource(R.string.home_open_browser),
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                            TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), 
                                onClick = {
                                    clipboard.setText(
                                        androidx.compose.ui.text.AnnotatedString(message)
                                    )
                                },
                            ) {
                                ButtonGlyph(Icons.Filled.ContentCopy)
                                Text(
                                    text = stringResource(R.string.error_copy),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
            }

            item(key = "media-result") {
                // Result card rises like a sheet instead of appearing in one
                // frame: same liquid spring family as the fetching sheet.
                AnimatedVisibility(
                    visible = media != null && grouped != null,
                    enter = LiquidMotion.popEnter(),
                    exit = LiquidMotion.popExit(),
                    modifier = Modifier.animateItem(
                        fadeInSpec = spring(dampingRatio = 0.9f, stiffness = 380f),
                        fadeOutSpec = spring(dampingRatio = 0.92f, stiffness = 480f),
                        placementSpec = spring(
                            dampingRatio = MotionTokens.PageDampingRatio,
                            stiffness = MotionTokens.LiquidStiffness,
                        ),
                    ),
                ) {
                    // Captured values, so the smart cast survives the lambda
                    // (nullable media/grouped would otherwise fail to compile).
                    val shownMedia = media ?: return@AnimatedVisibility
                    val shownGrouped = grouped ?: return@AnimatedVisibility
                    Card(
                        modifier = Modifier.fillMaxWidth().animateContentSize(),
                        shape = MaterialTheme.shapes.extraExtraLarge,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ),
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            if (!shownMedia.thumbnailUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = shownMedia.thumbnailUrl,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(180.dp)
                                        .clip(RoundedCornerShape(20.dp)),
                                    contentScale = ContentScale.Crop,
                                )
                                Spacer(Modifier.height(10.dp))
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = shownMedia.title,
                                    style = MaterialTheme.typography.titleLarge,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                SourceActionsMenu(
                                    sourceUrl = shownMedia.sourceUrl,
                                    title = shownMedia.title,
                                    onOpenInBrowser = onOpenBrowser,
                                    onChangeFormat = {
                                        onRequestNotifications()
                                        viewModel.showFormats()
                                    },
                                    onRemoveFromApp = viewModel::clearResult,
                                )
                            }
                            val meta = listOfNotNull(
                                shownMedia.uploader,
                                shownMedia.durationMs?.takeIf { it > 0 }
                                    ?.let { formatDuration(it / 1000L) },
                                stringResource(R.string.formats_count, shownGrouped.mediaItemCount),
                            ).joinToString(" · ")
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(12.dp))
                            val best = shownGrouped.videos.firstOrNull()
                                ?: shownGrouped.audios.firstOrNull()
                                ?: shownGrouped.images.firstOrNull()
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                val chooseShape = MaterialTheme.shapes.large
                                val bestShape = MaterialTheme.shapes.large
                                Button(
                                    onClick = {
                                        onRequestNotifications()
                                        viewModel.showFormats()
                                    },
                                    shape = chooseShape,
                                    modifier = Modifier.luminousAura(chooseShape),
                                ) {
                                    Icon(
                                        Icons.Filled.Tune,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    NoBreakMixedDirectionText(stringResource(R.string.format_change))
                                }
                                if (best != null) {
                                    // One UI: primary action stays in the lower reach zone.
                                    // M3 Expressive: shape-morph button + tonal emphasis for
                                    // the single "best" action only.
                                    FilledTonalButton(
                                        onClick = {
                                            onRequestNotifications()
                                            viewModel.download(best)
                                        },
                                        shapes = ButtonDefaults.shapes(),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .luminousAura(bestShape),
                                    ) {
                                        Icon(
                                            Icons.Filled.Download,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        NoBreakMixedDirectionText(stringResource(R.string.download_best))
                                    }
                                }
                            }
                            best?.let {
                                Spacer(Modifier.height(6.dp))
                                NoBreakMixedDirectionText(
                                    text = stringResource(
                                        R.string.format_best_summary,
                                        it.label,
                                        it.contentLength?.let { size -> formatBytes(size) }
                                            ?: stringResource(R.string.unknown_size),
                                    ),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    ),
                                )
                            }
                        }
                    }
                }
            }

            // Recent links always sit BELOW the freshly analyzed media card, so
            // a new link appears above "آخر الروابط" and its entry slides into
            // the history list with the same spring placement animation.
            val recent = history.take(3)
            if (recent.isNotEmpty()) {
                item(key = "recent-history-header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem(
                                fadeInSpec = spring(dampingRatio = 0.9f, stiffness = 380f),
                                fadeOutSpec = spring(dampingRatio = 0.92f, stiffness = 480f),
                                placementSpec = spring(
                                    dampingRatio = MotionTokens.PageDampingRatio,
                                    stiffness = MotionTokens.LiquidStiffness,
                                ),
                            )
                            .padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Filled.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.home_recent_links),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            shapes = androidx.compose.material3.ButtonDefaults.shapes(),
                            onClick = onOpenHistory,
                        ) {
                            Text(stringResource(R.string.history_show_all))
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
                itemsIndexed(
                    items = recent,
                    key = { _, entry -> "recent-" + entry.url },
                ) { index, entry ->
                    val domain = runCatching { android.net.Uri.parse(entry.url).host }.getOrNull().orEmpty()
                    val palette = recentHistoryPalette(index)
                    val shape = RoundedCornerShape(20.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem(
                                fadeInSpec = spring(dampingRatio = 0.86f, stiffness = 360f),
                                fadeOutSpec = spring(dampingRatio = 0.92f, stiffness = 480f),
                                placementSpec = spring(
                                    dampingRatio = MotionTokens.PageDampingRatio,
                                    stiffness = MotionTokens.LiquidStiffness,
                                ),
                            )
                            .clip(shape)
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                        palette.copy(alpha = 0.30f),
                                    ),
                                )
                            )
                            .clickable { onOpenBrowser(entry.url) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val thumbShape = RoundedCornerShape(14.dp)
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(thumbShape)
                                .background(palette.copy(alpha = 0.35f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.dwonicon_logo_img),
                                contentDescription = null,
                                tint = androidx.compose.ui.graphics.Color.Unspecified,
                                modifier = Modifier.size(18.dp),
                            )
                            if (domain.isNotBlank()) {
                                AsyncImage(
                                    model = "https://www.google.com/s2/favicons?sz=128&domain=$domain",
                                    contentDescription = null,
                                    modifier = Modifier.size(44.dp),
                                    contentScale = ContentScale.Crop,
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                entry.title.ifBlank { domain.ifBlank { entry.url } },
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (domain.isNotBlank()) {
                                Text(
                                    domain,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item {
                Text(stringResource(R.string.home_supported_hint), style = MaterialTheme.typography.bodySmall)
                TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), 
                    onClick = onShowPlatforms,
                ) {
                    ButtonGlyph(Icons.Filled.Language)
                    Text(
                        text = stringResource(R.string.home_see_platforms),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = loading,
            enter = LiquidMotion.popEnter(),
            exit = LiquidMotion.popExit(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 108.dp),
        ) {
            FetchingPill(title = stringResource(R.string.fetching_formats_title))
        }

        FloatingTopBar(
            title = stringResource(R.string.app_name),
            navigationIcon = {
                Icon(
                    painter = painterResource(R.drawable.dwonicon_logo_img),
                    contentDescription = null,
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape),
                    tint = androidx.compose.ui.graphics.Color.Unspecified,
                )
            },
            modifier = Modifier.align(Alignment.TopCenter),
            scrolled = topBarScrolled,
        )

    }

    if (sheetOpen && media != null) {
        FormatPickerSheet(
            info = media!!,
            onDismiss = viewModel::hideFormats,
            onDownload = { format ->
                onRequestNotifications()
                viewModel.download(format)
            },
            onDownloadAll = { formats ->
                onRequestNotifications()
                viewModel.downloadAll(formats)
            },
            onDownloadPlaylist = {
                onRequestNotifications()
                viewModel.downloadPlaylist()
            },
            onOpenBrowser = {
                val target = media?.sourceUrl ?: input.trim()
                viewModel.hideFormats()
                if (target.startsWith("http://") || target.startsWith("https://")) {
                    onOpenBrowser(target)
                }
            },
            notice = notice?.let { stringResource(it) },
            onDismissNotice = viewModel::consumeNotice,
        )
    }
}

/** Subtle per-row accent so each recent-link mini-card feels individual. */
@Composable
private fun recentHistoryPalette(index: Int): androidx.compose.ui.graphics.Color {
    val scheme = MaterialTheme.colorScheme
    return when (index % 4) {
        0 -> scheme.tertiaryContainer
        1 -> scheme.secondaryContainer
        2 -> scheme.primaryContainer
        else -> scheme.surfaceContainerHighest
    }
}

/** Icon that sits beside a button label, matching the button's function. */
@Composable
private fun ButtonGlyph(icon: ImageVector) {
    Icon(
        imageVector = icon,
        contentDescription = null,
        modifier = Modifier.size(18.dp),
    )
    Spacer(Modifier.width(8.dp))
}
