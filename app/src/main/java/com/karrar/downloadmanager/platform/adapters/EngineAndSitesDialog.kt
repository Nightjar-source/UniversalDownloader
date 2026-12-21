package com.karrar.downloadmanager.platform.adapters

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import com.karrar.downloadmanager.core.designsystem.centered
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.karrar.downloadmanager.R
import com.karrar.downloadmanager.core.model.AppError
import com.karrar.downloadmanager.core.model.Outcome
import com.karrar.downloadmanager.core.model.PlatformCapabilities
import com.karrar.downloadmanager.core.model.SupportStatus
import kotlinx.coroutines.launch

/**
 * Replaces the old static "platform support" table. It reports the engine that
 * is actually installed, can print the engine's own extractor list (a real
 * `--list-extractors` run), and offers a user-confirmed update from the
 * extractor's official release feed. No number here is hard-coded.
 */
@Composable
fun EngineAndSitesDialog(
    engine: YtDlpAdapter?,
    capabilities: List<PlatformCapabilities>,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var version by remember { mutableStateOf<String?>(null) }
    var sites by remember { mutableStateOf<List<String>?>(null) }
    var loadingSites by remember { mutableStateOf(false) }
    var updating by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var updateError by remember { mutableStateOf<String?>(null) }
    val updateDoneMsg = stringResource(R.string.engine_update_done)
    val updateAlreadyMsg = stringResource(R.string.engine_update_already)
    var query by remember { mutableStateOf("") }
    var confirmUpdate by remember { mutableStateOf(false) }

    LaunchedEffect(engine) {
        version = engine?.versionName()
    }

    val filtered = remember(sites, query) {
        val all = sites.orEmpty()
        if (query.isBlank()) all else all.filter { it.contains(query.trim(), ignoreCase = true) }
    }
    val usableExtractors = capabilities.count {
        it.extractionCapable && it.status != SupportStatus.DISABLED &&
            it.status != SupportStatus.UNAVAILABLE
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.engine_dialog_title),
                style = MaterialTheme.typography.headlineSmall.centered(),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        text = {
            Column {
                Text(
                    text = version?.let { stringResource(R.string.engine_version, it) }
                        ?: stringResource(R.string.engine_version_unknown),
                    style = MaterialTheme.typography.titleSmall,
                )
                val initError = engine?.initializationError
                if (version == null && !initError.isNullOrBlank()) {
                    val clipboard = LocalClipboardManager.current
                    Row(verticalAlignment = androidx.compose.ui.Alignment.Top) {
                        Text(
                            text = initError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), 
                            onClick = { clipboard.setText(AnnotatedString(initError)) },
    
                        ) {
                            Icon(
                                Icons.Filled.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(R.string.error_copy),
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
                Text(
                    text = stringResource(R.string.engine_status_experimental),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(
                        R.string.engine_app_version,
                        com.karrar.downloadmanager.BuildConfig.VERSION_NAME,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                // Stacked full-width actions: two Arabic labels side by side used
                // to squeeze into unreadable stumps inside a dialog.
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), 
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            if (engine == null) {
                                errorText = "engine unavailable"
                                return@OutlinedButton
                            }
                            loadingSites = true
                            errorText = null
                            scope.launch {
                                when (val result = engine.supportedSites()) {
                                    is Outcome.Success -> sites = result.value
                                    is Outcome.Failure -> errorText = failureText(result.error)
                                }
                                loadingSites = false
                            }
                        },
                        enabled = !loadingSites,

                    ) {
                        Icon(
                            Icons.Filled.Public,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.engine_load_sites),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    OutlinedButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), 
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { confirmUpdate = true },
                        enabled = !updating,

                    ) {
                        Icon(
                            Icons.Filled.SystemUpdateAlt,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.engine_update),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }

                if (loadingSites || updating) {
                    Row(
                        modifier = Modifier.padding(top = 10.dp),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    ) {
                        // A square box, not just a height: a 40dp-wide indicator
                        // used to run into the label.
                        LoadingIndicator(Modifier.size(18.dp))
                        Text(
                            text = stringResource(
                                if (updating) R.string.engine_update_running
                                else R.string.engine_sites_loading
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 8.dp),
                        )
                    }
                }

                message?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                errorText?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                updateError?.let {
                    Text(
                        stringResource(R.string.engine_update_failed, it),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }

                sites?.let { all ->
                    Spacer(Modifier.height(10.dp))
                    Text(
                        stringResource(R.string.engine_sites_count, all.size),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text(stringResource(R.string.engine_sites_filter)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 240.dp)
                            .padding(top = 6.dp),
                    ) {
                        items(filtered, key = { it }) { site ->
                            Text(
                                site,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text(
                    stringResource(
                        R.string.engine_catalogue_summary,
                        capabilities.size,
                        usableExtractors,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(R.string.engine_direct_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = onDismiss) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Text(stringResource(R.string.close), maxLines = 1, softWrap = false)
            }
        },
    )

    if (confirmUpdate) {
        AlertDialog(
            onDismissRequest = { confirmUpdate = false },
            title = {
                Text(
                    text = stringResource(R.string.engine_update_confirm_title),
                    style = MaterialTheme.typography.headlineSmall.centered(),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.engine_update_confirm_text),
                    style = MaterialTheme.typography.bodyMedium.centered(),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), 
                    onClick = {
                        confirmUpdate = false
                        if (engine == null) return@TextButton
                        updating = true
                        message = null
                        errorText = null
                        updateError = null
                        scope.launch {
                            when (val result = engine.updateEngine()) {
                                is Outcome.Success -> {
                                    message = if (result.value == "ALREADY_UP_TO_DATE") {
                                        updateAlreadyMsg
                                    } else {
                                        updateDoneMsg
                                    }
                                    version = engine.versionName()
                                }
                                is Outcome.Failure -> {
                                    // `stringResource` cannot run inside a
                                    // coroutine; render the template in
                                    // composition with this reason as argument.
                                    updateError = failureText(result.error)
                                }
                            }
                            updating = false
                        }
                    },
                ) {
                    Icon(
                        Icons.Filled.SystemUpdateAlt,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(stringResource(R.string.engine_update), maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = { confirmUpdate = false }) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(stringResource(R.string.cancel), maxLines = 1, softWrap = false)
                }
            },
        )
    }
}

private fun failureText(error: AppError): String = when (error) {
    is AppError.Engine -> error.reason
    is AppError.Message -> error.text
    is AppError.Http -> "HTTP ${error.code}"
    else -> error.toString()
}
