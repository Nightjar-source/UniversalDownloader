# VargHQ → Android integration comparison

**Skill:** `varghq-android-downloader-integration`. **Last updated:**
2026-12-02. **A decision requires actual compatibility tests; stage 4 (live
device run) is still pending — no `VERIFIED` claim.**

VargHQ = Bun + TS wrapper around **`yt-dlp`** (+ FFmpeg). **Bun is not an
Android runtime.** On Android the honest path is to run `yt-dlp` itself through
an Android-safe runner.

| Approach | Mechanism | Android compat | Runtime | ABI/ARM64 | FFmpeg | Kotlin interop | Maintenance | Licenses | Verdict |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| **A Native Android `yt-dlp`** | `io.github.junkfood02.youtubedl-android:library\|ffmpeg:0.18.1` (upstream `yausername/youtubedl-android`) | **minSdk 24 verified from upstream `library/build.gradle.kts` (matches this project)**; compile/test status: GitHub Actions | embedded Python + yt-dlp bundled in AARs; extracted at `init()` | ships `x86,x86_64,armeabi-v7a,arm64-v8a` per upstream README (device run pending) | bundled `:ffmpeg` AAR (`--ffmpeg-location` wired by the library) | **API verified from source** (`YoutubeDL`, `YoutubeDLRequest`, `VideoInfo`, callback `(Float, Long, String)`) and used in Kotlin | upstream release cadence; version pinned at `0.18.1` | **GPL-3.0** + yt-dlp Unlicense/per-extractor + FFmpeg LGPL/GPL + PSF Python + Apache-2.0 transitives (see `THIRD_PARTY_LICENSE_AUDIT.md`) | **SELECTED and integrated into `:media-extraction-poc`** (dependency, engines, Compose UI, unit tests). **Runtime behavior on a device: not yet observed.** |
| **B Embedded Python `Chaquopy`** | `com.chaquo.python` + bundled `yt-dlp` | not tested | embedded CPython | not tested | would need separate pairing | JNI/Python boundary | active | Apache-2.0 + Python + yt-dlp + FFmpeg | **Not needed while A works; kept as fallback if stage 3/4 fails.** Not integrated. |
| **C native/JNI standalone `yt-dlp`** | standalone binary/JNI | not tested; Android process/exec limits | Python/native | not tested | pairing | not verified | hard (updates/security) | notices | **Not attempted; would only be considered if A and B both fail.** |
| (reference only) `vargHQ` as-is | Bun + TS | **not Android** | Bun | no | shells `yt-dlp` on desktop | no | active | MIT + yt-dlp + FFmpeg | **Never an Android dependency; reference semantics only** (`after_move` marker, `bv*+ba/b`, `--no-mtime`, progress lines) |

## What was actually built (stage status)

1. **Kotlin + engine wiring + unit tests** — DONE in
   `media-extraction-poc/` (`YtDlpPocEngine`, `DirectHttpPocEngine`,
   `VideoInfoMapper`, `YtDlpOutputParser`, `EngineRouter`, `PocViewModel`,
   `PocScreen`, 5 test classes). The mock engine lives in `src/test` only.
2. **Build (compile / unit tests / lint)** — **VERIFIED** by GitHub Actions run
   `46752575952` (commit `2602821`, 2026-12-02): 65 tests, 0 failures (33 of
   them PoC tests incl. the Jackson parse→map pipeline), lint clean, both APKs
   assembled on the AGP 9 / Kotlin 2.4 / compileSdk 37 / JDK 21 baseline.
3. **`yt-dlp` runtime compatibility on Android** — packaging prerequisites
   implemented and **compiling** (`jniLibs.useLegacyPackaging=true`,
   `minSdk 24` match verified). Actual init/`--dump-json`/progress/merge
   behavior on a device: **pending**.
4. **Live permitted public sample → download → playback** — **pending a
   device + network**. This is the gate for any `VERIFIED`/platform status
   change.

## PoC gate (before integrating into `:app`)

permitted public URL → real metadata → real format listing → quality
selection → permitted download → safe storage → **Media3 playback** →
cancel/error handling. No mocked evidence, no status change from stages 1–2.
`:app` remains on `DirectMediaAdapter` until this gate passes and merging is a
deliberate, documented decision.

## Update & maintenance

Pin `0.18.1` (provenance in `libs.versions.toml`); record upstream; no silent
arbitrary binary download/exec (`updateYoutubeDL` deliberately unused — no
`vdl update` equivalent); test before adopting any upgrade; keep rollback
possible by reverting the pinned version.

## What cannot be asserted

Device behavior, ARM64 runtime, end-to-end success, per-platform extraction
success, ToS exposure per platform, FFmpeg build flags — **unverified here.**
No claim that "Bun runs on Android" or that "all 1800 sites work".
