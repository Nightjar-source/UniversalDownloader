package com.karrar.downloadmanager

import android.content.Context
import com.karrar.downloadmanager.core.database.AppDatabase
import com.karrar.downloadmanager.core.database.DownloadRepository
import com.karrar.downloadmanager.core.database.LibraryRepository
import com.karrar.downloadmanager.core.download.DownloadManager
import com.karrar.downloadmanager.core.download.LinkAnalyzer
import com.karrar.downloadmanager.core.network.NetworkModule
import com.karrar.downloadmanager.core.network.NetworkMonitor
import com.karrar.downloadmanager.feature.browser.BrowserViewModel
import com.karrar.downloadmanager.feature.download.DownloadsViewModel
import com.karrar.downloadmanager.feature.home.HomeViewModel
import com.karrar.downloadmanager.feature.library.LibraryViewModel
import com.karrar.downloadmanager.feature.settings.SettingsRepository
import com.karrar.downloadmanager.feature.settings.SettingsViewModel
import com.karrar.downloadmanager.platform.adapters.AdapterRegistry
import com.karrar.downloadmanager.platform.adapters.HtmlMediaAdapter
import com.karrar.downloadmanager.platform.adapters.YtDlpAdapter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Manual dependency container: no DI framework needed at this project size. */
class AppContainer(context: Context) {
    private val app = context.applicationContext

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val settingsRepository = SettingsRepository(app)
    val networkMonitor = NetworkMonitor(app)
    val proxyRepository = com.karrar.downloadmanager.core.network.ProxyRepository(app, scope)
    val httpClient = NetworkModule.client()
    // Real yt-dlp engine is available for page URLs; direct file URLs still
    // go through DirectMediaAdapter first. Status remains EXPERIMENTAL.
    val ytDlpAdapter = YtDlpAdapter(app)
    val mediaExtractionEngine = com.karrar.downloadmanager.core.download.YtDlpMediaExtractionEngine(app)
    // Cookie-free public share page; registered before yt-dlp because the
    // official Douyin extractor currently gets HTTP 403 without a browser cookie.
    val douyinAdapter = com.karrar.downloadmanager.platform.adapters.DouyinAdapter()
    // Threads share links are not a yt-dlp extractor, so yt-dlp answered
    // "Unsupported URL". This public-HTML adapter runs before it.
    val threadsAdapter = com.karrar.downloadmanager.platform.adapters.ThreadsAdapter()
    // Instagram exposes its full carousel payload in the public HTML; the
    // yt-dlp engine took minutes here, so the fast parser runs first.
    val instagramAdapter = com.karrar.downloadmanager.platform.adapters.InstagramAdapter()
    // Facebook pages ship the same Open Graph payload family, so the shared
    // Meta parser covers public watch/reel/video pages before the engine.
    val facebookAdapter = com.karrar.downloadmanager.platform.adapters.FacebookAdapter()
    // Public pages that expose their real audio in HTML/JSON. They run before
    // the generic page reader so a track page never degrades to poster images.
    val bandcampAdapter = com.karrar.downloadmanager.platform.adapters.BandcampAdapter()
    val soundCloudAdapter = com.karrar.downloadmanager.platform.adapters.SoundCloudAdapter()
    val registry = AdapterRegistry(
        douyinAdapter = douyinAdapter,
        instagramAdapter = instagramAdapter,
        threadsAdapter = threadsAdapter,
        facebookAdapter = facebookAdapter,
        bandcampAdapter = bandcampAdapter,
        soundCloudAdapter = soundCloudAdapter,
        ytDlpAdapter = ytDlpAdapter,
        htmlAdapter = HtmlMediaAdapter(
            // Reuse the in-app browser session for public page fetches; a GET
            // with live cookies is the fast WebView alternative for pages that
            // only show media after sign-in, while WebView stays the fallback.
            cookieHeader = { url ->
                runCatching { android.webkit.CookieManager.getInstance().getCookie(url) }.getOrNull()
            },
        ),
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
        mediaExtractionEngine = mediaExtractionEngine,
        analyzer = linkAnalyzer,
    )

    val historyRepository = com.karrar.downloadmanager.core.history.BrowserHistoryRepository(app)

    val webViewSniffer = com.karrar.downloadmanager.core.download.WebViewMediaSniffer(app)

    val homeViewModel = HomeViewModel(
        linkAnalyzer, downloadManager, scope, historyRepository, webViewSniffer
    )
    val browserViewModel = BrowserViewModel(linkAnalyzer, downloadManager, scope, historyRepository)
    val downloadsViewModel = DownloadsViewModel(downloadManager, linkAnalyzer, scope, webViewSniffer)
    val libraryViewModel = LibraryViewModel(libraryRepository, scope, app)
    val settingsViewModel = SettingsViewModel(settingsRepository, proxyRepository, historyRepository, app, scope)
    val mainViewModel = MainViewModel()

    init {
        // The bundled extractor set goes stale within weeks (YouTube above all),
        // which is what makes every link fail at once. Refresh it from yt-dlp's
        // official STABLE feed in the background, once per validated release.
        scope.launch { runCatching { ytDlpAdapter.refreshIfStale() } }
        // The proxy switch is read once here and kept in sync for the life of
        // the process; the network client itself never needs rebuilding.
        scope.launch {
            settingsRepository.settings.collect { settings ->
                proxyRepository.sync(settings.proxyEnabled, settings.proxyCountry)
            }
        }
    }
}
