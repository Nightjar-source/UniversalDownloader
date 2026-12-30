package com.karrar.downloadmanager.feature.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.karrar.downloadmanager.core.model.AppSettings
import com.karrar.downloadmanager.core.model.LanguageMode
import com.karrar.downloadmanager.core.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.settingsDataStore by preferencesDataStore(name = "settings")

data class CommandTemplate(val id: String, val name: String, val template: String)

class SettingsRepository(private val context: Context) {
    private val themeKey = stringPreferencesKey("theme")
    private val languageKey = stringPreferencesKey("language")
    // v2 key: 1.1.0 shipped with Wi-Fi-only enabled by default and persisted
    // `wifi_only=true`, so reusing that key would keep every download on mobile
    // data failing after the upgrade. The new default is off.
    private val wifiOnlyKey = booleanPreferencesKey("wifi_only_v2")
    private val proxyEnabledKey = booleanPreferencesKey("proxy_enabled")
    private val proxyCountryKey = stringPreferencesKey("proxy_country")
    private val aria2cEnabledKey = booleanPreferencesKey("aria2c_enabled")
    private val embedMetadataKey = booleanPreferencesKey("embed_metadata")
    private val embedThumbnailKey = booleanPreferencesKey("embed_thumbnail")
    private val embedSubtitlesKey = booleanPreferencesKey("embed_subtitles")
    private val smearEngineEnabledKey = booleanPreferencesKey("smear_engine_enabled")
    private val subtitleLangsKey = stringPreferencesKey("subtitle_langs")
    private val commandTemplatesKey = stringPreferencesKey("command_templates_json")

    val settings: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            theme = runCatching { ThemeMode.valueOf(prefs[themeKey] ?: "") }
                .getOrDefault(ThemeMode.SYSTEM),
            language = runCatching { LanguageMode.valueOf(prefs[languageKey] ?: "") }
                .getOrDefault(LanguageMode.SYSTEM),
            wifiOnly = prefs[wifiOnlyKey] ?: false,
            // Helper proxies are on out of the box; an explicit "off" from a
            // previous session is respected (the key is stored, not defaulted).
            proxyEnabled = prefs[proxyEnabledKey] ?: true,
            proxyCountry = prefs[proxyCountryKey]?.takeIf { it.length == 2 },
            aria2cEnabled = prefs[aria2cEnabledKey] ?: true,
            embedMetadata = prefs[embedMetadataKey] ?: true,
            embedThumbnail = prefs[embedThumbnailKey] ?: true,
            embedSubtitles = prefs[embedSubtitlesKey] ?: false,
            smearEngineEnabled = prefs[smearEngineEnabledKey] ?: true,
            subtitleLangs = prefs[subtitleLangsKey]?.takeIf { it.isNotBlank() } ?: "en,ar",
        )
    }

    suspend fun setTheme(mode: ThemeMode) = context.settingsDataStore.edit { it[themeKey] = mode.name }
    suspend fun setLanguage(mode: LanguageMode) = context.settingsDataStore.edit { it[languageKey] = mode.name }
    suspend fun setWifiOnly(value: Boolean) = context.settingsDataStore.edit { it[wifiOnlyKey] = value }

    suspend fun setProxyEnabled(value: Boolean) =
        context.settingsDataStore.edit { it[proxyEnabledKey] = value }

    suspend fun setProxyCountry(country: String?) = context.settingsDataStore.edit { prefs ->
        if (country == null) prefs.remove(proxyCountryKey) else prefs[proxyCountryKey] = country
    }

    suspend fun setAria2cEnabled(value: Boolean) = context.settingsDataStore.edit { it[aria2cEnabledKey] = value }
    suspend fun setEmbedMetadata(value: Boolean) = context.settingsDataStore.edit { it[embedMetadataKey] = value }
    suspend fun setEmbedThumbnail(value: Boolean) = context.settingsDataStore.edit { it[embedThumbnailKey] = value }
    suspend fun setEmbedSubtitles(value: Boolean) = context.settingsDataStore.edit { it[embedSubtitlesKey] = value }
    suspend fun setSmearEngineEnabled(value: Boolean) = context.settingsDataStore.edit { it[smearEngineEnabledKey] = value }
    suspend fun setSubtitleLangs(value: String) = context.settingsDataStore.edit { it[subtitleLangsKey] = value.trim().ifBlank { "all" } }

    val commandTemplates: Flow<List<CommandTemplate>> = context.settingsDataStore.data.map { prefs ->
        decodeTemplates(prefs[commandTemplatesKey])
    }

    suspend fun saveCommandTemplate(name: String, template: String) {
        val cleanName = name.trim().ifBlank { "Template" }
        val cleanTemplate = template.trim()
        if (cleanTemplate.isBlank()) return
        context.settingsDataStore.edit { prefs ->
            val list = decodeTemplates(prefs[commandTemplatesKey]).toMutableList()
            list.removeAll { it.template == cleanTemplate && it.name == cleanName }
            list.add(0, CommandTemplate(id = System.currentTimeMillis().toString(), name = cleanName, template = cleanTemplate))
            prefs[commandTemplatesKey] = encodeTemplates(list.take(20))
        }
    }

    suspend fun deleteCommandTemplate(id: String) {
        context.settingsDataStore.edit { prefs ->
            val list = decodeTemplates(prefs[commandTemplatesKey]).filterNot { it.id == id }
            prefs[commandTemplatesKey] = encodeTemplates(list)
        }
    }

    private fun encodeTemplates(list: List<CommandTemplate>): String {
        val arr = JSONArray()
        list.forEach { t ->
            arr.put(JSONObject().put("id", t.id).put("name", t.name).put("template", t.template))
        }
        return arr.toString()
    }

    private fun decodeTemplates(raw: String?): List<CommandTemplate> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val template = o.optString("template").trim()
                    if (template.isBlank()) continue
                    add(
                        CommandTemplate(
                            id = o.optString("id").ifBlank { i.toString() },
                            name = o.optString("name").ifBlank { "Template" },
                            template = template,
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
