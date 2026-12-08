# Karrar Downloader Android library

Mergeable Android library component named **Karrar Download Manager**. It is not
just a standalone app and not a desktop script.

```kotlin
// settings.gradle.kts
include(":karrar-downloader")

// app/build.gradle.kts
dependencies {
    implementation(project(":karrar-downloader"))
}
```

```kotlin
val downloader = KarrarDownloader(context.applicationContext)

val info: KarrarMediaInfo = downloader.getInfo(url) // real metadata + formats
val formats: List<KarrarMediaFormat> = downloader.getFormats(url)

val result: KarrarDownloadResult = downloader.download(
    KarrarDownloadRequest(
        id = "stable-process-id",
        url = url,
        formatId = formats.first().id,
        outputDir = outputDirectory.absolutePath,
        permittedPublicContentOnly = true,
    ),
    onProgress = { progress ->
        // Real yt-dlp percent / ETA; never fabricated. `percent == null` means indeterminate.
    },
)

downloader.cancel("stable-process-id")
```

## Real engine

`KarrarYtDlpEngine` uses `io.github.junkfood02.youtubedl-android:library` +
`ffmpeg` `0.18.1`, which packages official yt-dlp on Android CPython with
QuickJS and FFmpeg. aria2c is intentionally not bundled. The library adds no
second independent queue.
The host app owns persistence, notifications, lifecycle, Media3 playback, and
foreground service. The app module integrates with its existing `DownloadManager`;
it does not create another queue.

No cookies, accounts, DRM bypass, paywall bypass, private-account access,
anti-bot bypass, geo-block bypass, or rate-limit bypass. No automatic executable
update. `updateEngine()` is explicit, user-triggered, official stable channel.

## Android packaging

The library sets `packaging { jniLibs { useLegacyPackaging = true } }`. Keep
`extractNativeLibs=true` semantics in the final app packaging. `minSdk = 24`.
See `docs/THIRD_PARTY_LICENSE_AUDIT.md`.
