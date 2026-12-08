# Third-party license audit

**Last updated:** 2026-12-04. **`vargHQ` MIT ≠ all bundled components MIT.**
Not legal advice; verify before shipping. Components are marked by where they
actually live: `:app` (shipped releases) vs `:media-extraction-poc`
(Proof-of-Concept module, CI artifacts only).

## Verified component table

| Component | License (verified) | Where used | Status | Attribution / distribution / source disclosure | Notes |
| --- | --- | --- | --- | --- | --- |
| `vargHQ/social-media-video-downloader` (`@vargai/video-downloader` 0.1.0) | **MIT** © varg (`LICENSE` read in vendored copy) | `poc-extraction/vdl-vendored/` reference + `VdlKotlin.kt` port | vendored reference; **not built, not shipped** | include MIT + copyright text | MIT does **not** extend to anything it shells out to |
| **youtubedl-android** (`io.github.junkfood02.youtubedl-android:library|ffmpeg:0.18.1`) | **GPL-3.0** (upstream `LICENSE` + GitHub API license field, 2026-12-02) | **`:app` (since 2026-12-03) and `:media-extraction-poc`** | real `YtDlpAdapter` in `:app` for page URLs; also in the isolated PoC | GPL-3.0 obligations now apply to shipped `:app` releases: include license text, offer complete corresponding source (this repo), no additional restrictions | version `0.18.1` verified as Maven Central `latest == release`; upstream repo `yausername/youtubedl-android` |
| yt-dlp (bundled inside the youtubedl-android AAR as `R.raw.ytdlp` + executed with bundled Python) | **Unlicense** (core) + **per-extractor licenses** (e.g. various YouTube-related clauses) | transitively inside PoC APK | bundled by upstream, not by us directly | per-component notices must accompany distribution; extractor licenses reviewed before shipping beyond PoC | the real extraction engine |
| FFmpeg (`:ffmpeg:0.18.1` AAR, `libffmpeg.so` + `libffmpeg.zip.so`) | **LGPL-2.1+ or GPL-2+ depending on upstream build flags** (not verified for this build) | **`:app` and `:media-extraction-poc`** | required for video+audio merging and the MP3 path (~34 MB per ABI) | full FFmpeg notices; LGPL relink/source obligations or GPL source obligations — **verify upstream build configuration before any distribution** | used for merging/`--merge-output-format` and `--extract-audio` |
| **aria2c** (`:aria2c:0.18.1` AAR, `libaria2c.so`, 20,262,052 bytes) | **GPL-2.0-or-later** (aria2 project; upstream of the wrapper) | **`:media-extraction-poc` only** | used with `--downloader libaria2c.so` in the PoC; removed from `:app` in 1.5.3 (never passed `--downloader`, so the ~6 MB/ABI binary was dead weight) | GPL-2.0 notices + source offer apply only to PoC artifacts | artifact + 4 ABIs verified from the published AAR; Maven Central `release=0.18.1`; official upstream README documents this setup |
| Python runtime (bundled `libpython.zip.so`, extracted at init) | **PSF Python License** (+ bundled stdlib module licenses) | **`:app` and `:media-extraction-poc`** | bundled by upstream | include PSF license text with distribution | no Chaquopy involved |
| Transitive deps of youtubedl-android 0.18.1 (from the published POM, read 2026-12-02): `kotlin-stdlib-jdk8:1.7.22`, `common:0.18.1`, `androidx.appcompat:appcompat:1.4.2`, `androidx.core:core-ktx:1.8.0`, `jackson-databind/annotations:2.11.1`, `commons-io:2.5` | Apache-2.0 (Kotlin/AndroidX/Jackson), **Apache-2.0** (commons-io) | PoC APK (runtime) | transitively included by Gradle | standard Apache-2.0 notices | Gradle resolves newer versions where `:app`/PoC request them (e.g. core-ktx 1.19.1) |
| AndroidX Compose / Media3 / Room / DataStore / activity-core-ktx / lifecycle | Apache-2.0 (Kotlin JetBrains artifacts where noted) | `:app` + PoC | integrated | include AndroidX/Kotlin notices | versions pinned in `gradle/libs.versions.toml` |
| OkHttp 5.5.1 | Apache-2.0 | `:app` + PoC | integrated | notice | |
| JUnit 4.13.2 / Jackson-databind 2.11.1 (test-only) | Apache-2.0 | unit tests only | test classpath | notices not required for test-only use in internal builds | Jackson version deliberately matches the engine's runtime version |
| project own code | project owner's choice | `:app` + PoC | — | independently licenseable | |

## Requirements satisfied / pending before distributing a bundled engine

- **Satisfied for the PoC as a CI artifact:** GPL-3.0 source availability
  (this repository contains the complete build inputs), dependency versions
  pinned and provenance-documented, no silent binary downloads (the extractor
  updater is a single explicit user-confirmed action on the stable channel from
  the extractor's own release feed; `RepoPolicyTest` enforces that), checksums
  not applicable (deps come from Maven Central over TLS with Gradle verification).
- **Pending before shipping anything beyond a PoC:** confirm FFmpeg build
  flags (LGPL vs GPL), include full third-party notices (yt-dlp per-extractor
  licenses, FFmpeg, Python/PSF, Apache-2.0 texts), decide app-license
  compatibility with GPL-3.0 linkage, ABI/`extractNativeLibs` review, and a
  legal review of ToS exposure per platform for permitted content only.

## Status

**`:app` links `:karrar-downloader`, which `api`s GPL-3.0
youtubedl-android + bundled yt-dlp + Android CPython + QuickJS + FFmpeg.**
`:karrar-downloader` is a mergeable Android library. `:app` also
initializes the real `YtDlpMediaExtractionEngine`. Direct-media/OkHttp and
Media3 remain in use. No final legal/distribution claim is made; verify FFmpeg
flags, notices, GPL source offer, ABI, and per-platform terms before shipping.
**`:media-extraction-poc` links GPL-3.0 youtubedl-android + aria2c + its bundled
yt-dlp/FFmpeg/Python** and is built as a separate APK for verification; it is
not part of any signed release. No final-distribution claim is made.

Karrar adds no cookie capture, credential injection, DRM bypass, impersonation,
or anti-bot bypass. Engine update is explicit stable-channel only.
