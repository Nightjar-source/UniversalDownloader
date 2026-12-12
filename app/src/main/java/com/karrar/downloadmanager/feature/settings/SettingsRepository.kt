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

private val Context.settingsDataStore by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {
    private val themeKey = stringPreferencesKey("theme")
    private val languageKey = stringPreferencesKey("language")
    // v2 key: 1.1.0 shipped with Wi-Fi-only enabled by default and persisted
    // `wifi_only=true`, so reusing that key would keep every download on mobile
    // data failing after the upgrade. The new default is off.
    private val wifiOnlyKey = booleanPreferencesKey("wifi_only_v2")
    private val proxyEnabledKey = booleanPreferencesKey("proxy_enabled")
    private val proxyCountryKey = stringPreferencesKey("proxy_country")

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
}
