# Architecture

## Shape

A single Android application module (`:app`) with strictly separated packages. This is intentional: the reference `caliq5` is a KMP project with three modules, but this app is native Android only, and forcing multi-module KMP would add build risk without benefit. Package boundaries provide the same isolation without extra Gradle complexity.

```
app/
  core/
    common, model        typed errors, Outcome, domain models
    network              OkHttp provider, SafeDns, NetworkMonitor
    security             UrlGuard, Redactor (SSRF/input hardening)
    storage              SafeFileNames
    database             Room entities, DAOs, repositories
    download             LinkAnalyzer, DownloadManager, DownloadService
    designsystem         theme, RTL/locale, shared UI, formatters
    media                Media3 playback lives in feature/player
  platform/adapters      PlatformAdapter contract, registry, catalog, dialog
  feature/
    home                 link input, inspection, format selection
    download             queue UI
    library              offline library, search/filter
    player               Media3 local playback
    settings             DataStore preferences, locale
  AppContainer.kt        manual DI
  MainActivity.kt        intent intake, notification permission
  AppRoot.kt             adaptive navigation shell
```

## Data flow

1. **Input** — `MainActivity` seeds `HomeViewModel` from `ACTION_SEND`/`VIEW`; the user may also paste a link.
2. **Validation** — `LinkAnalyzer` calls `UrlGuard.validate` (parse-time SSRF guard) and `AdapterRegistry.select`.
3. **Resolution** — the selected adapter returns `Outcome<MediaInfo>` with explicit capability status. Unavailable platforms return a typed error immediately; no placeholder success.
4. **Enqueue** — `DownloadManager.enqueue` checks duplicates, inserts a Room row in `QUEUED`, and starts a supervised coroutine.
5. **Transfer** — `OkHttp` streams bytes into `<id>.part`; measured bytes drive progress, speed and ETA. Pause/resume uses `Range` with `Content-Range` validation. Cancel deletes the partial file. Failures retry with 1s/2s/4s backoff, then become `FAILED`.
6. **Finalisation** — atomic move into app-specific external storage, insert a `LibraryItem` row, mark `COMPLETED`.
7. **Recovery** — on process start, `DownloadRepository.recoverInterrupted` marks `DOWNLOADING`/`RESOLVING`/`MERGING` rows as `FAILED` with `Interrupted`; explicit `PAUSED` rows are preserved.

## Adapter contract

```kotlin
interface PlatformAdapter {
    val platformId: String
    val displayName: String
    val canonicalDomains: Set<String>
    val shortDomains: Set<String>
    fun canHandle(url: HttpUrl): Boolean
    fun capabilities(): PlatformCapabilities
    suspend fun resolve(url: HttpUrl, client: OkHttpClient): Outcome<MediaInfo>
}
```

`PlatformCapabilities` carries support status, last-tested date, evidence, limitations and auth requirement. `CatalogAdapter` is a declarative implementation for every platform that is **not** implemented; it always returns `PlatformUnavailable`. `DirectMediaAdapter` is the only functional adapter and is `LIMITED` to public direct media URLs.

### Adding a new adapter

1. Create `XyzAdapter : PlatformAdapter` in `platform/adapters`.
2. Implement URL recognition from canonical + short domains only; never guess from arbitrary text.
3. Implement `resolve` with the **permitted** public API or documented export path; never bypass DRM/paywalls/login/anti-bot controls and never use stolen cookies.
4. Add typed errors via `AppError` and populate `PlatformCapabilities` with real evidence.
5. Register it in `AdapterRegistry` before the catalog fallback.
6. Add mock-backed JVM tests and update `docs/PLATFORM_SUPPORT.md` with last-tested date and evidence.
7. Do not raise status above `EXPERIMENTAL` until tests and a documented lawful observation exist.

## Offline behaviour

Room, DataStore, app-specific files, search/filter, playback and file management require no network. `NetworkMonitor` drives a clear offline banner; only inspection/downloading need connectivity.

## Adaptive UI

`AppRoot` reads the official Material 3 Adaptive window size class
(`currentWindowAdaptiveInfoV2()` from `androidx.compose.material3.adaptive:adaptive:1.3.0`,
breakpoints 600 / 840 / 1200 / 1600 dp from `androidx.window.core.layout.WindowSizeClass`)
instead of measuring the composition with `BoxWithConstraints`. Compact and medium widths
get the Material 3 expressive `ShortNavigationBar` (`EqualWeight` on compact, `Centered` on
medium); expanded and larger widths get the collapsible `WideNavigationRail`. Content is
width-capped at 1100dp on large and extra-large windows so text lines stay readable.
Compose `LayoutDirection` follows the system/app locale, with `values-ar` resources for
Arabic and `values` for English. Material 3 dynamic colour is used on API 31+. System
animation/reduced-motion settings are respected by the platform.

## Why not Navigation 3 / WorkManager

- Navigation 3 is not used: the app is a single-activity shell with a small state-based router and `BackHandler`, which already covers back navigation without an extra dependency. Material 3 1.5.0 does expose `NavigationBarItem`/`NavigationRailItem`, and this build uses the expressive `ShortNavigationBar` and `WideNavigationRail` variants for the shell.
- WorkManager is unnecessary for user-initiated foreground transfers at the audited target SDK; Room reconciliation plus a foreground service covers restart behaviour honestly.

## yt-dlp extraction engine

`:app` links `io.github.junkfood02.youtubedl-android:library|ffmpeg|aria2c:0.18.1` and runs a real `YtDlpAdapter` for page URLs (direct media files still go through `DirectMediaAdapter` first). `HtmlMediaAdapter` is a dependency-free fallback that reads public Open Graph/Twitter/JSON-LD media URLs, so a device where the bundled native runtime cannot start still extracts what a page exposes publicly. `LinkAnalyzer` walks this chain best-first. Status is `EXPERIMENTAL`, never `VERIFIED`: no permitted per-platform test has been recorded, so the app shows whatever the engine really returns, including its real error text. The bundled extractor version is the one inside the pinned library. Updating it is a single explicit, user-confirmed action on the stable channel from the extractor's own release feed (`YtDlpAdapter.updateEngine`, guarded by `RepoPolicyTest`); it never runs automatically. There are no cookies, no login/private access and no DRM, paywall, anti-bot or rate-limit bypass. GPL-3.0 (wrapper) and GPL-2.0 (aria2) obligations are recorded in `THIRD_PARTY_LICENSE_AUDIT.md`.
