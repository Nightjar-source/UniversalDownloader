# Engineering report — Universal Downloader v1.0.0

**Date:** 2026-12-01
**Repository:** https://github.com/Nightjar-source/UniversalDownloader
**Commit (release tag `v1.0.0`):** `05fd5fb0...` on `main` (subsequent doc-only commits may follow on `main`; the signed artifact was built from this tree)

## 1. What was implemented

- Native Android app (Kotlin + Jetpack Compose + Material 3, package `com.karrar.downloadmanager`).
- Offline-first architecture in one module with strict packages: `core` (model, network, security, storage, database, download, designsystem), `platform/adapters`, `feature` (home, download, library, player, settings). Manual DI.
- **Adapter contract** `PlatformAdapter` + `AdapterRegistry` + `CatalogAdapter`. `DirectMediaAdapter` (`LIMITED`) for public direct media URLs; a 39-platform research catalogue where every entry is `UNAVAILABLE` or `DISABLED`.
- **Download engine**: persistent Room queue, bounded concurrency, honest measured progress/speed/ETA, pause/resume with `Range`, cancel, retry/backoff, duplicate detection, storage checks, 4 GiB cap, `.part` temp + atomic same-filesystem rename, restart reconciliation, foreground `dataSync` service. minSdk 24-safe (no `java.nio.file.Files`).
- **Offline library** (Room), search/filter, rename/delete, share via FileProvider; **Media3** local playback.
- **Security**: `UrlGuard` scheme/host/userinfo + SSRF guard; `SafeDns` blocks private/loopback/link-local/unique-local/multicast on every hop incl. redirects; `SafeFileNames`; `Redactor`; no DRM/auth bypass; no analytics; no credential collection; app-specific storage; no network logging; no shell; no secrets.
- **UI**: Material 3 expressive navigation — `ShortNavigationBar` on compact/medium windows and a collapsible `WideNavigationRail` on expanded/large/extra-large, driven by the official Material 3 Adaptive window size class (no `BoxWithConstraints`). RTL + Arabic `values-ar`, system/light/dark + dynamic colour (API 31+).
- **CI + release**: `.github/workflows/android-ci.yml`, `android-release.yml`. Signed release keyed by 4 GitHub Actions Secrets; keystore materialised in `$RUNNER_TEMP`; `apksigner verify`; `GITHUB_TOKEN` `contents: write` only; fail-closed if secrets missing.
- **Tests**: 32 JVM tests (URL/SSRF, adapters, direct-media mocked HTTP, filename, error codec, repository duplicate/state/recovery/progress).

## 2. Which platforms are VERIFIED

**None.** No platform has completed a permitted live extraction test with recorded evidence. See `docs/PLATFORM_SUPPORT.md`.

- `DirectMediaAdapter` (not a platform): **LIMITED** — verified only with repeatable mocked-HTTP unit tests + code review; no claim about third-party platforms.
- Every catalogue platform (YouTube, TikTok, Instagram, Facebook, X, Reddit, Pinterest, Snapchat, Vimeo, Threads, Twitch, Dailymotion, Likee, Kwai, Bluesky, Mastodon, Rumble, Odysee, PeerTube, Tumblr, VK, OK.ru, Rutube, Douyin, Weibo, Kuaishou, Xiaohongshu, Bilibili, Xigua, AcFun, Youku, iQIYI, Tencent Video, WeChat Channels, Niconico, NAVER TV, SOOP, LINE VOOM, Zalo, Lemon8, Triller, Ximalaya): **UNAVAILABLE** or **DISABLED**; URL recognition only; typed `PlatformUnavailable` error; no fake downloads; no DRM/paywall/login/anti-bot bypass.

## 3. Exact Gradle / JDK configuration

Mirrors the audited `caliq5` reference (see `docs/REFERENCE_GRADLE_AUDIT.md`, `docs/DEPENDENCY_PROVENANCE.md`):

| Item | Value |
| --- | --- |
| Gradle wrapper | 9.4.1 `-bin` (committed `gradle-wrapper.jar`, `gradlew`, `gradlew.bat`) |
| JDK | 21 (Temurin; `JvmTarget.JVM_21`, source/target 21) |
| AGP | 9.1.0 |
| Kotlin | 2.4.20 |
| Compose | `org.jetbrains.kotlin.plugin.compose` 2.4.20; Compose BOM 2026.11.01; Material 3 1.5.0 |
| KSP | 2.3.14 (for Room 2.8.5) |
| SDK | compileSdk 37, targetSdk 37, minSdk 24; `android.suppressUnsupportedCompileSdk=37,37.0`; CI installs `platforms;android-37.0` + `build-tools;37.0.0` |
| AndroidX | `useAndroidX=true`, `enableJetifier=false`, `nonTransitiveRClass=true`, R8 full mode; no Navigation3/adaptive/glance/ads applied |
| Built-in Kotlin | AGP 9 built-in Kotlin; `org.jetbrains.kotlin.android` removed (official AGP 9 migration) |
| Repositories | `google()`, `mavenCentral()`, `gradlePluginPortal()` |
| namespace / applicationId | `com.karrar.downloadmanager` |

