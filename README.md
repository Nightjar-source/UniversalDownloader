# Universal Downloader (Android)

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

Source and workflows are complete, but **no GitHub Actions run has occurred** because this environment has no secure GitHub authorization. The PAT supplied in chat was deliberately not used and must be revoked. No build, test or release success is claimed until an Actions run is available. See the final engineering report for details.

## Legal note

Use this app only for content you own, have permission to save, or that the source explicitly permits downloading. Respect copyright, privacy, platform terms and applicable law.
