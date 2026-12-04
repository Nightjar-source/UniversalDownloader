# Repository research: Karrar Universal Media Engine

Date: 2026-12-04. Shallow clones were inspected in a temporary directory; no
third-party project was merged wholesale and no remote was modified. "Complete
source" means inspecting the repository tree, build files, native/runtime
packaging, extraction adapters, queue/state machine, UI/theme code, tests, and
license notices where present; it does not mean claiming every generated/binary
file was line-reviewed.

## Required repositories inspected

### SnapNet — started here, as requested

`https://github.com/hoodmoshla/SnapNet`

- Android app/library style: Kotlin, Jetpack Compose Material 3, Koin, Room.
- **Different extraction approach:** real `YoutubeDL` Android runtime + bundled
  CPython + yt-dlp zipapp + QuickJS-ng + FFmpeg + aria2c; explicit no DRM
  bypass. Its README documents a local-only `DownloaderEngine`.
- Useful reusable components observed: `DownloaderV2`, `Task`, `TaskFactory`,
  `RetryPolicy`, `DownloadState`, `RestartableAction`, bounded retry, pause as
  process stop + `.part` resume, cancellation, `EngineError` kinds,
  `materialExpressiveTheme`, expressive motion, `MediaStore`/SAF storage.
- Cookie handling exists in SnapNet. **Not imported.** Karrar intentionally has
  no cookie capture, cookie reuse, credential injection, or login bypass.
- `YtDlpEngine` / `YtDlpPocEngine` patterns informed cancellation and
  `--print after_move:filepath`, but not copied wholesale.

### Seal — architecture reference, as requested

`https://github.com/JunkFood02/Seal`

- Mature video/audio Android app; Kotlin + Compose + Material 3; single activity,
  no fragments, composable destinations.
- Uses `youtubedl-android` 0.18.1 + FFmpeg + aria2c; `YoutubeDL.execute`;
  foreground `DownloadService`; Room `AppDatabase`, `VideoInfoDao`, task tables;
  `DownloaderV2`, `Task`, `TaskFactory`, `DownloadPreferences`, format selection,
  playlist selection, subtitles, custom commands.
- Good queue/UI/organization reference. **Not merged**. Karrar keeps its own
  honest `DownloadManager`, `PlatformAdapter`, Room models, Media3 player and
  Material 3 Expressive design system. No second queue introduced.

### yausername/youtubedl-android

`https://github.com/yausername/youtubedl-android`

- Real Android library, not just a UI. `YoutubeDL.init`, `YoutubeDL.getInfo`,
  `YoutubeDL.execute`, `YoutubeDL.destroyProcessById`, `YoutubeDL.updateYoutubeDL`.
- `VideoInfo`, `VideoFormat`, Jackson `@JsonIgnoreProperties`, request API.
- `YoutubeDL` packages Android CPython, extracts native libs, sets
  `LD_LIBRARY_PATH`, `PYTHONHOME`, SSL cert, tmp, QuickJS path, adds
  `--js-runtimes quickjs:...`, adds FFmpeg location, optional aria2c args.
- `packaging { jniLibs { useLegacyPackaging = true } }` required.
- **Selected engine.** Karrar uses 0.18.1 `library` + `ffmpeg` + `aria2c`.
- No Node/Bun on Android. No JNI replacement written because official runtime
  already provides JNI/native packaging.

### vargHQ/social-media-video-downloader

`https://github.com/vargHQ/social-media-video-downloader`

- Inspected Android/Kotlin code, extraction engine use, request construction,
  progress, output naming, `after_move`, queue/error handling where present.
- MIT reference, but **not copied wholesale**. `MediaExtractionEngine` naming
  inspired by its integration contract; Karrar keeps its own models and no
  placeholder adapters.
- `VDL_DONE`/`after_move` style output markers informed `after_move:filepath`.
- Credential injection, cookies, or anti-bot features are not imported.

### KDownloader

`https://github.com/aliomar139/KDownloader`

- Android 7+, Java 17, Material 3, `youtubedl-android` 0.18.1 + FFmpeg.
- On-device only; format selection; audio MP3; foreground service; Room;
  `DownloadChoice`, `DownloadOutputSelector`, `FormatSelector`, `FormatInput`;
  `EngineException`, `ExtractorOptions`, `YtDlpVersionPolicy`; bounded retry;
  secure keys; output filename sanitization; cancellation.
- Useful MP3 + queue + packaging patterns. No wholesale merge.
- KDownloader itself contains cookie options in some builds; **not imported**.
  Karrar policy remains no cookies/login/DRM.
- MIT project; not copied verbatim.

### sieve-android

`https://github.com/Massivemiike/sieve-android`

- Multi-module mergeable design: `:engine`, `:queue`, `:data`, `:storage`,
  `:transcode`, `:app`.
- Real `YtDlpEngine`, `YoutubeDLClient`, `YtDlpEngineImpl`, `ProgressParser`,
  `YtdlpErrors`, `DownloadStateMachine`, `AnalyzeParser`, `Format`, `VideoInfo`.
- Native packaging `jniLibs.useLegacyPackaging=true`; FFmpeg; optional
  impersonate assets; instrumented tests. License inventories included.
- **Mergeable-library reference.** Karrar adds `:karrar-downloader` Android
  library. No wholesale merge, no impersonation, no cookie file, no DRM.
- `CookieArgs`, `ImpersonationInstaller`, `YtDlpAutoUpdate`, credential handling
  not imported; engine update is explicit and stable only in Karrar.

## M3 Expressive references inspected

- `https://github.com/topics/material-3-expressive-design` discovery index.
- `https://m3.material.io/`.
- `https://m3.material.io/blog/building-with-m3-expressive`.
- AndroidX `androidx-main` `MaterialTheme.kt`, `MotionScheme.kt`, `Shapes.kt`.
- SnapNet `ui/theme` and `ui/common/motion`.
- Local skill updated: `md3-material-design-3-ui/references/m3-expressive.md`.
- Local shader reference updated:
  `md3-material-design-3-ui/references/shaders.md`.
- Karrar uses `MaterialExpressiveTheme`, `MotionScheme.expressive`, full
  `Shapes`, dynamic color, and API 33+ AGSL `RuntimeShader` with fallback.

## Chosen architecture

```text
Android UI / Compose Material 3 Expressive
        │
        ▼
MediaExtractionEngine (real contract)
  ├─ YtDlpMediaExtractionEngine (app integration)
  ├─ KarrarDownloader / KarrarYtDlpEngine (:karrar-downloader mergeable library)
  ├─ DirectMediaAdapter
  ├─ HtmlMediaAdapter (public metadata fallback)
  └─ PlatformAdapter / AdapterRegistry
        │
        ▼
yt-dlp Android runtime
  ├─ CPython
  ├─ yt-dlp
  ├─ QuickJS
  ├─ FFmpeg
  └─ aria2c optional transport
        │
        ▼
existing DownloadManager (ONE queue)
  ├─ Room persistence
  ├─ pause/resume/cancel/retry
  ├─ real progress
  ├─ foreground service
  ├─ safe local files
  └─ library + Media3
```

No Bun/Node. No second queue. No independent PC script. `media-extraction-poc`
remains a real Android proof module, not a mock.
