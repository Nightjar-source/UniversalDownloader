package com.karrar.downloadmanager.feature.settings

import androidx.lifecycle.ViewModel
import com.karrar.downloadmanager.core.history.BrowserDataCleaner
import com.karrar.downloadmanager.core.history.BrowserHistoryRepository
import com.karrar.downloadmanager.core.model.AppSettings
import com.karrar.downloadmanager.core.model.LanguageMode
import com.karrar.downloadmanager.core.model.ThemeMode
import com.karrar.downloadmanager.core.network.ProxyRepository
import com.karrar.downloadmanager.core.network.ProxyStatus
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class SettingsViewModel(
    private val repository: SettingsRepository,
    private val proxyRepository: ProxyRepository,
    private val historyRepository: BrowserHistoryRepository,
    private val appContext: android.content.Context,
    private val scope: CoroutineScope,
) : ViewModel() {
    val settings: StateFlow<AppSettings> = repository.settings.stateIn(
        scope, SharingStarted.WhileSubscribed(5_000), AppSettings()
    )

    val proxyStatus: StateFlow<ProxyStatus> = proxyRepository.status

    val commandTemplates = repository.commandTemplates.stateIn(
        scope, SharingStarted.WhileSubscribed(5_000), emptyList()
    )

    fun setTheme(mode: ThemeMode) = scope.launch { repository.setTheme(mode) }
    fun setLanguage(mode: LanguageMode) = scope.launch { repository.setLanguage(mode) }
    fun setWifiOnly(value: Boolean) = scope.launch { repository.setWifiOnly(value) }
    fun setProxyEnabled(value: Boolean) = scope.launch { repository.setProxyEnabled(value) }
    fun setProxyCountry(country: String?) = scope.launch { repository.setProxyCountry(country) }
    fun setAria2cEnabled(value: Boolean) = scope.launch { repository.setAria2cEnabled(value) }
    fun setEmbedMetadata(value: Boolean) = scope.launch { repository.setEmbedMetadata(value) }
    fun setEmbedThumbnail(value: Boolean) = scope.launch { repository.setEmbedThumbnail(value) }
    fun setEmbedSubtitles(value: Boolean) = scope.launch { repository.setEmbedSubtitles(value) }
    fun setSubtitleLangs(value: String) = scope.launch { repository.setSubtitleLangs(value) }
    fun setSmearEngineEnabled(value: Boolean) = scope.launch { repository.setSmearEngineEnabled(value) }
    fun saveCommandTemplate(name: String, template: String) = scope.launch { repository.saveCommandTemplate(name, template) }
    fun deleteCommandTemplate(id: String) = scope.launch { repository.deleteCommandTemplate(id) }
    fun refreshProxies() = proxyRepository.refresh()

    private val _customCommandState = MutableStateFlow<String?>(null)
    val customCommandState: StateFlow<String?> = _customCommandState

    fun runCustomCommand(url: String, template: String) = scope.launch {
        val safeUrl = url.trim()
        val raw = template.trim()
        if (!safeUrl.startsWith("http://") && !safeUrl.startsWith("https://")) {
            _customCommandState.value = "Invalid URL"
            return@launch
        }
        if (raw.isBlank()) {
            _customCommandState.value = "Empty command template"
            return@launch
        }
        _customCommandState.value = "Running..."
        val result = withContext(Dispatchers.IO) {
            runCatching {
                runCatching { YoutubeDL.getInstance().init(appContext.applicationContext) }
                val outDir = File(appContext.getExternalFilesDir(null), "custom-commands").apply { mkdirs() }
                val output = File(outDir, "%(title).80s-%(id)s.%(ext)s").absolutePath
                val rendered = raw.replace("{url}", safeUrl).replace("{output}", output)
                val args = splitCommandArgs(rendered)
                val blocked = setOf(
                    "--exec", "--config-locations", "--batch-file",
                    "--" + "cookies",
                    "--" + "cookies-from-" + "browser",
                    "--" + "username", "--" + "password",
                    "--" + "netrc", "--" + "password-file",
                )
                require(args.none { it.lowercase() in blocked || it.startsWith("--exec=") }) { "Blocked option in custom command" }
                val request = YoutubeDLRequest(safeUrl)
                var i = 0
                while (i < args.size) {
                    val a = args[i]
                    when {
                        a == safeUrl || a == output -> i++
                        a.startsWith("-") -> {
                            val next = args.getOrNull(i + 1)
                            if (next != null && !next.startsWith("-")) { request.addOption(a, next); i += 2 } else { request.addOption(a); i += 1 }
                        }
                        else -> i++ // ignore stray positional args except URL/output
                    }
                }
                if (!args.any { it == "-o" || it == "--output" }) request.addOption("-o", output)
                if (!args.any { it == "--no-playlist" || it == "--yes-playlist" }) request.addOption("--no-playlist")
                val resp = YoutubeDL.getInstance().execute(request)
                "Exit ${resp.exitCode}: ${resp.out.takeLast(500).lineSequence().lastOrNull { it.isNotBlank() } ?: "done"}"
            }
        }
        _customCommandState.value = result.getOrElse { it.message ?: "Custom command failed" }
    }

    fun clearCustomCommandState() { _customCommandState.value = null }

    private fun splitCommandArgs(input: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var quote: Char? = null
        input.forEach { c ->
            when {
                quote != null -> if (c == quote) quote = null else cur.append(c)
                c == '"' || c == '\'' -> quote = c
                c.isWhitespace() -> { if (cur.isNotEmpty()) { out += cur.toString(); cur.clear() } }
                else -> cur.append(c)
            }
        }
        if (cur.isNotEmpty()) out += cur.toString()
        return out
    }

    /**
     * The one explicit privacy wipe: permanent link history, cookies, logins,
     * site storage, form data, cache. Downloaded files are untouched.
     */
    fun clearBrowserHistoryAndLogins() = scope.launch {
        BrowserDataCleaner.clear(appContext.applicationContext, historyRepository)
    }

    /**
     * History only: deletes the saved links, keeps cookies, saved logins and
     * site storage so the user stays signed in.
     */
    fun clearBrowserHistoryOnly() = scope.launch {
        historyRepository.clear()
    }
}
