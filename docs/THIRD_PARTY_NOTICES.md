# Third-party notices

## Research reference (not integrated as a dependency)

- **vargHQ/social-media-video-downloader** — `@vargai/video-downloader` v0.1.0
  - URL: https://github.com/vargHQ/social-media-video-downloader
  - **License: MIT** © varg (verified `LICENSE`, 2026-12-01). MIT permits use, modification, merge, publish, distribute, sublicense, sell, provided the copyright + permission notice is included.
  - **What it is:** TypeScript + **Bun** CLI/library wrapper on **yt-dlp** (+ optional **FFmpeg**); `src/index.ts` module + `vdl` CLI. **Not a Kotlin Android library.**
  - **What we take:** architecture/honesty patterns for `UniversalExtractionEngine`, `getInfo`, progress, MP4 h264+aac normalization, audio MP3, quality cap (`maxHeight`/`-q`), playlist/carousel, `supportedsites`, no-DRM/no-paywall statement, `YTDLP_PATH`/`FFMPEG_PATH`, honest "sites change / update" note.
  - **What we do NOT take:** `-c/--cookies-browser`/`--cookies` reuse of **browser session/login cookies** (conflicts with this app's no-credential-collection + no login/private-account access + no session-stealing policy); `-u/--upload` (no uploading local media without explicit consent; no varg); "1800+ sites" claims; `varg.*`/`VARG_API_*`; Bun runtime.
  - **Not added** as a dependency: cannot integrate a TS+Bun package into Kotlin Android; cannot verify Android/ARM64 packaging + yt-dlp + FFmpeg + build + licensing + output here; **no PoC executed**; no `VERIFIED`. Its own login-cookie feature is intentionally excluded.

## Engines evaluated, not integrated (no false provenance)

- **yt-dlp** — Unlicense (code) + per-extractor licenses + FFmpeg terms. Verification pending (Android packaging/Chaquopy/ARM64/license/output).
- **Chaquopy** — Apache-2.0 + Python + bundled libraries. PoC pending.
- **FFmpeg** — LGPL/GPL depending on build; notices required. Binary provenance pending; not integrated.
- **AndroidX Media3** (1.11.1) — Apache-2.0; integrated (playback). `media3-transformer` not added.
- **OkHttp** (5.5.1) — Apache-2.0; integrated.
- **Room** (2.8.5) / **DataStore** (1.3.0) / **KSP** (2.3.14) — Apache-2.0; integrated.
- Compose/Material3 (BOM 2026.11.01, M3 1.5.0) / Kotlin 2.4.20 / AGP 9.1.0 / Gradle 9.4.1 — Apache-2.0/JetBrains; integrated.

Before any engine above is shipped, verify: clean GitHub Actions build on the audited baseline, permitted public sample end-to-end (link→metadata→thumbnail→qualities→download→save→playback), no DRM/paywall/login/private-account/anti-bot/rate-limit bypass, no credential/cookie collection, no upload, ARM64/JNI, size/perf, full license + notices, and a signed release. 

Nothing in this section is added to the shipped app; local-only; nothing pushed/published.
