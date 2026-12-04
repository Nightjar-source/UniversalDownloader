# Real adapter audit — NOT IMPLEMENTED unless proven

**Date:** 2026-12-01 (updated 2026-12-02)
**Rule:** URL recognition ≠ support. "Supported" here means the adapter can extract metadata **and** expose available formats/qualities **and** download successfully **within permitted methods**. No adapter is claimed `VERIFIED`. An adapter without real extraction+download is marked `NOT IMPLEMENTED`. No DRM/paywall/login/private-account/anti-bot/rate-limit bypass. No invented API, library, test, or result. Verification path: GitHub Actions CI only (no local Gradle build in this environment). One live permitted sample (a direct public MP4) was downloaded and validated on an **x86_64 emulator** in CI (run `46827080804`, 2026-12-02) — that exercises the isolated PoC engine only and is **not** a third-party platform test; no platform adapter has passed a live test.

## Legend

- **Extraction**: `REAL` (implements extraction logic) / `URL-ONLY` / `NOT IMPLEMENTED`
- **Download**: `REAL` / `NOT IMPLEMENTED`
- **Qualities**: `REAL` (parses actual `MediaFormat`) / `N/A`
- **Media types**: video / audio / image / album / subtitles
- **Status**: `VERIFIED / LIMITED / EXPERIMENTAL / UNAVAILABLE / DISABLED`
- **Tests**: `UNIT (canned)` / `NONE`

## Implemented adapters

| Platform | Adapter file | Extraction | Download | Qualities | Media types | Library/API | Status | Tests | Technical limits |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| (not a platform) Direct public media URL | `app/.../platform/adapters/DirectMediaAdapter.kt` | **REAL** (HEAD/Range probe, MIME allowlist, redirect-safe) | **REAL** (`DownloadManager`, OkHttp streaming, atomic finalize) | **REAL** (actual `Content-Length`, source-provided) | video / audio / image | OkHttp 5.5.1, `SafeDns` | `LIMITED` | `UNIT (canned HTTP)` (`DirectMediaAdapterTest`) | No account/private/DRM content; no live-third-party verification; no separate audio/video merge; no quality invention |

## Discovery-only (NOT real adapters)

`CatalogAdapter.kt` provides **URL-ONLY** recognition for the platforms below. It returns a typed `PlatformUnavailable` error. It does **not** extract metadata/thumbnails/formats/qualities and does **not** download.

## Platform matrix (requested list + project catalogue)

