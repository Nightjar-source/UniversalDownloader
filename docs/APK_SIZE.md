# APK size: where the 116 MB comes from (and how it is kept down)

The shipped arm64-v8a APK was **121.6 MB** in v1.5.1/v1.5.2. Almost none of that
is app code: the real yt-dlp engine is a full offline Python + FFmpeg runtime.

## Measured composition before 1.5.3

| Part | Size (arm64-v8a) | Why it exists |
| --- | --- | --- |
| `libpython.zip.so` + `libqjs.so` | ~14.5 MB | Android CPython + QuickJS for yt-dlp's JS challenges |
| `libffmpeg.zip.so` + `libffmpeg.so` + `libffprobe.so` | ~34.5 MB | merging video+audio, MP3 extraction, metadata |
| `libaria2c.zip.so` + `libaria2c.so` | ~6.5 MB | optional download transport — **the app never passed `--downloader`** |
| `res/raw/ytdlp` | ~3.0 MB | the yt-dlp extractor itself |
| `classes*.dex` (unminified) | ~77 MB uncompressed | Compose + Media3 + Coil + Room + **every Material icon**, because R8 was disabled |
| dialogs/resources/manifest | ~4 MB | UI, icons, splash, strings (EN/AR) |

The dex was the biggest single item and it was pure dead weight: the app touches
a few hundred classes out of tens of thousands.

## What 1.5.3 changes

1. **R8 shrinking is on for release** (`isMinifyEnabled = true`,
   `isShrinkResources = true`). Obfuscation stays off (`-dontobfuscate`) so the
   engine's own error text keeps real class names. Unused code is still removed.
2. **aria2c is no longer bundled** in `:app` / `:karrar-downloader` (~6 MB per
   ABI). It was initialized but never used; the PoC module still keeps it.
3. **Per-ABI APKs stay split** (`arm64-v8a`, `armeabi-v7a`); a universal APK
   would double the size.
4. **Packaging excludes** drop Kotlin metadata, `META-INF/*.version`,
   `DebugProbesKt.bin` and friends.

Keep rules that make R8 safe for the engine live in `app/proguard-rules.pro`:
the `com.yausername.**` wrapper, Jackson, and Apache Commons IO/Compress (the
Python unzipper) are kept by name. The same rules are applied to the PoC module,
whose **minified** instrumented test runs the real engine on an emulator in CI —
green there is the gate for shipping an R8 build.

## Guard

CI fails the build when a release APK exceeds **85 MB**
(`Report and guard release APK size` in `.github/workflows/android-ci.yml`), so
turning minification off or re-adding a native runtime is caught immediately.
