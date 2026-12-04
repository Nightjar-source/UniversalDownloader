package com.universaldownloader

import android.content.Context
import com.universaldownloader.core.database.AppDatabase
import com.universaldownloader.core.database.DownloadRepository
import com.universaldownloader.core.database.LibraryRepository
import com.universaldownloader.core.download.DownloadManager
import com.universaldownloader.core.download.LinkAnalyzer
import com.universaldownloader.core.network.NetworkModule
import com.universaldownloader.core.network.NetworkMonitor
import com.universaldownloader.feature.download.DownloadsViewModel
import com.universaldownloader.feature.home.HomeViewModel
import com.universaldownloader.feature.library.LibraryViewModel
import com.universaldownloader.feature.settings.SettingsRepository
import com.universaldownloader.feature.settings.SettingsViewModel
import com.universaldownloader.platform.adapters.AdapterRegistry
import com.universaldownloader.platform.adapters.HtmlMediaAdapter
import com.universaldownloader.platform.adapters.YtDlpAdapter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Manual dependency container: no DI framework needed at this project size. */
class AppContainer(context: Context) {
    private val app = context.applicationContext

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val settingsRepository = SettingsRepository(app)
    val networkMonitor = NetworkMonitor(app)
    val httpClient = NetworkModule.client()
    // Real yt-dlp engine is available for page URLs; direct file URLs still
    // go through DirectMediaAdapter first. Status remains EXPERIMENTAL.
    val ytDlpAdapter = YtDlpAdapter(app)
    val registry = AdapterRegistry(
        ytDlpAdapter = ytDlpAdapter,
        htmlAdapter = HtmlMediaAdapter(),
    )
    val linkAnalyzer = LinkAnalyzer(registry, httpClient)

    private val database = AppDatabase.get(app)
    val downloadRepository = DownloadRepository(database.downloadDao())
    val libraryRepository = LibraryRepository(database.libraryDao())

    val downloadManager = DownloadManager(
        context = app,
        repository = downloadRepository,
        library = libraryRepository,
        client = httpClient,
        network = networkMonitor,
        settings = settingsRepository,
        scope = scope,
    )

    val homeViewModel = HomeViewModel(linkAnalyzer, downloadManager, scope)
    val downloadsViewModel = DownloadsViewModel(downloadManager, scope)
    val libraryViewModel = LibraryViewModel(libraryRepository, scope)
    val settingsViewModel = SettingsViewModel(settingsRepository, scope)
    val mainViewModel = MainViewModel()
}
