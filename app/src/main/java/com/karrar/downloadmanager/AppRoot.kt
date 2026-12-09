package com.karrar.downloadmanager

import androidx.compose.animation.core.spring
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.material3.WideNavigationRailValue
import androidx.compose.material3.rememberWideNavigationRailState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import com.karrar.downloadmanager.core.designsystem.LayoutPane
import com.karrar.downloadmanager.core.designsystem.OfflineBanner
import com.karrar.downloadmanager.core.designsystem.capsContentWidth
import com.karrar.downloadmanager.core.designsystem.rememberLayoutPane
import com.karrar.downloadmanager.core.designsystem.rememberNavigationRailVisible
import com.karrar.downloadmanager.core.network.NetworkMonitor
import com.karrar.downloadmanager.feature.browser.BrowserScreen
import com.karrar.downloadmanager.feature.download.DownloadsScreen
import com.karrar.downloadmanager.feature.home.HomeScreen
import com.karrar.downloadmanager.feature.library.LibraryScreen
import com.karrar.downloadmanager.feature.player.PlayerScreen
import com.karrar.downloadmanager.feature.settings.SettingsScreen
import com.karrar.downloadmanager.platform.adapters.EngineAndSitesDialog
import kotlinx.coroutines.launch

private data class NavTarget(val route: Route, val icon: ImageVector, val label: Int)

/**
 * Entry metadata understood by [NavDisplay]: it lets the display tell a lateral
 * tab switch (cross-fade) apart from a forward push (shared-axis slide).
 */
private const val TRANSITION_KIND = "karrar.transition"
private const val TRANSITION_TAB = "tab"
private val TAB_METADATA: Map<String, Any> = mapOf(TRANSITION_KIND to TRANSITION_TAB)

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalLayoutApi::class,
)
@Composable
fun AppRoot(
    container: AppContainer,
    modifier: Modifier = Modifier,
    onRequestNotifications: () -> Unit,
) {
    val backStack = container.mainViewModel.backStack
    // Reading the snapshot-backed back stack in composition keeps the chrome in
    // sync with Navigation 3 without a second source of truth.
    val currentRoute = (backStack.lastOrNull() ?: AppNavKey.Home).toRoute()
    var playerFullscreen by rememberSaveable { mutableStateOf(false) }

    val network by container.networkMonitor.status.collectAsState(
        NetworkMonitor.Status(online = true, onWifi = true, onMetered = false)
    )
    val showPlatforms by container.mainViewModel.showPlatforms.collectAsState()

    val targets = listOf(
        NavTarget(Route.HOME, Icons.Filled.Home, R.string.nav_home),
        NavTarget(Route.DOWNLOADS, Icons.Filled.Download, R.string.nav_downloads),
        NavTarget(Route.LIBRARY, Icons.Filled.VideoLibrary, R.string.nav_library),
        NavTarget(Route.SETTINGS, Icons.Filled.Settings, R.string.nav_settings),
    )

    val pane = rememberLayoutPane()
    val usesRail = rememberNavigationRailVisible()
    val isDetailRoute = currentRoute == Route.PLAYER || currentRoute == Route.BROWSER
    val imeVisible = WindowInsets.isImeVisible

    val onBack: () -> Unit = { container.mainViewModel.popBack() }

    // Navigation 3: one typed entry per destination. Back handling, per-entry
    // state saving, and animated transitions are owned by NavDisplay. Top-level
    // tabs are tagged with metadata so the display can use a lateral cross-fade
    // instead of a push animation when switching between them.
    val entryProvider = entryProvider<AppNavKey> {
        entry<AppNavKey.Home>(metadata = TAB_METADATA) {
            HomeScreen(
                viewModel = container.homeViewModel,
                onShowPlatforms = { container.mainViewModel.setShowPlatforms(true) },
                onOpenBrowser = { url -> container.mainViewModel.openBrowser(url) },
                onRequestNotifications = onRequestNotifications,
            )
        }
        entry<AppNavKey.Downloads>(metadata = TAB_METADATA) {
            DownloadsScreen(
                viewModel = container.downloadsViewModel,
                onRequestNotifications = onRequestNotifications,
            )
        }
        entry<AppNavKey.Library>(metadata = TAB_METADATA) {
            LibraryScreen(
                viewModel = container.libraryViewModel,
                onOpen = { container.mainViewModel.play(it) },
            )
        }
        entry<AppNavKey.Settings>(metadata = TAB_METADATA) {
            SettingsScreen(viewModel = container.settingsViewModel)
        }
        entry<AppNavKey.Player> { key ->
            PlayerScreen(
                item = key.item,
                onBack = onBack,
                onFullscreenChange = { playerFullscreen = it },
            )
        }
        entry<AppNavKey.Browser> { key ->
            BrowserScreen(
                url = key.url,
                viewModel = container.browserViewModel,
                onBack = onBack,
                onRequestNotifications = onRequestNotifications,
            )
        }
    }

    Row(modifier.fillMaxSize()) {
        if (usesRail && !playerFullscreen) {
            NavigationRailColumn(targets, currentRoute, container.mainViewModel)
            Spacer(Modifier.width(8.dp))
        }
        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
            ) { padding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Column(
                        modifier = (if (pane.capsContentWidth) {
                            Modifier.widthIn(max = 1100.dp).fillMaxSize()
                        } else {
                            Modifier.fillMaxSize()
                        })
                    ) {
                        val navDirection = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
                        NavDisplay(
                            backStack = backStack,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            onBack = onBack,
                            entryProvider = entryProvider,
                            transitionSpec = {
                                val fromTab = initialState.metadata[TRANSITION_KIND] == TRANSITION_TAB
                                val toTab = targetState.metadata[TRANSITION_KIND] == TRANSITION_TAB
                                if (fromTab && toTab) {
                                    // Switching bottom-navigation tabs is a lateral move:
                                    // a short liquid cross-fade, never a push animation.
                                    fadeIn(spring(stiffness = 900f)) togetherWith
                                        fadeOut(spring(stiffness = 1100f))
                                } else {
                                    // Pushing a detail screen (player / browser) uses the
                                    // Material shared-axis X motion with M3E springs.
                                    (slideInHorizontally(
                                        spring(dampingRatio = 0.82f, stiffness = 420f)
                                    ) { it * navDirection / 8 } + fadeIn(spring(stiffness = 600f))) togetherWith
                                        (slideOutHorizontally(
                                            spring(dampingRatio = 0.9f, stiffness = 500f)
                                        ) { -it * navDirection / 12 } + fadeOut(spring(stiffness = 700f)))
                                }
                            },
                            popTransitionSpec = {
                                (slideInHorizontally(
                                    spring(dampingRatio = 0.85f, stiffness = 460f)
                                ) { -it * navDirection / 8 } + fadeIn(spring(stiffness = 650f))) togetherWith
                                    (slideOutHorizontally(
                                        spring(dampingRatio = 0.9f, stiffness = 500f)
                                    ) { it * navDirection / 8 } + fadeOut(spring(stiffness = 700f)))
                            },
                        )
                    }
                }
            }
            if (!network.online && !isDetailRoute) {
                OfflineBanner(
                    Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 76.dp, start = 24.dp, end = 24.dp)
                )
            }
            if (!usesRail && !isDetailRoute) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth(),
                ) {
                    AnimatedHideOnIme(visible = !imeVisible) {
                        CompactNavigationBar(targets, currentRoute, container.mainViewModel)
                    }
                }
            }
        }
    }

    if (showPlatforms) {
        EngineAndSitesDialog(
            engine = container.ytDlpAdapter,
            capabilities = container.registry.capabilities(),
            onDismiss = { container.mainViewModel.setShowPlatforms(false) },
        )
    }
}

