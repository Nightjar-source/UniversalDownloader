# Real adapter audit — NOT IMPLEMENTED unless proven

**Date:** 2026-12-01
**Rule:** URL recognition ≠ support. "Supported" here means the adapter can extract metadata **and** expose available formats/qualities **and** download successfully **within permitted methods**. No adapter is claimed `VERIFIED`. An adapter without real extraction+download is marked `NOT IMPLEMENTED`. No DRM/paywall/login/private-account/anti-bot/rate-limit bypass. No invented API, library, test, or result. Could not verify compilation or live tests (no local Gradle build, no remote push for CI per instructions, no reliable network, web search HTTP 402, no permitted live sample for protected platforms).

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

## Open-source extraction engines evaluated (not integrated)

Per requirements, evaluated **without adding** them:

| Engine | Android compat | ARM64 | Python/JNI | Size/perf | License | Maintenance | Decision |
| --- | --- | --- | --- | --- | --- | --- | --- |
| **yt-dlp** | Not packaged; needs embedded Python runtime or wrapper; not verified on this AGP/minSdk | Not verified in this build | Requires Python; Chaquopy bridge would be needed | Large; unknown perf on Android | Unlicense (code) + per-extractor + FFmpeg terms | Active upstream | **Not integrated.** No documented PoC proving necessity + Android packaging + license review + verified output. Bypassing protected content with it is prohibited. |
| **Chaquopy** (Python-on-Android) | Could bundle Python; needs separate module | Not verified here | Python 3 + JNI; packaging; size; needs PoC | Large | Apache-2.0 + Python license + bundled libs | Active | **Not integrated.** No proof-of-concept demonstrating necessity/practicality + ABI + license + CI build; no compatible target without breaking baseline. |
| **FFmpeg** | Not bundled; no verified Android binary provenance | Not verified | Not JNI in this app | Large binaries; build-flag dependent | LGPL/GPL depending on build; notices required | Active | **Not integrated.** No merge/convert feature implemented; no LGPL/GPL review; no verified binary; not bypassing DRM. |
| **media3 / okhttp** | In use (media3 1.11.1, okhttp 5.5.1) | AndroidX managed | no | small | Apache-2.0 | Active | **Integrated.** local playback + permitted transfers. |

## Tests

- `DirectMediaAdapterTest`: canned HTTP (probe/mime/length/error/redirect-to-private) — UNIT (canned).
- `AdapterRegistryTest`: recognition, short domains, no false `VERIFIED`, catalogue coverage — UNIT.
- **No test currently asserts a successful live download from any protected social platform.** A test that only asserts domain matching is explicitly NOT counted as success.
- Cannot run a build/verify compilation in this session (no local Gradle build; no remote push allowed).

## Correction (2026-12-01)

A protected platform is not universally impossible; "no official download API" ≠ no permitted public method. Status is **per feature / link type**, not per platform name. YouTube/TikTok/Instagram/etc. are NOT auto-UNAVAILABLE for all content; only protected (DRM/paywall/login/private/anti-bot/terms) content is excluded. Supported = permitted extraction + qualities + download. Open-source engines (`yt-dlp` + derivatives + Android wrappers + Kotlin/Java/Python/JNI + FFmpeg/Media3-Transformer) are evaluated in `../poc-extraction/README.md`, **not added**, **not excluded pre-verification**, verification pending. **UniversalExtractionEngine** would select engine per platform/URL; DirectMedia + independent adapters + optional yt-dlp + optional FFmpeg/Media3 merge; **not yt-dlp-only and not DirectMedia-only**. NOT VERIFIED.

## Honest summary

- **NOT IMPLEMENTED** for every platform except `DirectMediaAdapter`.
- `CatalogAdapter` = URL-ONLY, honestly not support.
- **0 platforms VERIFIED.** `DirectMediaAdapter` = `LIMITED`.
- Cannot satisfy "no runnable adapter left unimplemented" + "no claims without test" + "no bypassing protection" simultaneously; honesty wins. Real adapters are added where a permitted method exists and can be verified; others remain NOT IMPLEMENTED with precise reasons.
