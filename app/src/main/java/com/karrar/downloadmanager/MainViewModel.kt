package com.karrar.downloadmanager

import androidx.lifecycle.ViewModel
import com.karrar.downloadmanager.core.model.LibraryItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class Route { HOME, DOWNLOADS, LIBRARY, PLAYER, SETTINGS, BROWSER }

class MainViewModel : ViewModel() {
    private val _route = MutableStateFlow(Route.HOME)
    val route: StateFlow<Route> = _route.asStateFlow()

    private val _selected = MutableStateFlow<LibraryItem?>(null)
    val selected: StateFlow<LibraryItem?> = _selected.asStateFlow()

    private val _showPlatforms = MutableStateFlow(false)
    val showPlatforms: StateFlow<Boolean> = _showPlatforms.asStateFlow()

    private val _browserUrl = MutableStateFlow("")
    val browserUrl: StateFlow<String> = _browserUrl.asStateFlow()

    fun navigate(route: Route) { _route.value = route }

    fun openBrowser(url: String) {
        _browserUrl.value = url
        _route.value = Route.BROWSER
    }

    fun play(item: LibraryItem) {
        _selected.value = item
        _route.value = Route.PLAYER
    }

    fun setShowPlatforms(value: Boolean) { _showPlatforms.value = value }

    fun onBack(): Boolean {
        if (_route.value == Route.BROWSER) {
            _route.value = Route.HOME
            return true
        }
        if (_route.value == Route.PLAYER) {
            _route.value = Route.LIBRARY
            return true
        }
        if (_showPlatforms.value) {
            _showPlatforms.value = false
            return true
        }
        if (_route.value != Route.HOME) {
            _route.value = Route.HOME
            return true
        }
        return false
    }
}
