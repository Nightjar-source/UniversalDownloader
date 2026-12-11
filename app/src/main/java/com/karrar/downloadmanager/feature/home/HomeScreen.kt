package com.karrar.downloadmanager.feature.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.FilledTonalIconButton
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
import com.karrar.downloadmanager.core.designsystem.FetchingSheet
import com.karrar.downloadmanager.core.designsystem.FloatingTopBar
import com.karrar.downloadmanager.core.designsystem.LiquidMotion
import com.karrar.downloadmanager.core.designsystem.NoBreakMixedDirectionText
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
    onRequestNotifications: () -> Unit,
) {
    val input by viewModel.input.collectAsState()
    val loading by viewModel.loading.collectAsState()
    val media by viewModel.media.collectAsState()
    val error by viewModel.error.collectAsState()
    val notice by viewModel.notice.collectAsState()
    val sheetOpen by viewModel.sheetOpen.collectAsState()
    val history by viewModel.historyEntries.collectAsState(initial = emptyList())
    var historyOpen by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val grouped = remember(media) { media?.let { FormatClassifier.group(it.formats) } }

    // Notices are drawn as the app's own floating bar (above the sheet, swipe
    // to dismiss) instead of a system toast that appears under it.
    AppNoticeBar(
        message = notice?.let { stringResource(it) },
        onDismiss = viewModel::consumeNotice,
    )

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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { viewModel.onInput(clipboard.getText()?.text ?: "") },
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        ButtonGlyph(Icons.Filled.ContentPaste)
                        Text(stringResource(R.string.home_paste), maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = viewModel::clearInput,
                        enabled = input.isNotEmpty(),
                        shapes = ButtonDefaults.shapes(),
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
                    Button(
                        onClick = {
                            onRequestNotifications()
                            viewModel.analyze()
                        },
                        enabled = !loading && input.isNotBlank(),
                        shapes = ButtonDefaults.shapes(),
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
                    FilledTonalIconButton(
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
                        shapes = IconButtonDefaults.shapes(),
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
                                TextButton(onClick = { onOpenBrowser(input.trim()) }) {
                                    ButtonGlyph(Icons.Filled.OpenInBrowser)
                                    Text(
                                        text = stringResource(R.string.home_open_browser),
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                            TextButton(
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

            item(key = "recent-history") {
                val recent = history.take(5)
                if (recent.isNotEmpty()) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ),
                    ) {
                        Column(Modifier.padding(vertical = 8.dp)) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    stringResource(R.string.home_recent_links),
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = { historyOpen = true }) {
                                    Text(stringResource(R.string.history_show_all))
                                }
                            }
                            recent.forEach { entry ->
                                val domain = runCatching { android.net.Uri.parse(entry.url).host }.getOrNull().orEmpty()
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable { onOpenBrowser(entry.url) }
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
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
                                }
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
                                stringResource(R.string.formats_count, shownGrouped.mediaCount),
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
                                Button(
                                    onClick = {
                                        onRequestNotifications()
                                        viewModel.showFormats()
                                    },
                                    shapes = ButtonDefaults.shapes(),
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
                                    OutlinedButton(
                                        onClick = {
                                            onRequestNotifications()
                                            viewModel.download(best)
                                        },
                                        shapes = ButtonDefaults.shapes(),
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

            item {
                Text(stringResource(R.string.home_supported_hint), style = MaterialTheme.typography.bodySmall)
                TextButton(
                    onClick = onShowPlatforms,
                    shapes = ButtonDefaults.shapes(),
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
            modifier = Modifier.align(Alignment.Center),
        ) {
            FetchingSheet(
                title = stringResource(R.string.fetching_formats_title),
                subtitle = stringResource(R.string.fetching_formats_subtitle),
            )
        }

        FloatingTopBar(
            title = stringResource(R.string.app_name),
            navigationIcon = {
                Icon(
                    painter = painterResource(R.drawable.dwonicon_logo_img),
                    contentDescription = null,
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .size(28.dp)
                        .clip(CircleShape),
                    tint = androidx.compose.ui.graphics.Color.Unspecified,
                )
            },
            modifier = Modifier.align(Alignment.TopCenter),
            scrolled = topBarScrolled,
        )

        if (historyOpen) {
            com.karrar.downloadmanager.feature.browser.BrowserHistorySheet(
                entries = history,
                onOpen = { target ->
                    historyOpen = false
                    onOpenBrowser(target)
                },
                onRemove = viewModel::removeHistoryEntry,
                onDismiss = { historyOpen = false },
            )
        }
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
        )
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
