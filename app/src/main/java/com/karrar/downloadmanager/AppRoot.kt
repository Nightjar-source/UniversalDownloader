package com.karrar.downloadmanager

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.material3.WideNavigationRailValue
import androidx.compose.material3.rememberWideNavigationRailState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import com.karrar.downloadmanager.core.designsystem.AppNoticeBar
import com.karrar.downloadmanager.core.designsystem.LayoutPane
import com.karrar.downloadmanager.core.designsystem.LiquidMotion
import com.karrar.downloadmanager.core.designsystem.NavigationMode
import com.karrar.downloadmanager.core.designsystem.NoticeKind
import com.karrar.downloadmanager.core.designsystem.OfflineBanner
import com.karrar.downloadmanager.core.designsystem.capsContentWidth
import com.karrar.downloadmanager.core.designsystem.centered
import com.karrar.downloadmanager.core.designsystem.rememberLayoutPane
import com.karrar.downloadmanager.core.designsystem.rememberNavigationMode
import com.karrar.downloadmanager.core.network.NetworkMonitor
import com.karrar.downloadmanager.feature.browser.BrowserScreen
import com.karrar.downloadmanager.feature.download.DownloadsScreen
import com.karrar.downloadmanager.feature.home.HomeScreen
import com.karrar.downloadmanager.feature.history.HistoryScreen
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
private const val TRANSITION_PLAYER = "player"
private val TAB_METADATA: Map<String, Any> = mapOf(TRANSITION_KIND to TRANSITION_TAB)
private val PLAYER_METADATA: Map<String, Any> = mapOf(TRANSITION_KIND to TRANSITION_PLAYER)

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
    // Official Material 3 adaptive navigation suite: bottom bar on compact
    // windows, labelled rail from 600dp, wide rail from 840dp. A landscape phone
    // is >=600dp wide, so it now gets the rail instead of the bottom bar.
    val navigationMode = rememberNavigationMode()
    val usesRail = navigationMode != NavigationMode.BOTTOM_BAR
    val isDetailRoute = currentRoute == Route.PLAYER ||
        currentRoute == Route.BROWSER ||
        currentRoute == Route.HISTORY
    val imeVisible = WindowInsets.isImeVisible
    // Full-screen player keeps the whole window; the rail comes back when the
    // player leaves full-screen or the user returns to a tab.
    val showNavigation = !isDetailRoute && !playerFullscreen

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
                onOpenHistory = { container.mainViewModel.openHistory() },
                onRequestNotifications = onRequestNotifications,
            )
        }
        entry<AppNavKey.History> {
            HistoryScreen(
                viewModel = container.homeViewModel,
                onOpen = { url -> container.mainViewModel.openBrowser(url) },
                onBack = onBack,
            )
        }
        entry<AppNavKey.Downloads>(metadata = TAB_METADATA) {
            DownloadsScreen(
                viewModel = container.downloadsViewModel,
                onRequestNotifications = onRequestNotifications,
                onOpenBrowser = { url -> container.mainViewModel.openBrowser(url) },
            )
        }
        entry<AppNavKey.Library>(metadata = TAB_METADATA) {
            LibraryScreen(
                viewModel = container.libraryViewModel,
                onOpen = { container.mainViewModel.play(it) },
                onOpenBrowser = { url -> container.mainViewModel.openBrowser(url) },
            )
        }
        entry<AppNavKey.Settings>(metadata = TAB_METADATA) {
            SettingsScreen(viewModel = container.settingsViewModel)
        }
        entry<AppNavKey.Player>(metadata = PLAYER_METADATA) { key ->
            PlayerScreen(
                item = key.item,
                onBack = onBack,
                onFullscreenChange = { playerFullscreen = it },
                onOpenBrowser = { url -> container.mainViewModel.openBrowser(url) },
            )
        }
        entry<AppNavKey.Browser> { key ->
            BrowserScreen(
                url = key.url,
                viewModel = container.browserViewModel,
                onBack = onBack,
                onOpenHistory = { container.mainViewModel.openHistory() },
                onRequestNotifications = onRequestNotifications,
            )
        }
    }

    Row(modifier.fillMaxSize()) {
        if (usesRail && showNavigation) {
            when (navigationMode) {
                NavigationMode.RAIL -> CompactRailNavigator(targets, currentRoute, container.mainViewModel)
                NavigationMode.WIDE_RAIL -> WideRailNavigator(targets, currentRoute, container.mainViewModel)
                NavigationMode.BOTTOM_BAR -> Unit
            }
            Spacer(Modifier.width(4.dp))
        }
        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                // Full-screen screens own top/bottom insets, but every route
                // still reserves system cutout space on both horizontal sides.
                contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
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
                        androidx.compose.animation.SharedTransitionLayout(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                        ) {
                        androidx.compose.runtime.CompositionLocalProvider(
                            com.karrar.downloadmanager.core.designsystem.LocalSharedTransitionScope provides this,
                        ) {
                        NavDisplay(
                            backStack = backStack,
                            modifier = Modifier.fillMaxSize(),
                            sharedTransitionScope = this@SharedTransitionLayout,
                            onBack = onBack,
                            entryProvider = entryProvider,
                            transitionSpec = {
                                val toPlayer = targetState.metadata[TRANSITION_KIND] == TRANSITION_PLAYER
                                if (toPlayer) {
                                    // The player rises as a full layer from the bottom edge
                                    // (سلايد طبقات): heavy video surfaces transform badly
                                    // under a shared-element morph, so one spring slide
                                    // keeps opening fluid; the outgoing screen barely dips.
                                    (slideInVertically(
                                        spring(dampingRatio = 0.94f, stiffness = 380f),
                                    ) { it } + fadeIn(spring(dampingRatio = 0.9f, stiffness = 420f))) togetherWith
                                        (slideOutVertically(
                                            spring(dampingRatio = 0.96f, stiffness = 520f),
                                        ) { -it / 12 } + fadeOut(spring(stiffness = 560f)))
                                } else {
                                    // Slide navigation (tabs and detail screens) for a fluid feel.
                                    (slideInHorizontally(
                                        spring(dampingRatio = 0.92f, stiffness = 420f)
                                    ) { (it * 0.22f * navDirection).toInt() } + fadeIn(spring(dampingRatio = 0.92f, stiffness = 420f))) togetherWith
                                        (slideOutHorizontally(
                                            spring(dampingRatio = 0.96f, stiffness = 520f)
                                        ) { (-it * 0.12f * navDirection).toInt() } + fadeOut(spring(dampingRatio = 0.96f, stiffness = 520f)))
                                }
                            },
                            popTransitionSpec = {
                                val fromPlayer = initialState.metadata[TRANSITION_KIND] == TRANSITION_PLAYER
                                if (fromPlayer) {
                                    // Closing mirrors the open: the player slides back
                                    // down as a layer while the library settles in place.
                                    (slideInVertically(
                                        spring(dampingRatio = 0.92f, stiffness = 420f),
                                    ) { -it / 12 } + fadeIn(spring(dampingRatio = 0.92f, stiffness = 460f))) togetherWith
                                        (slideOutVertically(
                                            spring(dampingRatio = 0.94f, stiffness = 400f),
                                        ) { it } + fadeOut(spring(stiffness = 560f)))
                                } else {
                                    (slideInHorizontally(
                                        spring(dampingRatio = 0.92f, stiffness = 420f)
                                    ) { (-it * 0.12f * navDirection).toInt() } + fadeIn(spring(dampingRatio = 0.92f, stiffness = 420f))) togetherWith
                                        (slideOutHorizontally(
                                            spring(dampingRatio = 0.96f, stiffness = 520f)
                                        ) { (it * 0.22f * navDirection).toInt() } + fadeOut(spring(dampingRatio = 0.96f, stiffness = 520f)))
                                }
                            },
                        )
                        }
                        }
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
            if (!usesRail) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth(),
                ) {
                    AnimatedHideOnIme(visible = showNavigation && !imeVisible) {
                        BottomBarNavigator(targets, currentRoute, container.mainViewModel)
                    }
                }
            }
            // Connection + download notices share the one app bar. A transition
            // between online/offline is announced the moment it happens, and a
            // share or analyze that starts while already offline publishes the
            // same notice through ConnectionNotices.
            val failureNotice by com.karrar.downloadmanager.core.network.DownloadFailures.inbox
                .collectAsState()
            val connectionEvent by com.karrar.downloadmanager.core.network.ConnectionNotices.events
                .collectAsState()
            val globalNotice by com.karrar.downloadmanager.core.designsystem.AppNotices.current
                .collectAsState()
            val noticeInSheet by com.karrar.downloadmanager.core.designsystem.AppNotices.sheetHost
                .collectAsState()
            val failureText = stringResource(R.string.download_failed_notice)
            val loginRequiredText = stringResource(R.string.download_login_required_notice)
            val openBrowserLabel = stringResource(R.string.notice_open_browser)
            val offlineText = stringResource(R.string.network_offline_notice)
            val onlineText = stringResource(R.string.network_online_notice)
            var lastOnline by rememberSaveable { mutableStateOf<Boolean?>(null) }

            // Every app-level notice flows through the one AppNotices bus. While
            // a full-screen sheet is open, FormatPickerSheet hosts the exact same
            // AppNoticeBar inside its own window so no notice can hide beneath it.
            LaunchedEffect(failureNotice?.id) {
                val notice = failureNotice ?: return@LaunchedEffect
                val actionUrl = if (notice.loginRequired) {
                    notice.sourceUrl?.takeIf {
                        it.startsWith("http://", ignoreCase = true) ||
                            it.startsWith("https://", ignoreCase = true)
                    }
                } else {
                    null
                }
                com.karrar.downloadmanager.core.designsystem.AppNotices.show(
                    message = if (notice.loginRequired) loginRequiredText else failureText,
                    kind = NoticeKind.ERROR,
                    actionLabel = if (actionUrl != null) openBrowserLabel else null,
                    actionUrl = actionUrl,
                )
                com.karrar.downloadmanager.core.network.DownloadFailures.consume()
            }

            LaunchedEffect(network.online, offlineText, onlineText) {
                val previous = lastOnline
                lastOnline = network.online
                // The first value is the device baseline, not a drop: a cold
                // start without a network is already covered by the offline
                // banner, so only changes raise a notice.
                if (previous != null && previous != network.online) {
                    com.karrar.downloadmanager.core.designsystem.AppNotices.show(
                        message = if (network.online) onlineText else offlineText,
                        kind = NoticeKind.INFO,
                    )
                }
            }

            LaunchedEffect(connectionEvent, offlineText, onlineText) {
                val event = connectionEvent ?: return@LaunchedEffect
                com.karrar.downloadmanager.core.designsystem.AppNotices.show(
                    message = if (event.kind == com.karrar.downloadmanager.core.network.ConnectionNotices.Kind.OFFLINE) {
                        offlineText
                    } else {
                        onlineText
                    },
                    kind = NoticeKind.INFO,
                )
                com.karrar.downloadmanager.core.network.ConnectionNotices.consume()
            }

            val activeNotice = globalNotice
            AppNoticeBar(
                message = activeNotice?.message?.takeUnless { noticeInSheet },
                onDismiss = {
                    com.karrar.downloadmanager.core.designsystem.AppNotices.consume()
                    com.karrar.downloadmanager.core.network.DownloadFailures.consume()
                    com.karrar.downloadmanager.core.network.ConnectionNotices.consume()
                },
                kind = activeNotice?.kind ?: NoticeKind.INFO,
                durationMs = if (activeNotice?.actionUrl != null) 9_000L else 5_000L,
                actionLabel = activeNotice?.actionLabel,
                onAction = {
                    val url = activeNotice?.actionUrl
                    com.karrar.downloadmanager.core.designsystem.AppNotices.consume()
                    if (url != null) container.mainViewModel.openBrowser(url)
                },
            )

            // A finished download raises an elegant dialog instead of a fleeting
            // toast: watch the downloads, open the app, or dismiss it.
            val completedNotice by com.karrar.downloadmanager.core.download
                .DownloadCompletions.current.collectAsState()
            completedNotice?.let { done ->
                DownloadCompleteDialog(
                    title = done.title,
                    onViewLibrary = {
                        com.karrar.downloadmanager.core.download.DownloadCompletions.consume()
                        container.mainViewModel.navigate(Route.LIBRARY)
                    },
                    onViewDownloads = {
                        com.karrar.downloadmanager.core.download.DownloadCompletions.consume()
                        container.mainViewModel.navigate(Route.DOWNLOADS)
                    },
                    onOpenApp = {
                        com.karrar.downloadmanager.core.download.DownloadCompletions.consume()
                        container.mainViewModel.navigate(Route.HOME)
                    },
                    onDismiss = {
                        com.karrar.downloadmanager.core.download.DownloadCompletions.consume()
                    },
                )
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
 * The finished-download sheet: a calm, elevated card with the real file name and
 * three honest choices. It replaces the old one-line toast, which disappeared
 * before the user could act on it.
 */
@Composable
private fun DownloadCompleteDialog(
    title: String,
    onViewLibrary: () -> Unit,
    onViewDownloads: () -> Unit,
    onOpenApp: () -> Unit,
    onDismiss: () -> Unit,
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        val visibleState = remember {
            androidx.compose.animation.core.MutableTransitionState(false).apply {
                targetState = true
            }
        }
        AnimatedVisibility(visibleState = visibleState, enter = LiquidMotion.popEnter()) {
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
                tonalElevation = 6.dp,
                shadowElevation = 24.dp,
            ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .padding(horizontal = 24.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    Icons.Filled.Download,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(38.dp),
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.download_complete_dialog_title),
                    style = MaterialTheme.typography.headlineSmall.centered(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium.centered(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(20.dp))
                androidx.compose.material3.Button(shapes = androidx.compose.material3.ButtonDefaults.shapes(), 
                    onClick = onViewLibrary,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.download_complete_open_library))
                }
                Spacer(Modifier.height(8.dp))
                androidx.compose.material3.FilledTonalButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), 
                    onClick = onViewDownloads,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.download_complete_view_downloads))
                }
                androidx.compose.material3.TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = onDismiss) {
                    Text(stringResource(R.string.not_now))
                }
            }
            }
        }
    }
}

