# VargHQ → Android integration comparison

**Skill:** `varghq-android-downloader-integration`. **Date:** 2026-12-01. **Decision requires actual compatibility tests; none run here.**

VargHQ = Bun + TS wrapper around **`yt-dlp`** (+ FFmpeg). **Bun is not Android runtime.** On Android, must bridge to `yt-dlp` honestly.

| Approach | Mechanism | Android compat | Runtime | ABI/ARM64 | FFmpeg | Kotlin interop | Maintenance | Licenses | Verdict |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| **A Native Android `yt-dlp`** | `youtubedl-android` (e.g. `yausername/youtubedl-android`-style) | Investigate; not added | Python runtime required | Not verified | Bundled/paired | Kotlin-friendly (not verified) | Check upstream | MIT/LGPL/GPL + Python + FFmpeg + transitive | **Candidate; NOT integrated; needs PoC + version + license + CI** |
| **B Embedded Python `Chaquopy`** | `com.chaquo.python`, bundle `yt-dlp` | Not verified; needs PoC | Embedded CPython | Not verified | pair FFmpeg | JNI/Python; not verified | Check | Apache-2.0 + Python + bundled + yt-dlp + FFmpeg | **Candidate; NOT integrated; PoC mandatory** |
| **C native/JNI standalone `yt-dlp`** | standalone binary/JNI | Not verified; Android `exec` restrictions | Python/native | Not verified | pair FFmpeg | Not verified | updates/security hard | notices | **Candidate; NOT integrated; Android process + ABI + packaging + lifecycle check; no desktop binary assumed** |
| (reference only) `vargHQ` as-is | Bun + TS | **Not Android** | Bun | no | `vdl` shells `yt-dlp` | no | active | MIT + yt-dlp + FFmpeg | **NOT used as Android dep; reference only** |

## Selected for PoC (not for main app yet)
`youtubedl-android`-style **native `yt-dlp` (Approach A)** as primary, **`Chaquopy` (B)** secondary, **native/JNI (C)** tertiary, keeping `vargHQ` semantics + `MediaExtractionEngine`. **Not selected as shipped.** 

## PoC gate (before integrating into `:app`)
permitted public URL → real metadata → real format listing → quality selection → permitted download → safe storage → **Media3 playback** → cancel/error. No mocked evidence. Build on GitHub Actions on audited baseline. **If A fails, try B/C; don't abandon.** **Not executed; no `VERIFIED`.**

## Update & maintenance
Pin known `yt-dlp` + engine version; record upstream; checksums/signatures; **no silent arbitrary binary download/exec**; test before adopting; rollback; **`vdl update` not assumed in Android**. 

## What cannot be asserted
`youtubedl-android`/`Chaquopy`/`yt-dlp` versions, ARM64, build, output, license-clean, perf — **unverified here.** No claim "Bun works in Android" or "all 1800 sites".
