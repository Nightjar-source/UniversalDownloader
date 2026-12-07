package com.karrar.downloadmanager.feature.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.karrar.downloadmanager.R
import com.karrar.downloadmanager.core.designsystem.FloatingTopBar
import com.karrar.downloadmanager.core.designsystem.listBottomInset
import com.karrar.downloadmanager.core.designsystem.listTopInset
import com.karrar.downloadmanager.core.model.LanguageMode
import com.karrar.downloadmanager.core.model.ThemeMode

@Composable
fun SettingsScreen(viewModel: SettingsViewModel) {
    val settings by viewModel.settings.collectAsState()
    Box(Modifier.fillMaxSize()) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = listTopInset() + 12.dp,
            bottom = listBottomInset(withNavigationBar = true),
        ),
    ) {
        item { SectionTitle(R.string.settings_appearance) }
        item {
            Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.titleSmall)
            androidx.compose.foundation.layout.Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            ) {
                chip(R.string.theme_system, settings.theme == ThemeMode.SYSTEM) { viewModel.setTheme(ThemeMode.SYSTEM) }
                chip(R.string.theme_light, settings.theme == ThemeMode.LIGHT) { viewModel.setTheme(ThemeMode.LIGHT) }
                chip(R.string.theme_dark, settings.theme == ThemeMode.DARK) { viewModel.setTheme(ThemeMode.DARK) }
            }
        }
        item {
            Text(stringResource(R.string.settings_language), style = MaterialTheme.typography.titleSmall)
            androidx.compose.foundation.layout.Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            ) {
                chip(R.string.language_system, settings.language == LanguageMode.SYSTEM) {
                    viewModel.setLanguage(LanguageMode.SYSTEM)
                }
                chip(R.string.language_english, settings.language == LanguageMode.ENGLISH) {
                    viewModel.setLanguage(LanguageMode.ENGLISH)
                }
                chip(R.string.language_arabic, settings.language == LanguageMode.ARABIC) {
                    viewModel.setLanguage(LanguageMode.ARABIC)
                }
            }
        }
        item { HorizontalDivider(Modifier.padding(vertical = 12.dp)) }
        item { SectionTitle(R.string.settings_behavior) }
        item {
            androidx.compose.foundation.layout.Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_wifi_only))
                    Text(
                        stringResource(R.string.settings_wifi_only_desc),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Switch(checked = settings.wifiOnly, onCheckedChange = viewModel::setWifiOnly)
            }
        }
        item { HorizontalDivider(Modifier.padding(vertical = 12.dp)) }
        item { SectionTitle(R.string.settings_about) }
        item { Text(stringResource(R.string.settings_privacy), style = MaterialTheme.typography.bodyMedium) }
        item {
            Text(
                stringResource(R.string.settings_version, com.karrar.downloadmanager.BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        item {
            val context = LocalContext.current
            val currentVersion = com.karrar.downloadmanager.BuildConfig.VERSION_NAME
            val crash = remember {
                runCatching {
                    val file = java.io.File(
                        context.filesDir,
                        com.karrar.downloadmanager.KarrarDownloadApp.CRASH_FILE,
                    )
                    if (!file.exists()) return@runCatching null
                    val text = file.readText()
                    // A report written by an older install says nothing about
                    // this build; drop it instead of alarming the user forever.
                    if (text.startsWith("version=$currentVersion ")) {
                        text.take(600)
                    } else {
                        file.delete()
                        null
                    }
                }.getOrNull()
            }
            if (!crash.isNullOrBlank()) {
                Text(
                    stringResource(R.string.settings_last_crash),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(top = 12.dp),
                )
                Text(crash, style = MaterialTheme.typography.bodySmall)
            }
        }
    }

    FloatingTopBar(
        title = stringResource(R.string.settings_title),
        modifier = Modifier.align(Alignment.TopCenter),
    )
    }
}

@Composable
private fun SectionTitle(label: Int) {
    Text(
        stringResource(label),
        style = MaterialTheme.typography.headlineSmall,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

@Composable
private fun chip(label: Int, selected: Boolean, onClick: () -> Unit) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(stringResource(label)) })
}