New verified dependencies (2026-12-01): Room 2.8.5, OkHttp 5.5.1, Media3 1.11.1, core-ktx 1.19.1, material-icons-extended 1.7.8, JUnit 4.13.2, kotlinx-coroutines-test 1.11.0.

**Documented CI note:** AGP 9.1.0 reports max recommended compile SDK 36; official docs also say it supports API 36.1, and Material 3 1.5.0 requires 37; `android.suppressUnsupportedCompileSdk` covers 37, which is why `platforms;android-37.0` (not `android-37`) is used. An attempt to build CI at compileSdk 36 failed `checkDebugAarMetadata`, confirming 37 is required.

## 4. GitHub Actions results (this delivery)

| Run | Workflow | Scope | Result |
| --- | --- | --- | --- |
| `46595417488` | Android CI | main @ `fcd2cde` | **success** — unit tests, lint, assembleDebug |
| `46591601062` | Android CI | main @ `797fa78` | failure (lint; fixed) |
| `46608323936` | Android Signed Release | tag `v1.0.0` @ `05fd5fb` | **success** — unit tests, lint, signed `assembleRelease`, `apksigner verify`, artifact, GitHub Release |
| `46611020495` | Android Signed Release | `v1.0.0`, workflow_dispatch | **success** — all steps incl. publish |
| `46610170654` | Android Signed Release | `v1.0.0`, workflow_dispatch | failure (alias case; fixed) |

- **Latest CI run:** `https://github.com/Nightjar-source/UniversalDownloader/actions/runs/46595417488`
- **Latest release run:** `https://github.com/Nightjar-source/UniversalDownloader/actions/runs/46611020495`
- **Tests:** 32 passed in CI. Lint: passed. (No remaining disclosed failures in latest green runs.)
- **Artifacts:** `debug-apk`, `reports`, `signed-release-apk`; keystore/secrets never uploaded.

## 5. APK release link

- **Release page:** https://github.com/Nightjar-source/UniversalDownloader/releases/tag/v1.0.0
- **Signed APK (official artifact):** https://github.com/Nightjar-source/UniversalDownloader/releases/download/v1.0.0/app-release.apk
- **CI artifact:** `signed-release-apk` on the release run; `debug-apk` on CI.
- **Variant:** `release` (`app-release.apk`), V1+V2 signing, key alias `nightjar`, minSdk 24 / targetSdk 37, no shrink/minify. Signature verified in CI with `apksigner verify --print-certs`.
- **Signing:** user-provided official keystore `Nightjar.keystore` + `KEYSTORE_PASSWORD`/`KEY_PASSWORD`, configured as four GitHub Actions Secrets on this repo; nothing key-related committed. (See `docs/SECURITY.md`.)

## 6. Known bugs and limitations

- **No platform VERIFIED.** Only direct public media URLs (`LIMITED`). Platform adapters recognise URLs and return honest unsupported errors.
- Foreground-service behaviour on some OEM/API combinations isn't covered by automated tests; no instrumented/Robolectric tests in CI.
- Pause/resume requires a server supporting `Range`; otherwise it restarts. No FFmpeg merging, no MediaStore (app-specific storage + FileProvider), no UI tests in CI yet, no minification, no Navigation 3, no org shared-secret reuse across repos.
- `SafeDns` does not pin DNS; HTTP (non-TLS) URLs are allowed per contract; review secrets scope.
- Reference `caliq5` had stale comments vs catalog; catalog used. Reference uses compileSdk 37 with suppression; CI uses `platforms;android-37.0`.

## 7. What still requires your approval or action

- **Revoke** the classic PAT previously pasted in chat; it was not used/stored by this work, but it is exposed.
- The signing keystore backup responsibility remains yours (keystore + passwords stored in GitHub Secrets; not in repo).
- Any change to the reference Gradle baseline (e.g., raising targetSdk, enabling minification, adding FFmpeg/yt-dlp/Chaquopy, adding Navigation3/adaptive, changing module structure) needs your explicit approval.
- Going from `LIMITED`/`EXPERIMENTAL` to `VERIFIED` requires permitted live tests + recorded evidence.
