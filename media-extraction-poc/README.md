# media-extraction-poc

Standalone Android **Proof of Concept** for a real media extraction engine.
It is deliberately **separate from `:app`**: the main application's behavior,
adapters and releases are untouched by this module. The PoC exists to answer
one question with evidence:

> Can `yt-dlp` actually run inside a normal Android app — analyze a public
> link, list real qualities, download with real progress, and play the file?

## What is actually implemented (real code, no placeholders)

| Piece | File | What it does |
| --- | --- | --- |
| Contract | `src/main/.../engine/PocEngine.kt` | `PocExtractionEngine` (analyze / download / cancel), `PocFormat`, `PocProgress` (null = indeterminate, never invented) |
| **yt-dlp engine (Approach A)** | `src/main/.../engine/YtDlpPocEngine.kt` | Wraps `io.github.junkfood02.youtubedl-android:library\|ffmpeg:0.18.1`: `init` (extracts bundled Python + yt-dlp + FFmpeg), `getInfo` (`--dump-json`), `execute` with the upstream progress callback, `destroyProcessById` for cancel |
| Direct-HTTP fallback | `src/main/.../engine/DirectHttpPocEngine.kt` | Real HEAD/ranged probe + streamed download with byte-measured progress when yt-dlp cannot start and the URL is a direct media file |
| Mapping | `src/main/.../engine/VideoInfoMapper.kt` | Real `VideoInfo`/`VideoFormat` → UI qualities (height/fps/codec/size/audio-only), storyboards filtered, vargHQ's `bv*+ba/b` "best" selector preserved |
| Output parsing | `src/main/.../engine/YtDlpOutputParser.kt` | Finds the real final path in yt-dlp stdout (`after_move:filepath`, merger, already-downloaded, destination), refuses `.part`, empty, or out-of-directory files |
| Routing + guards | `engine/EngineRouter.kt`, `engine/PocUrls.kt`, `engine/PocFileNames.kt` | http(s)-only validation (no `file:`/`javascript:`/embedded credentials), yt-dlp-first selection, filename sanitizing |
| UI | `src/main/.../ui/PocViewModel.kt`, `ui/PocScreen.kt`, `PocActivity.kt` | Link → **Analyze** → real title/thumbnail/duration/uploader → **all real qualities** → choose → **Download** → **real progress bar** (indeterminate until yt-dlp reports) → saved path → **Play** (Media3) |
| Unit tests | `src/test/.../engine/*.kt` | Real Jackson parse → map pipeline (Jackson 2.11.1 = the version the engine ships, verified from its published POM), output-path parsing against a real temp filesystem, router/validation matrix, progress semantics, engine-contract tests with a **test-only** mock double |
| Instrumented tests | `src/androidTest/.../engine/YtDlpRuntimeInstrumentedTest.kt` | Runs the **real** engine on an Android runtime (CI emulator): init → `--dump-json` → real download of a permitted public sample → `MediaMetadataRetriever` duration > 0. No mocks, no social-platform URLs. |

## Verified facts (source-inspected, not assumed)

- **Coordinates/version**: `io.github.junkfood02.youtubedl-android:library:0.18.1`
  and `:ffmpeg:0.18.1` — `latest == release == 0.18.1` verified from Maven
  Central metadata on 2026-12-02.
- **API** (`YoutubeDL.kt`, `YoutubeDLRequest.kt`, `YoutubeDLResponse.kt`,
  `mapper/VideoInfo.kt`, `mapper/VideoFormat.kt`, `StreamProcessExtractor.kt`,
  `ffmpeg/FFmpeg.kt` read from upstream source): `init(context)`,
  `getInfo(url)`, `execute(request, processId, callback: (Float, Long, String))`,
  `destroyProcessById(id)`, `FFmpeg.init(context)`, `YoutubeDLException`,
  `YoutubeDL.CanceledException`. Progress callback = (percent 0..100,
  ETA seconds, stdout line) with `-1` = unknown → mapped to `null`.
- **Runtime requirement**: `minSdk 24` (matches this project), native libs must
  be extracted (`jniLibs.useLegacyPackaging = true`), no network needed for
  init — the yt-dlp script and Python zip are bundled inside the AARs.

## Stages — kept strictly separate (honest status)

1. **Kotlin code + engine wiring + unit tests** — DONE in this module.
   *Unit tests are not a live download.*
