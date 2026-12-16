package com.karrar.downloadmanager

import androidx.lifecycle.ViewModel
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import com.karrar.downloadmanager.core.model.LibraryItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Type-safe destinations for Navigation 3. Every key implements
 * [androidx.navigation3.runtime.NavKey], which is what [NavBackStack] stores.
 */
sealed interface AppNavKey : NavKey {
    data object Home : AppNavKey
    data object Downloads : AppNavKey
    data object Library : AppNavKey
    data object Settings : AppNavKey
    data object History : AppNavKey
    data class Player(val item: LibraryItem) : AppNavKey
    data class Browser(val url: String) : AppNavKey
}

enum class Route { HOME, DOWNLOADS, LIBRARY, PLAYER, SETTINGS, BROWSER, HISTORY }

fun AppNavKey.toRoute(): Route = when (this) {
    is AppNavKey.Home -> Route.HOME
    is AppNavKey.Downloads -> Route.DOWNLOADS
    is AppNavKey.Library -> Route.LIBRARY
    is AppNavKey.Settings -> Route.SETTINGS
    is AppNavKey.History -> Route.HISTORY
    is AppNavKey.Player -> Route.PLAYER
    is AppNavKey.Browser -> Route.BROWSER
}

/**
 * Holds the single source of truth for navigation: a Navigation 3
 * [NavBackStack] of [AppNavKey]s. The stack is a Compose snapshot state object,
 * so [AppRoot] recomposes whenever it changes.
 */
class MainViewModel : ViewModel() {
    val backStack: NavBackStack<AppNavKey> = NavBackStack(AppNavKey.Home)

    private val _showPlatforms = MutableStateFlow(false)
    val showPlatforms: StateFlow<Boolean> = _showPlatforms.asStateFlow()

    /**
     * Selects a top-level tab. Home always stays as the stack root, so Back from
     * Downloads / Library / Settings returns Home and only a second Back leaves
     * the app, which is the sequence the user asked for.
     */
    fun navigate(route: Route) {
        val key = when (route) {
            Route.HOME -> AppNavKey.Home
            Route.DOWNLOADS -> AppNavKey.Downloads
            Route.LIBRARY -> AppNavKey.Library
            Route.SETTINGS -> AppNavKey.Settings
            Route.PLAYER, Route.BROWSER, Route.HISTORY -> null
        } ?: return
        // Drop everything above Home, never Home itself.
        while (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
        if (backStack.isEmpty()) backStack.add(AppNavKey.Home)
        if (key != AppNavKey.Home) backStack.add(key)
    }

    fun openBrowser(url: String) {
        backStack.add(AppNavKey.Browser(url))
    }

    /** Opens the standalone link history above the current screen. */
    fun openHistory() {
        if (backStack.lastOrNull() is AppNavKey.History) return
        backStack.add(AppNavKey.History)
    }

    fun play(item: LibraryItem) {
        backStack.add(AppNavKey.Player(item))
    }

    /** Pops one destination; returns false when the app should handle back itself. */
    fun popBack(): Boolean {
        if (backStack.size <= 1) return false
        backStack.removeAt(backStack.lastIndex)
        return true
    }

    fun setShowPlatforms(value: Boolean) {
        _showPlatforms.value = value
    }
}
