package com.karrar.downloadmanager.feature.home

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.karrar.downloadmanager.R
import com.karrar.downloadmanager.core.designsystem.errorLabel
import com.karrar.downloadmanager.core.designsystem.formatBytes

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(viewModel: HomeViewModel, onShowPlatforms: () -> Unit, onOpenBrowser: (String) -> Unit) {
    val input by viewModel.input.collectAsState()
    val loading by viewModel.loading.collectAsState()
    val media by viewModel.media.collectAsState()
    val error by viewModel.error.collectAsState()
    val notice by viewModel.notice.collectAsState()
    val clipboard = LocalClipboardManager.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                navigationIcon = {
                    Icon(
                        painter = painterResource(R.drawable.dwonicon_logo_img),
                        contentDescription = stringResource(R.string.app_name),
                        modifier = Modifier.padding(start = 12.dp).size(28.dp),
                        tint = androidx.compose.ui.graphics.Color.Unspecified
                    )
                }
            )
        }
    ) { padding ->
    LazyColumn(
        modifier = Modifier.fillMaxSize().imePadding().padding(padding),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.home_title), style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(
                stringResource(
                    R.string.settings_version,
                    com.karrar.downloadmanager.BuildConfig.VERSION_NAME,
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.tertiary,
            )
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.home_subtitle), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    shape = MaterialTheme.shapes.extraLarge,
                ) {
                    Text(stringResource(R.string.home_paste))
                }
                OutlinedButton(
                    onClick = viewModel::clearInput,
                    enabled = input.isNotEmpty(),
                    shape = MaterialTheme.shapes.extraLarge,
                ) {
                    Text(stringResource(R.string.home_clear))
                }
            }
        }

        item {
            val context = LocalContext.current
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = viewModel::analyze,
                    enabled = !loading && input.isNotBlank(),
                    shape = MaterialTheme.shapes.extraLarge,
                    modifier = Modifier.weight(1f).height(56.dp),
                ) {
                    if (loading) {
                        CircularProgressIndicator(
                            modifier = Modifier.height(20.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Text(stringResource(R.string.home_inspect))
                    }
                }
                FilledTonalIconButton(
                    onClick = {
                        val url = input.trim()
                        if (url.isNotEmpty() && (url.startsWith("http://") || url.startsWith("https://"))) {
                            onOpenBrowser(url)
                        }
                    },
                    enabled = input.trim().let { it.startsWith("http://") || it.startsWith("https://") },
                    modifier = Modifier.size(56.dp),
                    shape = MaterialTheme.shapes.extraLarge,
                ) {
                    Icon(Icons.Filled.OpenInBrowser, contentDescription = stringResource(R.string.home_open_browser))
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
                    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
                    val message = errorLabel(error)
                    androidx.compose.foundation.layout.Row(
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    ) {
                        Text(
                            message,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f).padding(16.dp),
                        )
                        androidx.compose.material3.TextButton(
                            onClick = {
                                clipboard.setText(androidx.compose.ui.text.AnnotatedString(message))
                            },
                        ) {
                            Text(stringResource(R.string.error_copy))
                        }
                    }
                }
            }
            if (notice != null) {
                Text(
                    notice ?: "",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        media?.let { info ->
            item {
                AnimatedVisibility(
                    visibleState = remember {
                        MutableTransitionState(false).apply { targetState = true }
                    },
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    Card(
                        modifier = Modifier.fillMaxWidth().animateContentSize(),
                        shape = MaterialTheme.shapes.extraExtraLarge,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ),
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            if (!info.thumbnailUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = info.thumbnailUrl,
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(12.dp)),
                                    contentScale = ContentScale.Crop,
                                )
                                Spacer(Modifier.height(10.dp))
                            }
                            Text(info.title, style = MaterialTheme.typography.titleLarge)
                            info.limitation?.let {
                                Spacer(Modifier.height(4.dp))
                                Text(it, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
            if (info.formats.isEmpty()) {
                item { Text(stringResource(R.string.no_formats)) }
            } else {
                item { Text(stringResource(R.string.choose_quality), style = MaterialTheme.typography.titleMedium) }
                items(info.formats) { format ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.extraLargeIncreased,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val fmtIcon = when {
                                format.audioOnly || format.mimeType.startsWith("audio") -> Icons.Filled.AudioFile
                                format.mimeType.startsWith("image") -> Icons.Filled.Image
                                else -> Icons.Filled.VideoFile
                            }
                            Icon(fmtIcon, contentDescription = null, modifier = Modifier.padding(end = 12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(format.label, style = MaterialTheme.typography.titleMedium)
                                val size = format.contentLength?.let { formatBytes(it) }
                                    ?: stringResource(R.string.unknown_size)
                                Text(size, style = MaterialTheme.typography.bodySmall)
                            }
                            Button(
                                onClick = { viewModel.download(format) },
                                shape = MaterialTheme.shapes.extraLarge,
                            ) {
                                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.download))
                            }
                        }
                    }
                }
            }
        }

        item {
            Text(stringResource(R.string.home_supported_hint), style = MaterialTheme.typography.bodySmall)
            TextButton(
                onClick = onShowPlatforms,
                shape = MaterialTheme.shapes.medium,
            ) {
                Text(stringResource(R.string.home_see_platforms))
            }
        }
    }
    }
}