2. **Build (compile / unit tests / lint)** — **VERIFIED by GitHub Actions run
   [`46752575952`](https://github.com/Nightjar-source/UniversalDownloader/actions/runs/46752575952)**
   on commit `2602821` (2026-12-02): `compileDebugKotlin` ✓,
   `testDebugUnitTest` ✓ (**65 tests, 0 failures** — 32 in `:app` + **33 in
   this module**), `lintDebug` ✓, `assembleDebug` ✓ (both APKs built; the PoC
   APK carries the bundled Python/yt-dlp/FFmpeg runtime — debug artifact ≈
   239 MB for both APKs). No local Gradle build was used.
3. **`yt-dlp` Android compatibility at runtime** — **VERIFIED on an Android
   emulator** by GitHub Actions run
   [`46827080804`](https://github.com/Nightjar-source/UniversalDownloader/actions/runs/46827080804)
   (commit `65e2cfa`, 2026-12-02): `YtDlpRuntimeInstrumentedTest` ran on an
   **x86_64 API 30 emulator** — `YoutubeDL.init` extracted and booted the
   bundled Python + yt-dlp (2025.11.12) + FFmpeg on Android, and
   `analyze()` executed a real `--dump-json`. **3/3 instrumented tests
   passed.** Caveat: emulator (x86_64), not a physical ARM64 device.
4. **Live permitted public sample → download → decodable file** — **VERIFIED
   on the same emulator run `46827080804`**: a real network transfer of a
   direct public MP4 (Big Buck Bunny test clip, HEAD-checked 200, no
   account/DRM/anti-bot) into app storage, file > 0 bytes under the
   destination dir, and `MediaMetadataRetriever` reported **duration > 0**
   (playback-capable, not just bytes). **Still pending: a physical ARM64
   device run.**

No platform gets `VERIFIED` from these stages: the sample is one direct
public file URL on an emulator, not a social-platform test, and `:app` is
unchanged (`DirectMediaAdapter` remains its only executor).

### Real bugs this emulator loop caught (fixed)

1. Sample URL `commondatastorage.googleapis.com/...` returns **HTTP 403 from
   all networks** (verified locally + CI) → replaced with a HEAD-verified
   public test video.
2. yt-dlp's generic extractor reports **empty width/height/vcodec/acodec for
   direct file URLs** (ground truth from `--dump-json`) → the mapper dropped
   every format ("no downloadable formats") → now classified by container
   `ext` when codec fields are unknown (images/subtitles still excluded).
3. The engine returns a **canonical** file path (its containment check
   resolves `/data/user/0` ↔ `/data/data` symlinks) → the test now compares
   canonical paths.
4. Duration is honestly `0` when yt-dlp does not probe it → assertion moved
   to `MediaMetadataRetriever` on the actual downloaded file.

## What is deliberately excluded

- No `--cookies*` / `--cookies-from-browser`, no `-u`/`varg`/`VARG_*`, no
  upload, no `updateYoutubeDL` (silent remote binary download), no `vdl update`.
- No DRM / paywall / login / private-account / anti-bot / rate-limit bypass:
  such content fails with the engine's own error, shown verbatim (truncated).
- No fabricated metadata, qualities, progress, or success states; the mock
  engine lives in `src/test` only and is never evidence of extraction.
- `:app` is **not** wired to this engine; `DirectMediaAdapter` remains the only
  executor in the main application until the PoC gate fully passes (physical
  device run still pending) and a merge decision is made deliberately.

## Relationship to other directories

- `poc-extraction/` — earlier reference work: vendored vargHQ (MIT) source and
  the `VdlKotlin.kt` port of its pure logic. Reference only, not compiled.
- `docs/VARGHQ_*`, `docs/THIRD_PARTY_LICENSE_AUDIT.md` — integration audit,
  approach comparison and license obligations (youtubedl-android is
  **GPL-3.0**, separate from vargHQ's MIT).

## Running it on a device (when one is available)

1. Install the `media-extraction-poc` debug APK from the CI artifacts
   (`debug-apk` artifact contains both APKs).
2. Open **Media Extraction PoC**, wait for "yt-dlp runtime ready".
3. Paste a **public** media link you are permitted to download → **Analyze**.
4. Pick a quality → **Download** → watch the real progress → **Play**.

Only after step 4 works end-to-end may any platform status change.
