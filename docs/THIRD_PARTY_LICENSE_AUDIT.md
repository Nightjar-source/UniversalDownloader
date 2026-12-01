# Third-party license audit

**Date:** 2026-12-01. **`vargHQ` MIT ≠ all bundled components MIT.** Not legal advice; verify before shipping.

| Component | License (as known/verified) | Status | Attribution / distribution / source disclosure | Notes |
| --- | --- | --- | --- | --- |
| `vargHQ/social-media-video-downloader` `@vargai/video-downloader` 0.1.0 | **MIT** © varg (`LICENSE` verified) | vendored reference + Kotlin port; **not built** | include MIT + copyright; no NOTICE needed; check transitive | **not** apply MIT to everything bundled |
| **yt-dlp** | Unlicense (code) + per-extractor licenses | **not bundled** | per-component notices | core `vargHQ` engine; not integrated |
| **FFmpeg** | LGPL v2.1+ **or GPL** depending on build flags | **not bundled** | full notices; LGPL relink; source if GPL; not ship until reviewed | merging/MP3; not integrated |
| **Bun** | MIT (Bun) | **not on Android** | n/a | `vargHQ` runtime; not an Android dep |
| **Python runtime / Chaquopy** | PSF + **Apache-2.0 (Chaquopy)** + bundled libs | **not bundled** | Python license + notices; size | PoC required |
| **youtubedl-android** | check upstream (often MIT) + bundled `yt-dlp` + FFmpeg + Python | **not bundled** | verify + notices | candidate A; verify version/license + CI |
| AndroidX Compose/Media3/Room/DataStore/activity-core-ktx/serialization-KSP | Apache-2.0 (Kotlin JetBrains where noted) | **integrated** | include AndroidX/Kotlin notices | match audited versions |
| OkHttp | Apache-2.0 | integrated | notice | |
| project own code | (your choice) | | | independently licenseable |

## Requirements to satisfy before distributing a bundled engine
license names; attribution; distribution obligations; source disclosure; compatibility with your app license + distribution model; full third-party notices incl native binaries; no silently downloading/executing unverified artifacts; checksums/signatures; rollback. 

## Status
**No engine bundled. `vargHQ` MIT reference + port only. `yt-dlp`/FFmpeg/Python/Android-bridge not shipped. No final-distribution claim.**