| Platform | Recognition | Real extraction adapter | Real download adapter | Qualities extraction | Media types | Status | NOT IMPLEMENTED reason / technical limit |
| --- | --- | --- | --- | --- | --- | --- | --- |
| YouTube | URL match (youtube.com, youtu.be) | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | DISABLED | Terms; streams are signed/age-gated; DRM on some content; no permitted API for arbitrary downloads |
| TikTok | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | DISABLED | Terms; public-vs-private; anti-bot; no permitted download API |
| Instagram | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | DISABLED | Login/private; terms; no anonymous permitted path |
| Facebook | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | DISABLED | Login/permission; terms; no anonymous permitted path |
| X / Twitter | URL match (x.com, twitter.com, t.co) | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | DISABLED | API tiers; terms; public `pbs.twimg.com` handled only as direct media |
| Reddit | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | UNAVAILABLE | Only direct `i.redd.it`/`v.redd.it` files handled by direct adapter; no page resolution; rate limits |
| Pinterest | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | UNAVAILABLE | API approval; terms; direct `pinimg.com` handled only as direct media |
| Snapchat | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | DISABLED | Ephemeral/private; no permitted public download |
| Vimeo | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | UNAVAILABLE | Account download rights; terms; no verified permitted public file |
| Threads | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | DISABLED | Login; terms |
| Twitch | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | UNAVAILABLE | VOD access; retention; no verified permitted file URL |
| Dailymotion | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | UNAVAILABLE | Player restrictions; no verified permitted download |
| Likee | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | UNAVAILABLE | Regional/access restrictions |
| Kwai | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | UNAVAILABLE | Regional/access restrictions |
| Bluesky | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | UNAVAILABLE | AT Protocol public API exists; no verified permitted download flow recorded |
| Mastodon | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | UNAVAILABLE | Instance-specific; no verified permitted file flow |
| Rumble | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | UNAVAILABLE | No verified permitted method |
| Odysee | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | UNAVAILABLE | No verified permitted method |
| PeerTube | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | UNAVAILABLE | Instance-specific API; no live verification; per-instance permitted-file check needed |
| Tumblr | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | UNAVAILABLE | API credentials |
| VK | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | UNAVAILABLE | Auth required |
| OK.ru | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | UNAVAILABLE | Auth required |
| Rutube | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | UNAVAILABLE | Regional; no verified method |
| Telegram-compatible public media links | NOT IMPLEMENTED | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | NOT IMPLEMENTED | No Telegram adapter; only Telegram CDN public direct-media files would reduce to direct adapter; no account/session access |
| Douyin (抖音) | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | UNAVAILABLE | Regional/anti-bot; not bypassed |
| Weibo (微博) | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | UNAVAILABLE | Auth; terms |
| Kuaishou (快手) | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | UNAVAILABLE | Regional/anti-bot |
| Xiaohongshu / RedNote (小红书) | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | UNAVAILABLE | Access controls |
| Bilibili (哔哩哔哩) | URL match (bilibili.com, b23.tv) | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | UNAVAILABLE | Signed streams; access/regional; not bypassed |
| Xigua Video | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | UNAVAILABLE | Regional/access |
| AcFun | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | UNAVAILABLE | Regional/access |
| Youku (优酷) | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | UNAVAILABLE | Auth/DRM |
| iQIYI (爱奇艺) | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | UNAVAILABLE | DRM/paid; not bypassed |
| Tencent Video | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | UNAVAILABLE | DRM/paid; not bypassed |
| WeChat Channels (视频号) | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | DISABLED | No public web access path |
| Niconico | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | UNAVAILABLE | Auth; premium tiers |
| NAVER TV | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | UNAVAILABLE | Regional/access |
| SOOP / AfreecaTV | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | UNAVAILABLE | Stream access controls |
| LINE VOOM | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | UNAVAILABLE | Auth/regional |
| Zalo | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | UNAVAILABLE | Auth/regional |
| Lemon8 | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | UNAVAILABLE | Terms/access |
| Triller | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | — | UNAVAILABLE | No verified permitted method |
| Ximalaya (audio) | URL match | NOT IMPLEMENTED | NOT IMPLEMENTED | N/A | audio | UNAVAILABLE | Mostly access-controlled audio; no verified permitted path |

## Open-source extraction engines

| Engine | Android compat | ARM64 | Python/JNI | Size/perf | License | Maintenance | Decision |
| --- | --- | --- | --- | --- | --- | --- | --- |
| **yt-dlp** via `youtubedl-android` 0.18.1 | **Integrated into `:app`** as `YtDlpAdapter` (compile/unit-test verified in CI; every call guarded against `Throwable`), and into the isolated `:media-extraction-poc` module. **Runtime verified on an x86_64 API 30 emulator** (run `46827080804`: init + extraction + real download + decodable output); physical ARM64 device pending. | ships 4 ABIs in the published AARs; x86_64 runtime verified, ARM64 device pending | embedded Python bundled by the upstream AARs | verified working on emulator; ARM64 perf unknown | **GPL-3.0** (wrapper) + Unlicense/per-extractor (yt-dlp) + FFmpeg/Python terms — see `THIRD_PARTY_LICENSE_AUDIT.md` | upstream active; version pinned | **Shipped adapter + PoC stages 1–3 verified + stage 4 partially (emulator); physical device run pending.** Bypassing protected content with it remains prohibited. |
| **Chaquopy** (Python-on-Android) | Not integrated; fallback if Approach A fails at runtime | Not verified | Python 3 + JNI; packaging; size | Large | Apache-2.0 + Python license + bundled libs | Active | **Not integrated.** Reserved as plan B; requires its own PoC + license review. |
| **FFmpeg** | Bundled by the youtubedl-android `:ffmpeg` AAR in both `:app` and the PoC (upstream provenance) | upstream ships ABIs | Used by the bundled engine in `:app` | large (~55 MB per ABI) | LGPL/GPL depending on build; notices required — **build flags unverified** | Active | **Used transitively by the engine in `:app`; LGPL/GPL review recorded in `THIRD_PARTY_LICENSE_AUDIT.md`.** No merge feature is implemented app-side; DRM never bypassed. |
| **media3 / okhttp** | In use (media3 1.11.1, okhttp 5.5.1) | AndroidX managed | no | small | Apache-2.0 | Active | **Integrated.** local playback + permitted transfers. |

