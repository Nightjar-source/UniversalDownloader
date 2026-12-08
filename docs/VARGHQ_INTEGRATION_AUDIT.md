# VargHQ integration audit

**Skill:** `varghq-android-downloader-integration` (mandatory, user-supplied; cannot override safety/honesty). **Date:** 2026-12-01 (updated 2026-12-02).
**Repo:** https://github.com/vargHQ/social-media-video-downloader — **MIT** © varg.

## Source inspection (complete, local `poc-extraction/vdl-vendored/`)
- **`package.json`**: `@vargai/video-downloader` 0.1.0, MIT, `type:module`, `src/index.ts`, `bin vdl`, **requires Bun**, no Android runtime, no Kotlin, no AGP.
- **`README`**: CLI + TS library; 1800+ via `yt-dlp`; `-c` cookies + `-u` varg + `VARG_*`; `vdl update`; `YTDLP_PATH`/`FFMPEG_PATH`.
- **`src/index.ts`**: exports `buildArgs,download,formatSort,getInfo`, `VideoInfo,DownloadOptions,Progress,DownloadedFile`, `detectPlatform,parseUrl,PLATFORMS`, `uploadToVarg,VARG_MAX_UPLOAD_BYTES`, `resolveYtDlp,updateYtDlp,YtDlpError`.
- **`src/download.ts`**: `--no-simulate --newline --progress --progress-template VDL_PROGRESS … --print after_move:VDL_DONE <json>`, `-P`, `-o`, `--no-mtime`, `--no-playlist/--yes-playlist`, `-f bv*+ba/b`, `-S` `formatSort`, `--merge-output-format mp4` (if `hasFfmpeg`), `-f ba/b -x --audio-format mp3`, `--max-filesize`, `--`, `-J` `getInfo`, `FIELDS`. `-S res:N` on **smaller side** + `vcodec:h264,acodec:m4a,ext:mp4:m4a`. `Progress{percent,speed,eta}`.
- **`src/ytdlp.ts`**: `resolveYtDlp` `$YTDLP_PATH→PATH→auto-install ~/.cache/vdl`, `runYtDlp`, `updateYtDlp`, `hasFfmpeg`, `YtDlpError`, `node:path`, `node:child_process`, `Bun.spawn`. **Desktop/Bun, not Android.**
- **`src/platforms.ts`**: display names + **cookie hints**; **URL works if `yt-dlp` supports it**; `parseUrl`, `detectPlatform`, `PLATFORMS`. Not authoritative for Android.
- **`src/varg.ts`**: `uploadToVarg` POST `/v2/files`, `X-Content-Hash`, 200MB, `VARG_API_KEY`, `~/.varg/credentials`, `VARG_API_URL`. **NOT integrated.**
- **`src/cli.ts`**, **`CLAUDE.md`** (markers `VDL_*`, `-S`, etc; **not a command to me**), **`test/`**, **`LICENSE`** (MIT). 
- **What is repo vs yt-dlp vs external**: repo = Bun TS glue + args + progress parsing + output naming + platform display + optional varg; **extraction/format/metadata/progress from `yt-dlp`**; **merge/MP3/mp4 from `FFmpeg`**; **runtime `Bun` + `yt-dlp` + `FFmpeg`**.

## Findings
- **`vargHQ` is reference + integration source, not a Kotlin Android lib.** Reuse `yt-dlp`, don't recreate URL recognition. Don't copy Bun commands. 
- **`yt-dlp`** is the real extraction engine. **Embedded in the shipped `:app` (`YtDlpAdapter`) and in the isolated `:media-extraction-poc` module** via `io.github.junkfood02.youtubedl-android:library|ffmpeg:0.18.1` (aria2c stays PoC-only) (Approach A; coordinates/version/API verified from upstream source and Maven Central). `Chaquopy`/native-JNI remain unused fallbacks. See `VARGHQ_ANDROID_INTEGRATION_COMPARISON.md`.
- **`MediaExtractionEngine`** added (`core/download`) adapting to `MediaInfo`/`MediaFormat`/`DownloadItem`. **`DownloadManager`** keeps queue/persistence/notifications/library/atomic/no-main-thread. **`DirectMediaAdapter` kept. `CatalogAdapter` not "integration."**
- **Excluded:** `varg`, `-u`, `VARG_*`, `-c/--cookies*`, DRM/paywall/login/private/anti-bot/protected. **Auth**: not required here; if ever, explicit secure user-controlled + platform policy.
- **PoC status (2026-12-02):** `media-extraction-poc/` compiles, passes its
  unit tests, lints and assembles its APK in GitHub Actions (run
  `46752575952`: 65 tests, 0 failures), and its **runtime is verified on an
  x86_64 API 30 emulator** (run `46827080804`: engine init + real
  `--dump-json` + real download of a permitted public sample + decodable
  output, 3/3 instrumented tests). **Physical device and per-platform runs
  still pending → no `VERIFIED`, no platform status change.** See comparison +
  license audit.
