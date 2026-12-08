# Karrar Universal Media Engine

## Implementation, not a placeholder

`karrar-downloader` is a mergeable Android library. `:app` depends on it. The
app's `MediaExtractionEngine` is implemented by `YtDlpMediaExtractionEngine`.
`DownloadManager` remains the only persistent queue.

### Real capabilities

- URL validation (`UrlGuard`, HTTP/HTTPS, no local/private addresses, no
  credentials, no DRM/login bypass).
- Direct public media resolution (`DirectMediaAdapter`).
- Public HTML/Open Graph/Twitter/JSON-LD fallback (`HtmlMediaAdapter`).
- Real yt-dlp metadata: title, fulltitle, description, uploader, thumbnail,
  duration, extractor, webpage URL, real formats, width/height/fps/ext,
  `filesize`/`filesize_approx`, audio-only detection, `vcodec`/`acodec`.
- Real subtitles when the engine returns `subtitles` or `automatic_captions`.
- Real format lists; no invented quality.
- Audio-only extraction with `--extract-audio --audio-format mp3` on yt-dlp
  engine downloads; source audio-only formats are exposed.
- Actual downloading with `YoutubeDL.execute`, not only `directUrl` strings.
- `after_move:filepath` output resolution; no fake output.
- Real callback percent/ETA; indeterminate `null`; no fabricated speed.
- Cancellation with `YoutubeDL.destroyProcessById`.
- Pause/resume in `DownloadManager`; engine-backed pause cancels active process
  and restarts from yt-dlp `.part`/temp state; no claim of byte-perfect resume.
- Retry/bounded error recovery in `DownloadManager`.
- FFmpeg merge (`bestvideo+bestaudio` + `--merge-output-format mp4`) via
  `youtubedl-android:ffmpeg`.
- aria2c optional `--downloader libaria2c.so` transport (PoC module only; not shipped in `:app`).
- QuickJS JavaScript challenge runtime supplied by `youtubedl-android`.
- Official explicit stable-channel engine update `updateEngine` /
  `YtDlpAdapter.updateEngine`; never automatic.
- Safe filenames, `.part`, atomic move, storage checks, 4 GiB ceiling,
  `LowStorage`, `Oversize`, `Duplicate`, honest errors.
- Room persistence, foreground service, notifications, offline library, search,
  Media3 playback. No second download queue.

### No credentials / no protected-content bypass

No `--cookies`, no `--cookies-from-browser`, no `--username`, no `--password`,
no `--netrc`, no login, no DRM, no paywall, no private account, no anti-bot,
no geo-block, no rate-limit bypass. No uploads. No analytics. No telemetry.
No Bun/Node on Android.

### Integration

```kotlin
val engine = YtDlpMediaExtractionEngine(context.applicationContext)
val info = engine.getInfo(url)
val result = engine.download(
    DownloadRequest(
        id = "unique-process-id",
        url = info.sourceUrl,
        formatId = info.formats.first().id,
        outputDir = outputDir.absolutePath,
        permittedPublicContentOnly = true,
    ),
    onProgress = { progress -> /* progress.percent, etaSeconds; null = indeterminate */ },
)
```

App `DownloadManager` already calls this engine for non-direct `yt-dlp` formats
through its existing queue. Library consumers can use `KarrarDownloader`.
