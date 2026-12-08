# Dependency provenance

All baseline versions come from `caliq5`'s version catalog (see `REFERENCE_GRADLE_AUDIT.md`). New dependencies were added only where required by the specification, and their versions were read from authoritative metadata on **2026-12-01** rather than guessed.

| Dependency | Version | Source of truth | Why added |
| --- | --- | --- | --- |
| `androidx.room:room-runtime`, `room-ktx`, `room-compiler` | 2.8.5 | Google Maven `maven-metadata.xml` (`<release>2.8.5`, lastUpdated 2026-09-09) | Persistent download queue and offline library |
| `com.google.devtools.ksp:symbol-processing-gradle-plugin` | 2.3.14 | Maven Central `maven-metadata.xml` + GitHub release 2.3.14 (2026-11-13); release notes reference Kotlin 2.4 module-name support | Room code generation (KSP2, compatible with Kotlin 2.4.20). Official AGP 9 guide requires KSP ≥ 2.3.6; satisfied. |
| `com.squareup.okhttp3:okhttp` | 5.5.1 | Maven Central `maven-metadata.xml` (`<release>5.5.1`, lastUpdated 2026-10-22) | Direct HTTP transfers, HEAD/Range probing, DNS-level SSRF guard |
| `androidx.media3:media3-exoplayer`, `media3-ui` | 1.11.1 | Google Maven `maven-metadata.xml` (latest stable; 1.12.0-rc01 deliberately not used) | Offline local playback |
| `androidx.core:core-ktx` | 1.19.1 | Google Maven `maven-metadata.xml` (latest stable; 1.20.0-alpha01 not used) | FileProvider, foreground-service start helpers |
| `androidx.compose.material:material-icons-extended` | 1.7.8 | Google Maven `maven-metadata.xml` | Navigation and action icons |
| `junit:junit` | 4.13.2 | Established stable release | JVM unit tests (no extra mocking framework needed; fakes are hand-written) |
| `androidx.compose.material3.adaptive:adaptive` | 1.3.0 | Google Maven `group-index.xml` (1.3.0 stable; 1.4.0-alpha03 deliberately not used), `adaptive-android-1.3.0.module` requires `window-core:1.5.0` | Official window size classes (`currentWindowAdaptiveInfoV2()`) for the adaptive shell, replacing `BoxWithConstraints` |
| `io.github.junkfood02.youtubedl-android:library`, `:ffmpeg` | 0.18.1 | Maven Central metadata (`latest == release == 0.18.1`) and the published AARs (4 ABIs, `minSdk 24`, `res/raw/ytdlp`) | Real extraction engine in `:app`; GPL-3.0 terms recorded in `THIRD_PARTY_LICENSE_AUDIT.md`. aria2c 0.18.1 is PoC-only since 1.5.3 |

## Deliberately not added

- **Chaquopy** — the youtubedl-android wrapper already ships its own Python runtime; a second Python integration would duplicate ~50 MB per ABI.
- **WorkManager** — a foreground service plus Room-backed reconciliation covers user-initiated transfers at the audited target SDK without an extra dependency. Interrupted work is explicitly marked failed and offered for retry rather than silently resumed.
- **Hilt / Coil / MockK / Turbine** — unnecessary for the current scope; fakes and Compose-native APIs are used instead.
- **Ads, widgets, Navigation 3, profile installer** — present in the reference catalog for the reference app's features, but unused here. Catalog entries are preserved; the Gradle plugins/dependencies are not applied.

Minification is enabled for `:app` release builds (`isMinifyEnabled`, `isShrinkResources`, `android.enableR8.fullMode=true`) with keep rules for the engine and Jackson; CI runs `:app:minifyReleaseWithR8` and builds the signed release on every push.