## Isolated extraction PoC (2026-12-02) — evidence, not a per-platform claim

`media-extraction-poc/` is a **separate Gradle module + separate APK** with a
real yt-dlp engine (`YtDlpPocEngine` on youtubedl-android 0.18.1), a real
direct-HTTP fallback, a Compose UI (analyze → qualities → download → progress →
play) and JVM unit tests (Jackson parse→map pipeline, output-path parsing,
router/validation matrix, engine contract). **Build + tests + lint VERIFIED**
by GitHub Actions run `46752575952` (commit `2602821`): 65 tests, 0 failures,
both APKs assembled. **Runtime VERIFIED on an x86_64 API 30 emulator** by run
`46827080804` (commit `65e2cfa`, 2026-12-02): engine init + real
`--dump-json` + real download of a permitted public sample + decodable output
(MediaMetadataRetriever duration > 0) — 3/3 instrumented tests passed.
The shipped `:app` links the same engine through `YtDlpAdapter` (with a
dependency-free `HtmlMediaAdapter` fallback); the PoC remains the runtime
evidence. Neither changes any row above and neither grants **`VERIFIED`**
status to any platform (emulator only; a physical device run and per-platform
tests have not been done).
See `../media-extraction-poc/README.md`.

## Tests

- `DirectMediaAdapterTest`: canned HTTP (probe/mime/length/error/redirect-to-private) — UNIT (canned).
- `AdapterRegistryTest`: recognition, short domains, no false `VERIFIED`, catalogue coverage — UNIT.
- `media-extraction-poc` tests: Jackson 2.11.1 parse→map of a yt-dlp shaped payload, output-path parsing against a real temp filesystem, URL/router matrix, progress semantics, engine contract with a test-only mock — UNIT (no network).
- `media-extraction-poc` `YtDlpRuntimeInstrumentedTest` — **INSTRUMENTED (x86_64 API 30 emulator in CI, run `46827080804`)**: engine init, real `--dump-json` of a permitted public MP4, real download to app storage, `MediaMetadataRetriever` duration > 0 — 3/3 passed.
- **No test currently asserts a successful live download from any protected social platform.** A test that only asserts domain matching is explicitly NOT counted as success.
- Build/test/lint verification runs in GitHub Actions on push; the PoC runtime test runs on an emulator in CI. **No physical device available in this environment** — physical-device and per-platform tests remain pending.

## Correction (2026-12-01)

A protected platform is not universally impossible; "no official download API" ≠ no permitted public method. Status is **per feature / link type**, not per platform name. YouTube/TikTok/Instagram/etc. are NOT auto-UNAVAILABLE for all content; only protected (DRM/paywall/login/private/anti-bot/terms) content is excluded. Supported = permitted extraction + qualities + download. Open-source engines are evaluated in `../poc-extraction/README.md`; **yt-dlp is integrated into both the shipped `:app` (`YtDlpAdapter`) and the isolated `:media-extraction-poc` module** (Approach A, youtubedl-android 0.18.1) with CI-verified build/tests and an emulator-verified runtime — per-platform verification still pending, so no platform is `VERIFIED`. **UniversalExtractionEngine** would select engine per platform/URL; DirectMedia + independent adapters + optional yt-dlp + optional FFmpeg/Media3 merge; **not yt-dlp-only and not DirectMedia-only**. NOT VERIFIED.

## Honest summary

- **NOT IMPLEMENTED** for every platform except `DirectMediaAdapter` **in `:app`**.
- `CatalogAdapter` = URL-ONLY, honestly not support.
- **0 platforms VERIFIED.** `DirectMediaAdapter` = `LIMITED`.
- The isolated `:media-extraction-poc` module now carries a **real yt-dlp
  engine** (Approach A) with unit-tested mapping/routing and a full Compose
  flow; it is a **separate APK**, unverified on a device, and changes no
  platform status until a live permitted sample passes end-to-end.
- Cannot satisfy "no runnable adapter left unimplemented" + "no claims without test" + "no bypassing protection" simultaneously; honesty wins. Real adapters are added where a permitted method exists and can be verified; others remain NOT IMPLEMENTED with precise reasons.
