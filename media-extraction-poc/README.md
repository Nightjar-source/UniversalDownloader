# media-extraction-poc

Standalone, isolated Android PoC for a real media extraction engine. **Not wired into `:app`. Not in `settings.gradle.kts`. Not built. Not pushed. NOT VERIFIED.** No fake data. 

## Stages (kept separate, honest)
1. Kotlin code + `PocMediaExtractionEngine` + real permitted logic + unit tests. **NOT equal build.**
2. Build (needs allowed build; not local weak PC; no Gradle here).
3. `yt-dlp` Android compatibility (`youtubedl-android` vs `Chaquopy` vs native/JNI; Python; ABI/ARM64; version; **clone of `youtubedl-android` failed; API unverified; NOT added**).
4. Live permitted public sample download + Media3 playback on a device. **NOT executed.**

## Reference
`vargHQ/social-media-video-downloader` (**MIT**) real `yt-dlp` engine; `vargHQ` itself is Bun+TS, **not Android**. See `../docs/VARGHQ_*`, `../docs/THIRD_PARTY_LICENSE_AUDIT.md`. `vargHQ` not copied as Bun commands; `VDL_*` semantics reused. `-c/--cookies*`, `-u`, `varg.*`, `VARG_*`, `vdl update`, DRM/paywall/login/private/anti-bot/protected NOT included.

## Engines
- `DirectMediaPocEngine`: permitted public direct media (HEAD/Range + MIME + `PocMediaInfo/Format`, real `PocDownloadResult`, safe naming). Working logic; **unverified compile.**
- `YtDlpPocEngine`: `yt-dlp` semantics via `YtDlpBridge`; **bridge not implemented; needs `yt-dlp` + Android runtime + FFmpeg + verified version + license; PoC gate.**
- `MockPocEngine`: **internal unit-test double ONLY; not evidence of extraction.**

## PoC UI (Compose, M3 Expressive + edge-to-edge in app; here minimal)
`PocScreen`: input → Analyze → title/thumbnail/duration → real qualities → choose → Download → real progress → saved path → play (Media3 in app; not asserted here). 

## Separate from main + no duplicate queue
In `:app`, `DownloadManager` owns queue/persistence/notifications/library; `MediaExtractionEngine` would only provide info/formats/download. This module is standalone. `DirectMediaAdapter` remains.
