package com.karrar.downloadmanager.feature.settings

import androidx.lifecycle.ViewModel
import com.karrar.downloadmanager.core.model.AppSettings
import com.karrar.downloadmanager.core.model.LanguageMode
import com.karrar.downloadmanager.core.model.ThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val repository: SettingsRepository,
    private val scope: CoroutineScope,
) : ViewModel() {
    val settings: StateFlow<AppSettings> = repository.settings.stateIn(
        scope, SharingStarted.WhileSubscribed(5_000), AppSettings()
    )

    fun setTheme(mode: ThemeMode) = scope.launch { repository.setTheme(mode) }
    fun setLanguage(mode: LanguageMode) = scope.launch { repository.setLanguage(mode) }
    fun setWifiOnly(value: Boolean) = scope.launch { repository.setWifiOnly(value) }
}
