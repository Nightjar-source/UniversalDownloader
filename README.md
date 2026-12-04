# Karrar Tube Download (Android)

A professional SnapTube-style media downloader. **App name:** Karrar Tube Download · **Package / applicationId:** `com.karrar.downloadmanager` · **Gradle project:** `KarrarDownloadManager`.

An offline-first Android app for saving **public media you are allowed to keep**. Paste a direct media URL, inspect available formats, and download with honest progress. Your downloaded library, playback, search and settings work without internet.

**This app does not promise support for any social platform.** Page links go through a real bundled yt-dlp engine and, when the engine cannot start or returns nothing, a dependency-free extractor that reads public Open Graph/Twitter/JSON-LD media files. Both are reported as `EXPERIMENTAL` until lawful, repeatable per-site tests exist, and direct media URLs are handled by the built-in downloader. It never bypasses DRM, paywalls, logins, private accounts or anti-bot protections, and never collects cookies or credentials. See [`docs/PLATFORM_SUPPORT.md`](docs/PLATFORM_SUPPORT.md).

## Stack

Kotlin · Jetpack Compose · Material 3 · Coroutines/Flow · Room · DataStore · OkHttp · Media3 · foreground service. Gradle/AGP/Kotlin/JDK/SDK versions mirror the audited reference project exactly — see [`docs/REFERENCE_GRADLE_AUDIT.md`](docs/REFERENCE_GRADLE_AUDIT.md).

## Documentation

| Document | Purpose |
| --- | --- |
| `docs/ENGINEERING_SPEC.md` | Product and engineering requirements |
| `docs/REFERENCE_GRADLE_AUDIT.md` | Exact reference Gradle baseline and how it is mirrored |
| `docs/DEPENDENCY_PROVENANCE.md` | Where every new dependency version came from |
| `docs/PLATFORM_SUPPORT.md` | Platform research, URL patterns and honest status |
| `docs/SECURITY.md` | Security and privacy decisions |
| `docs/ARCHITECTURE.md` | Modules, data flow, adapter contract, how to add an adapter |
| `docs/BUILD_AND_RELEASE.md` | CI/release workflows and signing-secret setup |
| `docs/TESTING.md` | Test inventory and QA checklist |
| `docs/ENVIRONMENT_AND_GITHUB_AUDIT.md` | Environment findings and the GitHub blocker |

## Build and release

All builds run on GitHub Actions — never on a local machine.

- `.github/workflows/android-ci.yml` — unit tests, lint, debug APK, reports.
- `.github/workflows/android-release.yml` — verifies signing secrets, builds and signs a release APK, verifies the signature, publishes a GitHub Release.

See `docs/BUILD_AND_RELEASE.md` for the required secrets. The release job fails closed if any signing secret is missing.

## Status

All builds run on **GitHub Actions** (never locally). `Android CI` runs unit tests, lint, debug assembly, R8 minify and a **signed per-ABI release build**. CI is green; the latest published release is `v1.1.0`, and **1.2.0** (versionCode 120, signed `app-arm64-v8a-release.apk` + `app-armeabi-v7a-release.apk`) is published with the CI run id and artifact checks recorded in the release notes. See `docs/BUILD_AND_RELEASE.md`.

No platform is `VERIFIED`: no physical-device, per-platform permitted test is recorded. The bundled yt-dlp engine is `EXPERIMENTAL`, and its runtime was verified once on an x86_64 emulator in CI (run `46827080804`).

## Legal note

Use this app only for content you own, have permission to save, or that the source explicitly permits downloading. Respect copyright, privacy, platform terms and applicable law.
