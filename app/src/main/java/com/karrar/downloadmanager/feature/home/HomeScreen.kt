package com.karrar.downloadmanager.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.karrar.downloadmanager.R
import com.karrar.downloadmanager.core.designsystem.errorLabel
import com.karrar.downloadmanager.core.designsystem.formatBytes

@Composable
fun HomeScreen(viewModel: HomeViewModel, onShowPlatforms: () -> Unit) {
    val input by viewModel.input.collectAsState()
    val loading by viewModel.loading.collectAsState()
    val media by viewModel.media.collectAsState()
    val error by viewModel.error.collectAsState()
    val notice by viewModel.notice.collectAsState()
    val clipboard = LocalClipboardManager.current

    LazyColumn(
        modifier = Modifier.fillMaxSize().imePadding(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Text(stringResource(R.string.home_title), style = MaterialTheme.typography.headlineMedium)
            Text(
                stringResource(
                    R.string.settings_version,
                    com.karrar.downloadmanager.BuildConfig.VERSION_NAME,
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.home_subtitle), style = MaterialTheme.typography.bodyMedium)
        }

        item {
            OutlinedTextField(
                value = input,
                onValueChange = viewModel::onInput,
                label = { Text(stringResource(R.string.home_input_label)) },
                placeholder = { Text(stringResource(R.string.home_input_hint)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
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
            Button(
                onClick = viewModel::analyze,
                enabled = !loading && input.isNotBlank(),
                shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier.fillMaxWidth().height(56.dp),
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
                    Text(
                        errorLabel(error),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(16.dp),
                    )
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
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.extraLarge,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(info.title, style = MaterialTheme.typography.titleLarge)
                        Text(
                            stringResource(statusLabel(info.status)),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        info.limitation?.let {
                            Spacer(Modifier.height(4.dp))
                            Text(it, style = MaterialTheme.typography.bodySmall)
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
                        shape = MaterialTheme.shapes.extraLarge,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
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

@Composable
private fun statusLabel(status: com.karrar.downloadmanager.core.model.SupportStatus): Int = when (status) {
    com.karrar.downloadmanager.core.model.SupportStatus.VERIFIED -> R.string.status_verified
    com.karrar.downloadmanager.core.model.SupportStatus.LIMITED -> R.string.status_limited
    com.karrar.downloadmanager.core.model.SupportStatus.EXPERIMENTAL -> R.string.status_experimental
    com.karrar.downloadmanager.core.model.SupportStatus.UNAVAILABLE -> R.string.status_unavailable
    com.karrar.downloadmanager.core.model.SupportStatus.DISABLED -> R.string.status_disabled
}
