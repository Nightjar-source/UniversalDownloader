package com.universaldownloader

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.universaldownloader.core.designsystem.OfflineBanner
import com.universaldownloader.core.network.NetworkMonitor
import com.universaldownloader.feature.download.DownloadsScreen
import com.universaldownloader.feature.home.HomeScreen
import com.universaldownloader.feature.library.LibraryScreen
import com.universaldownloader.feature.player.PlayerScreen
import com.universaldownloader.feature.settings.SettingsScreen
import com.universaldownloader.platform.adapters.PlatformSupportDialog

@Composable
fun AppRoot(
    container: AppContainer,
    modifier: Modifier = Modifier,
    onRequestNotifications: () -> Unit,
) {
    val route by container.mainViewModel.route.collectAsState()
    val network by container.networkMonitor.status.collectAsState(
        NetworkMonitor.Status(online = true, onWifi = true, onMetered = false)
    )
    val showPlatforms by container.mainViewModel.showPlatforms.collectAsState()

    BackHandler { container.mainViewModel.onBack() }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val expanded = maxWidth >= 840.dp
        Row(Modifier.fillMaxSize()) {
            if (expanded) {
                NavigationRail {
                    railItem(Route.HOME, Icons.Filled.Home, R.string.nav_home, route, container.mainViewModel)
                    railItem(Route.DOWNLOADS, Icons.Filled.Download, R.string.nav_downloads, route, container.mainViewModel)
                    railItem(Route.LIBRARY, Icons.Filled.VideoLibrary, R.string.nav_library, route, container.mainViewModel)
                    railItem(Route.SETTINGS, Icons.Filled.Settings, R.string.nav_settings, route, container.mainViewModel)
                }
                Spacer(Modifier.width(8.dp))
            }

            Scaffold(
                modifier = Modifier.weight(1f),
                bottomBar = {
                    if (!expanded) {
                        NavigationBar {
                            barItem(Route.HOME, Icons.Filled.Home, R.string.nav_home, route, container.mainViewModel)
                            barItem(Route.DOWNLOADS, Icons.Filled.Download, R.string.nav_downloads, route, container.mainViewModel)
                            barItem(Route.LIBRARY, Icons.Filled.VideoLibrary, R.string.nav_library, route, container.mainViewModel)
                            barItem(Route.SETTINGS, Icons.Filled.Settings, R.string.nav_settings, route, container.mainViewModel)
                        }
                    }
                }
            ) { padding ->
                Column(Modifier.fillMaxSize().padding(padding)) {
                    if (!network.online) OfflineBanner(Modifier.fillMaxWidth())
                    when (route) {
                        Route.HOME -> HomeScreen(
                            viewModel = container.homeViewModel,
                            onShowPlatforms = { container.mainViewModel.setShowPlatforms(true) },
                        )
                        Route.DOWNLOADS -> DownloadsScreen(
                            viewModel = container.downloadsViewModel,
                            onRequestNotifications = onRequestNotifications,
                        )
                        Route.LIBRARY -> LibraryScreen(
                            viewModel = container.libraryViewModel,
                            onOpen = { container.mainViewModel.play(it) },
                        )
                        Route.PLAYER -> PlayerScreen(
                            item = container.mainViewModel.selected.collectAsState().value,
                            onBack = { container.mainViewModel.onBack() },
                        )
                        Route.SETTINGS -> SettingsScreen(viewModel = container.settingsViewModel)
                    }
                }
            }
        }
    }

    if (showPlatforms) {
        PlatformSupportDialog(
            capabilities = container.registry.capabilities(),
            onDismiss = { container.mainViewModel.setShowPlatforms(false) },
        )
    }
}

@Composable
private fun barItem(
    target: Route,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: Int,
    current: Route,
    main: MainViewModel,
) {
    NavigationBarItem(
        selected = current == target,
        onClick = { main.navigate(target) },
        icon = { Icon(icon, contentDescription = null) },
        label = { Text(stringResource(label)) },
    )
}

@Composable
private fun railItem(
    target: Route,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: Int,
    current: Route,
    main: MainViewModel,
) {
    NavigationRailItem(
        selected = current == target,
        onClick = { main.navigate(target) },
        icon = { Icon(icon, contentDescription = null) },
        label = { Text(stringResource(label)) },
    )
}