/**
 * `AnimatedVisibility` without any inherited `RowScope`/`ColumnScope` receiver:
 * inside a `Box`, Kotlin would otherwise resolve to the scope-specific
 * overloads. Separate composable = plain top-level `AnimatedVisibility`.
 */
@Composable
private fun AnimatedHideOnIme(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(visible = visible) { content() }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CompactNavigationBar(
    targets: List<NavTarget>,
    current: Route,
    main: MainViewModel,
) {
    // Material 3 Expressive short navigation bar: the official spec, not the
    // taller legacy NavigationBar. Its indicator is the expressive pill that
    // stretches and settles under the selected destination.
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        shape = MaterialTheme.shapes.extraExtraLarge,
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 4.dp,
        shadowElevation = 6.dp,
    ) {
        ShortNavigationBar(
            modifier = Modifier.fillMaxWidth(),
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
            windowInsets = WindowInsets(0, 0, 0, 0),
        ) {
            targets.forEach { target ->
                ShortNavigationBarItem(
                    selected = current == target.route,
                    onClick = { main.navigate(target.route) },
                    icon = { Icon(target.icon, contentDescription = null) },
                    label = { Text(stringResource(target.label), maxLines = 1) },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NavigationRailColumn(targets: List<NavTarget>, current: Route, main: MainViewModel) {
    // Material 3 Expressive wide navigation rail: starts expanded on large windows
    // and can be collapsed from its header.
    val railState = rememberWideNavigationRailState(WideNavigationRailValue.Expanded)
    val railExpanded = railState.targetValue == WideNavigationRailValue.Expanded
    val scope = rememberCoroutineScope()
    WideNavigationRail(
        // Never draw under the system bars: on short windows the last destination
        // used to disappear below the navigation bar.
        modifier = Modifier
            .fillMaxHeight()
            .windowInsetsPadding(WindowInsets.safeDrawing),
        state = railState,
        header = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            ) {
                IconButton(onClick = { scope.launch { railState.toggle() } }) {
                    Icon(
                        Icons.Filled.Menu,
                        contentDescription = stringResource(R.string.nav_menu),
                    )
                }
                if (railExpanded) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
    ) {
        // The destinations scroll inside the rail, so a landscape phone or a
        // split-screen window can still reach Settings.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            targets.forEach { target ->
                WideNavigationRailItem(
                    selected = current == target.route,
                    onClick = { main.navigate(target.route) },
                    icon = { Icon(target.icon, contentDescription = null) },
                    label = { Text(stringResource(target.label), maxLines = 1) },
                    railExpanded = railExpanded,
                )
            }
        }
    }
}
