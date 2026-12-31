package com.karrar.downloadmanager.feature.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.karrar.downloadmanager.R
import com.karrar.downloadmanager.core.designsystem.AppNoticeBar
import com.karrar.downloadmanager.core.designsystem.FloatingTopBar
import com.karrar.downloadmanager.core.designsystem.LiquidMotion
import com.karrar.downloadmanager.core.designsystem.centered
import com.karrar.downloadmanager.core.designsystem.listBottomInset
import com.karrar.downloadmanager.core.designsystem.listTopInset
import com.karrar.downloadmanager.core.model.LanguageMode
import com.karrar.downloadmanager.core.model.ThemeMode
import com.karrar.downloadmanager.core.network.ProxyCountries

@Composable
fun SettingsScreen(viewModel: SettingsViewModel) {
    val settings by viewModel.settings.collectAsState()
    var showClearBrowserConfirm by remember { mutableStateOf(false) }

    val clearDoneText = stringResource(R.string.clear_browser_data_done)
    // The Smear engine row appears only when its binary is really bundled and
    // runnable on this device; elsewhere the switch would be dead UI.
    val smearAvailable = com.karrar.downloadmanager.core.download.SmearProcessor
        .isAvailable(LocalContext.current.applicationContext)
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
        item { SectionTitle(R.string.settings_appearance, Icons.Filled.Palette) }
        item {
            Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.titleSmall)
            Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                chip(
                    R.string.theme_system,
                    Icons.Filled.BrightnessAuto,
                    settings.theme == ThemeMode.SYSTEM,
                ) { viewModel.setTheme(ThemeMode.SYSTEM) }
                chip(
                    R.string.theme_light,
                    Icons.Filled.LightMode,
                    settings.theme == ThemeMode.LIGHT,
                ) { viewModel.setTheme(ThemeMode.LIGHT) }
                chip(
                    R.string.theme_dark,
                    Icons.Filled.DarkMode,
                    settings.theme == ThemeMode.DARK,
                ) { viewModel.setTheme(ThemeMode.DARK) }
            }
        }
        item {
            Text(stringResource(R.string.settings_language), style = MaterialTheme.typography.titleSmall)
            Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                chip(
                    R.string.language_system,
                    Icons.Filled.Translate,
                    settings.language == LanguageMode.SYSTEM,
                ) {
                    viewModel.setLanguage(LanguageMode.SYSTEM)
                }
                chip(
                    R.string.language_english,
                    Icons.Filled.Translate,
                    settings.language == LanguageMode.ENGLISH,
                ) {
                    viewModel.setLanguage(LanguageMode.ENGLISH)
                }
                chip(
                    R.string.language_arabic,
                    Icons.Filled.Translate,
                    settings.language == LanguageMode.ARABIC,
                ) {
                    viewModel.setLanguage(LanguageMode.ARABIC)
                }
            }
        }
        item { HorizontalDivider(Modifier.padding(vertical = 12.dp)) }
        item { SectionTitle(R.string.settings_behavior, Icons.Filled.Settings) }
        item {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Filled.Wifi,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(12.dp))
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
        item { SectionTitle(R.string.settings_download_engine, Icons.Filled.Settings) }
        item { SwitchRow(stringResource(R.string.settings_aria2c), stringResource(R.string.settings_aria2c_desc), settings.aria2cEnabled, viewModel::setAria2cEnabled) }
        if (smearAvailable) {
            item { SwitchRow(stringResource(R.string.settings_smear), stringResource(R.string.settings_smear_desc), settings.smearEngineEnabled, viewModel::setSmearEngineEnabled) }
        }
        item { SwitchRow(stringResource(R.string.settings_embed_metadata), stringResource(R.string.settings_embed_metadata_desc), settings.embedMetadata, viewModel::setEmbedMetadata) }
        item { SwitchRow(stringResource(R.string.settings_embed_thumbnail), stringResource(R.string.settings_embed_thumbnail_desc), settings.embedThumbnail, viewModel::setEmbedThumbnail) }
        item {
            Column {
                SwitchRow(stringResource(R.string.settings_embed_subtitles), stringResource(R.string.settings_embed_subtitles_desc), settings.embedSubtitles, viewModel::setEmbedSubtitles)
                AnimatedVisibility(
                    visible = settings.embedSubtitles,
                    enter = androidx.compose.animation.expandVertically(
                        animationSpec = androidx.compose.animation.core.spring(
                            dampingRatio = 0.76f,
                            stiffness = 340f,
                        ),
                    ) + androidx.compose.animation.fadeIn(
                        animationSpec = androidx.compose.animation.core.spring(stiffness = 380f),
                    ) + androidx.compose.animation.scaleIn(
                        initialScale = 0.94f,
                        animationSpec = androidx.compose.animation.core.spring(
                            dampingRatio = 0.78f,
                            stiffness = 360f,
                        ),
                    ),
                    exit = androidx.compose.animation.shrinkVertically(
                        animationSpec = androidx.compose.animation.core.spring(
                            dampingRatio = 0.90f,
                            stiffness = 440f,
                        ),
                    ) + androidx.compose.animation.fadeOut(
                        animationSpec = androidx.compose.animation.core.spring(stiffness = 500f),
                    ) + androidx.compose.animation.scaleOut(
                        targetScale = 0.95f,
                        animationSpec = androidx.compose.animation.core.spring(
                            dampingRatio = 0.90f,
                            stiffness = 440f,
                        ),
                    ),
                ) {
                    androidx.compose.material3.OutlinedTextField(
                        value = settings.subtitleLangs,
                        onValueChange = viewModel::setSubtitleLangs,
                        label = { Text(stringResource(R.string.settings_subtitle_langs)) },
                        supportingText = { Text(stringResource(R.string.settings_subtitle_langs_desc)) },
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp),
                        singleLine = true,
                        shape = MaterialTheme.shapes.large,
                    )
                }
            }
        }
        item { HorizontalDivider(Modifier.padding(vertical = 12.dp)) }
        item { SectionTitle(R.string.settings_custom_commands, Icons.Filled.Settings) }
        item {
            val templates by viewModel.commandTemplates.collectAsState()
            val cmdState by viewModel.customCommandState.collectAsState()
            var templateName by remember { mutableStateOf("") }
            var templateText by remember { mutableStateOf("") }
            var runUrl by remember { mutableStateOf("") }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.OutlinedTextField(
                    value = templateName, onValueChange = { templateName = it },
                    label = { Text(stringResource(R.string.settings_custom_command_name)) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true
                )
                Text(
                    text = stringResource(R.string.settings_custom_command_source),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                androidx.compose.material3.OutlinedTextField(
                    value = templateText, onValueChange = { templateText = it },
                    label = { Text(stringResource(R.string.settings_custom_command_template)) },
                    supportingText = { Text(stringResource(R.string.settings_custom_command_hint)) },
                    modifier = Modifier.fillMaxWidth(), minLines = 2
                )
                androidx.compose.material3.OutlinedTextField(
                    value = runUrl, onValueChange = { runUrl = it },
                    label = { Text(stringResource(R.string.settings_custom_command_url)) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.FilledTonalButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = { viewModel.saveCommandTemplate(templateName, templateText) }) {
                        Text(stringResource(R.string.settings_custom_command_save))
                    }
                    androidx.compose.material3.Button(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = { viewModel.runCustomCommand(runUrl, templateText) }, enabled = runUrl.isNotBlank() && templateText.isNotBlank()) {
                        Text(stringResource(R.string.settings_custom_command_run))
                    }
                }
                if (!cmdState.isNullOrBlank()) {
                    Text(cmdState ?: "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                templates.forEach { t ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable { templateName = t.name; templateText = t.template }) {
                            Text(t.name, style = MaterialTheme.typography.titleSmall)
                            Text(t.template, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                        }
                        androidx.compose.material3.TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = { viewModel.deleteCommandTemplate(t.id) }) {
                            Text(stringResource(R.string.settings_custom_command_delete))
                        }
                    }
                }
            }
        }
        item { HorizontalDivider(Modifier.padding(vertical = 12.dp)) }
        item { SectionTitle(R.string.settings_network, Icons.Filled.Public) }
        item {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Filled.Public,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_proxy))
                    Text(
                        stringResource(R.string.settings_proxy_desc),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Switch(
                    checked = settings.proxyEnabled,
                    onCheckedChange = viewModel::setProxyEnabled,
                )
            }
        }
        item {
            // Exit-country block: a liquid accordion, not a hard insert. Previously
            // the whole block popped into the LazyColumn in one frame and shoved
            // every row below it down; now the height springs open and closed.
            AnimatedVisibility(
                visible = settings.proxyEnabled,
                enter = LiquidMotion.accordionEnter(),
                exit = LiquidMotion.accordionExit(),
            ) {
                Column(Modifier.animateContentSize()) {
                    Text(
                        stringResource(R.string.settings_proxy_country),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = settings.proxyCountry == null,
                            onClick = { viewModel.setProxyCountry(null) },
                            label = { Text(stringResource(R.string.proxy_any)) },
                        )
                        ProxyCountries.codes.forEach { code ->
                            FilterChip(
                                selected = settings.proxyCountry == code,
                                onClick = { viewModel.setProxyCountry(code) },
                                label = { Text(ProxyCountries.label(code)) },
                            )
                        }
                    }
                    val status by viewModel.proxyStatus.collectAsState()
                    Text(
                        text = when {
                            status.loading -> stringResource(R.string.proxy_status_loading)
                            status.failed -> stringResource(R.string.proxy_status_failed)
                            else -> stringResource(R.string.proxy_status_count, status.count)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (status.failed) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                }
            }
        }
        item {
            val overlayContext = LocalContext.current
            var canOverlay by remember {
                mutableStateOf(android.provider.Settings.canDrawOverlays(overlayContext))
            }
            androidx.lifecycle.compose.LifecycleEventEffect(
                event = androidx.lifecycle.Lifecycle.Event.ON_RESUME,
            ) {
                canOverlay = android.provider.Settings.canDrawOverlays(overlayContext)
            }
            Text(
                stringResource(R.string.settings_overlay_title),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(
                stringResource(R.string.settings_overlay_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            androidx.compose.material3.Button(
                onClick = {
                    runCatching {
                        overlayContext.startActivity(
                            android.content.Intent(
                                android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                android.net.Uri.parse("package:" + overlayContext.packageName),
                            )
                        )
                    }
                },
                enabled = !canOverlay,
                shapes = androidx.compose.material3.ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    stringResource(
                        if (canOverlay) R.string.settings_overlay_granted
                        else R.string.settings_overlay_grant
                    )
                )
            }
        }
        item { HorizontalDivider(Modifier.padding(vertical = 12.dp)) }
        item { SectionTitle(R.string.settings_browser_privacy, Icons.Filled.Public) }
        item {
            Text(
                stringResource(R.string.clear_browser_data_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            androidx.compose.material3.Button(
                onClick = { showClearBrowserConfirm = true },
                shapes = androidx.compose.material3.ButtonDefaults.shapes(),
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.clear_browser_data))
            }
        }
        item { HorizontalDivider(Modifier.padding(vertical = 12.dp)) }
        item { SectionTitle(R.string.settings_about, Icons.Filled.Info) }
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
                Row(
                    modifier = Modifier.padding(top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Filled.BugReport,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(R.string.settings_last_crash),
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
                Text(crash, style = MaterialTheme.typography.bodySmall)
            }
        }
        item {
            val context = LocalContext.current
            SectionTitle(R.string.settings_developer, Icons.Filled.Settings)
            ElevatedCard(shape = MaterialTheme.shapes.extraLarge) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.Info,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "KarBer",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.settings_developer_name),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    val githubUrl = "https://github.com/Nightjar-source"
                    val noBrowserText = stringResource(R.string.no_source_link)
                    androidx.compose.material3.OutlinedButton(
                        onClick = {
                            val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(githubUrl))
                            runCatching { context.startActivity(intent) }
                                .onFailure {
                                    com.karrar.downloadmanager.core.designsystem.AppNotices.show(noBrowserText)
                                }
                        },
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("GitHub")
                    }
                }
            }
        }
    }

    FloatingTopBar(
        title = stringResource(R.string.settings_title),
        modifier = Modifier.align(Alignment.TopCenter),
    )

    if (showClearBrowserConfirm) {
        val historyOnlyDoneText = stringResource(R.string.clear_browser_history_only_done)
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showClearBrowserConfirm = false },
            title = {
                Text(
                    text = stringResource(R.string.clear_browser_data_confirm_title),
                    style = MaterialTheme.typography.headlineSmall.centered(),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = stringResource(R.string.clear_browser_data_confirm_text),
                        style = MaterialTheme.typography.bodyMedium.centered(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(16.dp))
                    // Deleting the links alone keeps every session signed in, so
                    // it is a separate choice instead of a side effect of "all".
                    androidx.compose.material3.FilledTonalButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), 
                        onClick = {
                            viewModel.clearBrowserHistoryOnly()
                            showClearBrowserConfirm = false
                            com.karrar.downloadmanager.core.designsystem.AppNotices.show(historyOnlyDoneText)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.clear_browser_history_only))
                    }
                }
            },
            confirmButton = {
                androidx.compose.material3.Button(
                    onClick = {
                        viewModel.clearBrowserHistoryAndLogins()
                        showClearBrowserConfirm = false
                        com.karrar.downloadmanager.core.designsystem.AppNotices.show(clearDoneText)
                    },
                    shapes = androidx.compose.material3.ButtonDefaults.shapes(),
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) { Text(stringResource(R.string.clear_browser_data_confirm)) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = { showClearBrowserConfirm = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
    }
}

@Composable
private fun SectionTitle(label: Int, icon: ImageVector) {
    Row(
        modifier = Modifier.padding(bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(22.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            stringResource(label),
            style = MaterialTheme.typography.headlineSmall,
        )
    }
}

@Composable
private fun chip(
    label: Int,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(stringResource(label)) },
        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) },
    )
}

@Composable
private fun SwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title)
            Text(description, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

