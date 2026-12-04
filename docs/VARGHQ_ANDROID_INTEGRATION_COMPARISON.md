# VargHQ → Android integration comparison

**Skill:** `varghq-android-downloader-integration`. **Last updated:**
2026-12-02. **Stages 1–3 verified and stage 4 verified on an x86_64 emulator
(run `46827080804`); a physical device run is still pending — no `VERIFIED`
platform claim.**

VargHQ = Bun + TS wrapper around **`yt-dlp`** (+ FFmpeg). **Bun is not an
Android runtime.** On Android the honest path is to run `yt-dlp` itself through
an Android-safe runner.

| Approach | Mechanism | Android compat | Runtime | ABI/ARM64 | FFmpeg | Kotlin interop | Maintenance | Licenses | Verdict |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| **A Native Android `yt-dlp`** | `io.github.junkfood02.youtubedl-android:library\|ffmpeg:0.18.1` (upstream `yausername/youtubedl-android`) | **minSdk 24 verified from upstream `library/build.gradle.kts` (matches this project)**; compile/test status: GitHub Actions | embedded Python + yt-dlp bundled in AARs; extracted at `init()` | ships `x86,x86_64,armeabi-v7a,arm64-v8a` per upstream README **and confirmed inside the published 0.18.1 AARs (2026-12-02)**; x86_64 runtime verified on emulator, ARM64 device pending | bundled `:ffmpeg` AAR (`--ffmpeg-location` wired by the library) | **API verified from source** (`YoutubeDL`, `YoutubeDLRequest`, `VideoInfo`, callback `(Float, Long, String)`) and used in Kotlin | upstream release cadence; version pinned at `0.18.1` | **GPL-3.0** + yt-dlp Unlicense/per-extractor + FFmpeg LGPL/GPL + PSF Python + Apache-2.0 transitives (see `THIRD_PARTY_LICENSE_AUDIT.md`) | **SELECTED and integrated into `:media-extraction-poc`** (dependency, engines, Compose UI, unit tests). **Runtime verified on an x86_64 API 30 emulator (run `46827080804`): init + real extraction + real download + decodable output; physical ARM64 device still pending.** |
| **B Embedded Python `Chaquopy`** | `com.chaquo.python` + bundled `yt-dlp` | not tested | embedded CPython | not tested | would need separate pairing | JNI/Python boundary | active | Apache-2.0 + Python + yt-dlp + FFmpeg | **Not needed while A works; kept as fallback if stage 3/4 fails.** Not integrated. |
| **C native/JNI standalone `yt-dlp`** | standalone binary/JNI | not tested; Android process/exec limits | Python/native | not tested | pairing | not verified | hard (updates/security) | notices | **Not attempted; would only be considered if A and B both fail.** |
| (reference only) `vargHQ` as-is | Bun + TS | **not Android** | Bun | no | shells `yt-dlp` on desktop | no | active | MIT + yt-dlp + FFmpeg | **Never an Android dependency; reference semantics only** (`after_move` marker, `bv*+ba/b`, `--no-mtime`, progress lines) |

## What was actually built (stage status)

1. **Kotlin + engine wiring + unit tests** — DONE in
   `media-extraction-poc/` (`YtDlpPocEngine`, `DirectHttpPocEngine`,
   `VideoInfoMapper`, `YtDlpOutputParser`, `EngineRouter`, `PocViewModel`,
   `PocScreen`, 6 test classes). The mock engine lives in `src/test` only.
2. **Build (compile / unit tests / lint)** — **VERIFIED** by GitHub Actions run
   `46752575952` (commit `2602821`, 2026-12-02): 65 tests, 0 failures, lint
   clean, both APKs assembled on the AGP 9 / Kotlin 2.4 / compileSdk 37 /
   JDK 21 baseline (later runs: 66 tests).
3. **`yt-dlp` runtime compatibility on Android** — **VERIFIED on an x86_64
   API 30 emulator** by GitHub Actions run `46827080804` (commit `65e2cfa`,
   2026-12-02): bundled Python + yt-dlp + FFmpeg init, real `--dump-json`
   extraction of a permitted public sample — 3/3 instrumented tests passed.
   Caveat: emulator, not a physical ARM64 handset.
4. **Live permitted public sample → download → decodable file** — **VERIFIED
   on the same emulator run `46827080804`**: real transfer of a direct public
   MP4 to app storage + `MediaMetadataRetriever` duration > 0.
   **Physical device run still pending** — this is the remaining gate for a
   full stage-4 claim; no `VERIFIED` platform status changes regardless
   (emulator + one direct file URL ≠ social-platform support).

## PoC gate (before integrating into `:app`)

permitted public URL → real metadata → real format listing → quality
selection → permitted download → safe storage → **decodable output** →
cancel/error handling. No mocked evidence.

**Status after run `46827080804` (2026-12-02, x86_64 API 30 emulator):**
metadata ✓, format listing ✓, real download ✓, safe storage ✓, decodable
output ✓ (`MediaMetadataRetriever` duration > 0 — the Media3 UI play button
itself was not exercised by the automated test). Still open: physical ARM64
device, on-device UI interaction, cancel/error behavior on a live transfer.
`:app` remains on `DirectMediaAdapter` until the gate fully passes and
merging is a deliberate, documented decision.

## Update & maintenance

Pin `0.18.1` (provenance in `libs.versions.toml`); record upstream; no silent
arbitrary binary download/exec (the only updater is the user-confirmed,
stable-channel official release action in `YtDlpAdapter.updateEngine`; there is
no `vdl update` equivalent); test before adopting any upgrade; keep rollback
possible by reverting the pinned version.

## What cannot be asserted

**Physical device behavior, ARM64 runtime, the Compose/Media3 UI playback
button, cancel/error during a live transfer, per-platform extraction success,
ToS exposure per platform, FFmpeg build flags** — still unverified. (x86_64
emulator init/extraction/download/decodability IS verified — run
`46827080804`.) No claim that "Bun runs on Android" or that "all 1800 sites
work".
