# Engineering specification

## Product

A native Android, offline-first application for organising and downloading **user-authorized** media from sources that explicitly permit it. The local library, playback, search, history, settings and file management work offline. Resolving and downloading remote media require internet.

## Configuration authority

Kotlin + Jetpack Compose + Material 3. The Gradle/AGP/Kotlin/Compose/JDK/SDK baseline must match `C:\Users\kar\StudioProjects\22222\caliq5`; see `REFERENCE_GRADLE_AUDIT.md`. Versions are never invented or upgraded merely because newer ones exist. GitHub-hosted Actions are the only place for Gradle builds, tests, lint, signing and APK packaging.

## Status vocabulary

- **VERIFIED** — automated and manual lawful tests pass, with evidence and last-tested date.
- **LIMITED** — only specific media types/account states/formats work.
- **EXPERIMENTAL** — adapter exists but full verification is incomplete.
- **UNAVAILABLE** — no reliable permitted method.
- **DISABLED** — disabled for policy, legal, security or reliability reasons.

No platform is VERIFIED in this delivery. See `PLATFORM_SUPPORT.md`.

## Architecture

Package-separated clean architecture in a single native module: `core` (model, network, security, storage, database, download, design system), `platform/adapters`, and `feature` (home, download, library, player, settings). Manual DI via `AppContainer`. Coroutines/Flow for async work, Room for persistence, DataStore for preferences, OkHttp for permitted transfers, Media3 for local playback.

## Adapter contract

`PlatformAdapter` exposes ID/name, canonical and short domains, URL recognition, capabilities with explicit status/evidence/auth requirement, typed errors, metadata resolution and media info. Adapters are selected by `AdapterRegistry`; unsupported platforms return a typed error rather than fake functionality.

## Download lifecycle

States: `QUEUED`, `RESOLVING`, `DOWNLOADING`, `MERGING`, `COMPLETED`, `FAILED`, `PAUSED`, `CANCELLED`. Requirements: persistent queue, bounded concurrency, honest measured progress, retry/backoff, cancellation, resume only when the source supports ranges, duplicate detection, low-storage handling, temp-file cleanup and atomic finalisation.

## Offline requirements

Offline: library, playback, search/filter, history, metadata, sorting, rename/delete/share, settings. Online only: remote resolution, remote metadata, downloads, support updates. Clear offline/network states are shown.

## UI requirements

Samsung One UI-inspired hierarchy with Material 3: clean typography, rounded surfaces, meaningful elevation, purposeful spring-like motion, haptics where appropriate. Adaptive phone/foldable/tablet layouts use the official Material 3 Adaptive window size class (`currentWindowAdaptiveInfoV2()`, 600/840/1200/1600dp breakpoints) with the expressive `ShortNavigationBar` for compact/medium and the collapsible `WideNavigationRail` for expanded/large/extra-large windows. Arabic RTL and English LTR, dynamic colour, dark/light/system themes, accessibility semantics, scalable type, reduced-motion respect.

## Security

URL scheme/host/redirect/DNS/path validation; SSRF, traversal, oversized-response and resource-exhaustion protection; no shell command construction from user input; redaction of signed URL parameters; no credential or cookie collection; Keystore only if genuinely required; reviewed exported components, permissions and scoped storage. Full details in `SECURITY.md`.

## Deliverables

Complete source, Gradle audit, build/release instructions, architecture and adapter docs, platform matrix with evidence, security/privacy docs, CI and signed-release workflows, test reports and disclosed limitations.
