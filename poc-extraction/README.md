# PoC: Universal Extraction Engine (local, non-destructive, NOT VERIFIED)

**Status:** experimental skeleton. Not part of the `:app` Gradle build. Not pushed. Not compiled. Not executed. No fake/static results. No PoC success is claimed.

## Goal
Test integrating a real, permitted extraction engine behind `UniversalExtractionEngine`, isolated from the working app, before adopting anything in `:app`. Acceptance would require a real, allowed public sample + metadata + thumbnail + qualities + permitted download + save + playback, recorded with evidence.

## Architecture under test
```
UI Kotlin + Compose
 → UniversalExtractionEngine (choose engine per platform + URL)
   → yt-dlp (optional, NOT integrated; would need Chaquopy/Python + verification)
   → independent PlatformAdapters
   → DirectMediaAdapter (already in :app, permitted public direct media)
   → FFmpeg / Media3 Transformer (merge/convert permitted non-DRM only, NOT integrated)
 → DownloadManager (already in :app)
```
DirectMediaAdapter is **not** the only path; yt-dlp would be **not** the only path. Recognition != permitted download.

## Reference read: vargHQ/social-media-video-downloader

Read `https://github.com/vargHQ/social-media-video-downloader` (`@vargai/video-downloader` v0.1.0, **MIT**, TypeScript + **Bun** on yt-dlp + optional FFmpeg; `getInfo`, progress, MP4 h264+aac, MP3, `maxHeight`, playlists/carousels, `supportedsites`, no-DRM/no-paywall). 
- **Not added** to Kotlin Android (not a Kotlin lib; needs Bun + yt-dlp + FFmpeg; can't verify Android/ARM64 + license + output here; no PoC run). 
- Take architecture + honesty patterns for `UniversalExtractionEngine`. 
- **Do NOT take** `-c/--cookies-browser`/`--cookies` (browser session/login cookies; conflicts with no-credential + no login/private access + no session-stealing), `-u` upload, `varg.*`, `VARG_API_*`, or "1800+ sites" claims. See `../docs/THIRD_PARTY_NOTICES.md`.

## Candidate engines to verify (NOT excluded pre-verification; verification required)
- **yt-dlp** (Unlicense code + per-extractor + FFmpeg terms). Android packaging unclear; needs Python + Chaquopy; ARM64; size; maintenance; output verification. **Not added.**
- **Chaquopy** (Apache-2.0 + Python + bundled libs) Python-on-Android bridge. PoC required. **Not added.**
- **FFmpeg** / **Media3 Transformer** for merge/convert of permitted non-DRM media. Binary provenance; ABI; build flags; LGPL/GPL + notices. **Not added.**
- Android-native adapters + DirectMedia + OkHttp. **Only DirectMediaAdapter integrated.**

## Required evidence before adoption
- Clean build on GitHub Actions (no local Gradle) matching audited baseline.
- Public permitted sample: link → metadata → thumbnail → list real qualities/formats → download permitted sample → atomic save → **play in app**.
- No DRM/paywall/login/private-account/anti-bot/rate-limit bypass; no invented API; no stolen cookies/sessions.
- Licensing + third-party notices; ARM64 + JNI; size/perf; stability.

## Status of this PoC
- No engine added; no fake samples; no claims.
- Cannot run a real build/download/playback in this session (no local Gradle build + no remote push for CI + no reliable network + no permitted live sample + no device + web search HTTP 402).
- Local-only; nothing pushed/published.
