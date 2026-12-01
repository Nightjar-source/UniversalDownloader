package com.universaldownloader

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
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

private data class NavTarget(val route: Route, val icon: ImageVector, val label: Int)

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

    val targets = listOf(
        NavTarget(Route.HOME, Icons.Filled.Home, R.string.nav_home),
        NavTarget(Route.DOWNLOADS, Icons.Filled.Download, R.string.nav_downloads),
        NavTarget(Route.LIBRARY, Icons.Filled.VideoLibrary, R.string.nav_library),
        NavTarget(Route.SETTINGS, Icons.Filled.Settings, R.string.nav_settings),
    )

    BoxWithConstraints(modifier.fillMaxSize()) {
        val expanded = maxWidth >= 840.dp
        Row(Modifier.fillMaxSize()) {
            if (expanded) {
                NavigationRailColumn(targets, route, container.mainViewModel)
                Spacer(Modifier.width(8.dp))
            }
            Scaffold(
                modifier = Modifier.weight(1f),
                bottomBar = {
                    if (!expanded) CompactNavigationBar(targets, route, container.mainViewModel)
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
private fun CompactNavigationBar(targets: List<NavTarget>, current: Route, main: MainViewModel) {
    // Material 3 Expressive floating navigation bar: detached, rounded, elevated,
    // inset-safe, with side + bottom margins rather than a flush full-width bar.
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            targets.forEach { target ->
                NavItem(target, current == target.route, main, compact = true)
            }
        }
    }
}

@Composable
private fun NavigationRailColumn(targets: List<NavTarget>, current: Route, main: MainViewModel) {
    Surface(tonalElevation = 3.dp) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            targets.forEach { target ->
                NavItem(target, current == target.route, main, compact = false)
            }
        }
    }
}

@Composable
private fun NavItem(target: NavTarget, selected: Boolean, main: MainViewModel, compact: Boolean) {
    val tint = if (selected) MaterialTheme.colorScheme.primary
    else MaterialTheme.colorScheme.onSurfaceVariant
    @Composable
    fun ItemContent() {
        Icon(target.icon, contentDescription = null, tint = tint)
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(target.label),
            style = MaterialTheme.typography.labelSmall,
            color = tint,
        )
    }
    if (compact) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .clickable { main.navigate(target.route) }
                .padding(horizontal = 12.dp, vertical = 4.dp),
            content = { ItemContent() },
        )
    } else {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .width(80.dp)
                .clickable { main.navigate(target.route) }
                .padding(vertical = 10.dp),
            content = { ItemContent() },
        )
    }
}