/**
 * `AnimatedVisibility` without any inherited `RowScope`/`ColumnScope` receiver:
 * inside a `Box`, Kotlin would otherwise resolve to the scope-specific
 * overloads. Separate composable = plain top-level `AnimatedVisibility`.
 */
@Composable
private fun AnimatedHideOnIme(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(spring(dampingRatio = 0.9f, stiffness = 380f)) +
            slideInVertically(spring(dampingRatio = 0.86f, stiffness = 320f)) { it },
        exit = fadeOut(spring(dampingRatio = 0.92f, stiffness = 460f)) +
            slideOutVertically(spring(dampingRatio = 0.9f, stiffness = 380f)) { it },
    ) { content() }
}

/**
 * Compact window (< 600dp): the official Material 3 navigation bar with
 * always-visible labels. The earlier `ShortNavigationBar` only labelled the
 * selected destination, which made the other three unreadable.
 */
@Composable
private fun BottomBarNavigator(
    targets: List<NavTarget>,
    current: Route,
    main: MainViewModel,
) {
    val isDark = androidx.compose.foundation.isSystemInDarkTheme()
    val navShape = androidx.compose.foundation.shape.RoundedCornerShape(50)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .height(56.dp),
        shape = navShape,
        color = com.karrar.downloadmanager.core.designsystem.MaterialGlassDefaults.containerColor(
            base = MaterialTheme.colorScheme.surfaceContainer,
            dark = isDark,
        ),
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 6.dp,
        shadowElevation = 14.dp,
        border = com.karrar.downloadmanager.core.designsystem.MaterialGlassDefaults.glassBorder(
            dark = isDark,
            width = 1.dp,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            targets.forEach { target ->
                val selected = current == target.route
                val indicatorBg by androidx.compose.animation.animateColorAsState(
                    targetValue = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                    animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.78f, stiffness = 380f),
                    label = "nav-pill-bg",
                )
                val tint = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(vertical = 4.dp, horizontal = 2.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
                        .background(indicatorBg)
                        .clickable { main.navigate(target.route) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        target.icon,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = stringResource(target.label),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * Medium window (600–839dp: tablet portrait, unfolded foldable, landscape
 * phone): the official labelled navigation rail. The destinations scroll and
 * the rail owns the safe-drawing insets, so short landscape windows still reach
 * Settings.
 */
@Composable
private fun CompactRailNavigator(
    targets: List<NavTarget>,
    current: Route,
    main: MainViewModel,
) {
    // M3 Expressive rails paint their own container. Safe-drawing insets
    // are applied inside the rail, leaving its colour attached to the very
    // top edge instead of shifting a transparent strip above it.
    NavigationRail(
        modifier = Modifier
            .fillMaxHeight()
            .padding(start = 8.dp, top = 8.dp, bottom = 8.dp)
            .clip(MaterialTheme.shapes.extraLarge),
        containerColor = com.karrar.downloadmanager.core.designsystem.MaterialGlassDefaults.containerColor(
            base = MaterialTheme.colorScheme.surfaceContainer,
        ),
        contentColor = MaterialTheme.colorScheme.onSurface,
        windowInsets = WindowInsets.safeDrawing,
        header = {
            // The mark is a plain circle with no plate behind it, so the rail
            // reads as one surface instead of a coloured square inside a rail.
            Box(
                modifier = Modifier.padding(vertical = 6.dp).size(34.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_app_foreground_transparent),
                    contentDescription = null,
                    tint = Color.Unspecified,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape),
                )
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            targets.forEach { target ->
                NavigationRailItem(
                    selected = current == target.route,
                    onClick = { main.navigate(target.route) },
                    icon = { Icon(target.icon, contentDescription = null) },
                    label = {
                        Text(
                            text = stringResource(target.label),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    alwaysShowLabel = true,
                )
            }
        }
    }
}

/**
 * Expanded window (>= 840dp): Material 3 Expressive wide navigation rail. It
 * starts expanded so every destination shows its label, and the header toggles
 * the collapsed state when the user wants more content width.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WideRailNavigator(
    targets: List<NavTarget>,
    current: Route,
    main: MainViewModel,
) {
    val railState = rememberWideNavigationRailState(WideNavigationRailValue.Expanded)
    val railExpanded = railState.targetValue == WideNavigationRailValue.Expanded
    val scope = rememberCoroutineScope()
    // Cap the expanded rail instead of letting long labels or inner
    // `fillMaxWidth` children claim half the window. Paint the M3 surface
    // colour inside the component and let its `windowInsets` pad content while
    // the colour reaches the top edge.
    WideNavigationRail(
        modifier = Modifier
            .fillMaxHeight()
            .animateContentSize(
                animationSpec = androidx.compose.animation.core.spring(
                    dampingRatio = 0.80f,
                    stiffness = 320f,
                ),
            ),
        state = railState,
        colors = androidx.compose.material3.WideNavigationRailDefaults.colors().copy(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
            modalContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            modalContentColor = MaterialTheme.colorScheme.onSurface,
        ),
        windowInsets = WindowInsets.safeDrawing,
        header = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            ) {
                com.karrar.downloadmanager.core.designsystem.TooltipIconButton(
                    tooltip = stringResource(R.string.nav_menu),
                    onClick = { scope.launch { railState.toggle() } },
                ) {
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



