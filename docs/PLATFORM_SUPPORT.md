# Platform support catalogue — research and honest status

**Research date:** 2026-12-01
**Evidence policy:** `VERIFIED` requires a successful, repeatable, lawful test (automated fixture **and** documented observation) with a last-tested date. Nothing in this catalogue has been live-tested from this environment, so **no platform is marked VERIFIED**. A listing, a logo, or an extractor's name in a third-party project is not evidence.

Status vocabulary: `VERIFIED`, `LIMITED`, `EXPERIMENTAL`, `UNAVAILABLE`, `DISABLED` (definitions in `docs/ENGINEERING_SPEC.md`).

## What this build actually supports

| Capability | Status | Evidence |
| --- | --- | --- |
| Public **direct media URLs** (`https://…/file.mp4`, `.webm`, `.mp3`, `.jpg`, …) | **LIMITED** | JVM unit tests with canned HTTP responses: HEAD/Range probing, MIME check, redirect-target SSRF rejection, HTTP error mapping (`DirectMediaAdapterTest`). No account, cookie or private content is used. |
| Page URLs from any social platform | **EXPERIMENTAL** | Shipped `YtDlpAdapter` runs the real bundled engine (youtubedl-android 0.18.1) and reports its own formats; `HtmlMediaAdapter` is the dependency-free fallback that reads public Open Graph/Twitter/JSON-LD/`<video>` media files only. The engine runtime is verified in the isolated PoC module (run `46827080804`); the shipped adapter is compile/unit-test verified, and **no social-platform URL has been tested on a device**, so no platform is `VERIFIED`. |

Direct media from a social platform's own CDN (for example a public `i.redd.it` image) is handled by the direct-media adapter because it is a direct file URL — this is **not** a claim that the parent platform is supported.

### Real engine in the shipped app

`:app` links `io.github.junkfood02.youtubedl-android:library|ffmpeg:0.18.1`
(aria2c stays in the PoC module only; the app never passes `--downloader`).
`YtDlpAdapter` guards every engine call against `Throwable` (a native
`UnsatisfiedLinkError` must not close the app), and the "Engine & supported
sites" dialog prints the installed version and the engine's own
`--list-extractors` output instead of a hard-coded table. Updating the
extractor is one explicit, user-confirmed action on the stable channel from the
extractor's own release feed; it never runs automatically and uses no cookies,
accounts or third-party mirrors.

The engine runtime itself was verified on an x86_64 API 30 emulator in the
isolated `media-extraction-poc/` module (run `46827080804`, 2026-12-02: init +
real `--dump-json` + real download of one permitted public sample + decodable
output). That evidence does **not** verify any social-platform URL on a
physical device, so **no row below changes** and **nothing becomes
`VERIFIED`**. See `../media-extraction-poc/README.md` and
`REAL_ADAPTER_AUDIT.md`.

Per-platform rows below record **verified** support only. Independently, the
shipped engine adapter (`EXPERIMENTAL`) may attempt any public page URL and the
public-metadata extractor may read any page that exposes a media file. A
`DISABLED` row means no permitted method has been verified for that platform —
not that the app pretends to support it. Whatever the engine returns is shown,
including its real error text.

## Global platforms

| Platform | Status | Common URL patterns | Permitted access considered | Restrictions / reason |
| --- | --- | --- | --- | --- |
| YouTube | DISABLED | `youtube.com/watch?v=`, `youtu.be/<id>` | Official Data API (metadata only, no media download) | Downloading conflicts with Terms of Service; no permitted API in this build. |
| TikTok | DISABLED | `tiktok.com/@user/video/<id>` | Official Display/Research API (metadata, regional/eligibility limits) | ToS and regional restrictions; no permitted media download path. |
| Instagram | DISABLED | `instagram.com/reel/<id>`, `ig.me` | Graph API (own account/business media only) | Login walls and platform policy; no anonymous permitted download. |
| Facebook | DISABLED | `facebook.com/<user>/videos/<id>` | Graph API (owned/permitted media only) | Login and permission boundaries; no anonymous permitted download. |
| X / Twitter | DISABLED | `x.com/<user>/status/<id>`, `t.co/<short>` | API v2 (metadata; media download subject to rules) | ToS and access tiers; no verified permitted download in this build. Public `pbs.twimg.com` files are handled as direct media. |
| Reddit | UNAVAILABLE | `reddit.com/r/…/comments/…`, `redd.it/<id>` | Public JSON endpoints (metadata; rate-limited) | Only direct `i.redd.it` / `v.redd.it` file URLs are usable; no page-resolution adapter. |
| Pinterest | UNAVAILABLE | `pinterest.com/pin/<id>`, `pinimg.com` | Official API requires approval | No approved credentials; direct `pinimg.com` files are direct media. |
| Snapchat | DISABLED | `snapchat.com` | No public media-download API | Ephemeral/private content by design. |
| Vimeo | UNAVAILABLE | `vimeo.com/<id>` | API (account-scoped, download rights vary) | Only explicitly permitted public files would qualify; none verified. |
| Threads | DISABLED | `threads.net/@user/post/<id>` | Limited public API | Login/ToS boundaries; no permitted download path. |
| Twitch | UNAVAILABLE | `twitch.tv/videos/<id>`, clips | Helix API (clips/VOD metadata) | Access controls and retention; no verified permitted file URL. |
| Dailymotion | UNAVAILABLE | `dailymotion.com/video/<id>` | Official API (metadata; player restrictions) | No verified permitted download endpoint. |
| Likee | UNAVAILABLE | `likee.video` | No documented public download API | Regional and access restrictions. |
| Kwai | UNAVAILABLE | `kwai.com` | No documented public download API | Regional and access restrictions. |
| Bluesky | UNAVAILABLE | `bsky.app/profile/<did>/post/<id>` | AT Protocol public API (metadata/blobs) | Public API exists; no verified permitted download flow recorded yet. |
| Mastodon | UNAVAILABLE | `<instance>/@user/<id>` | Instance REST APIs (public statuses) | Instance-specific; no verified permitted file flow recorded. |
| Rumble | UNAVAILABLE | `rumble.com/<slug>.html` | No documented public download API | Terms and access controls. |
| Odysee | UNAVAILABLE | `odysee.com/<channel>/<slug>` | Lighthouse/API metadata | No verified permitted download path. |
| PeerTube | UNAVAILABLE | `<instance>/w/<id>` | Public instance API + declared files | Instance-specific; not verified. |
| Tumblr | UNAVAILABLE | `tumblr.com/<blog>/<id>` | API requires credentials | No approved credentials. |
| VK | UNAVAILABLE | `vk.com/video<id>` | VK API (token required) | Authentication required; not collected. |
| OK.ru | UNAVAILABLE | `ok.ru/video/<id>` | API (token required) | Authentication required; not collected. |
| Rutube | UNAVAILABLE | `rutube.ru/video/<id>` | API (metadata) | Regional restrictions; not verified. |

## Chinese platforms

| Platform | Status | Common URL patterns | Restrictions / reason |
| --- | --- | --- | --- |
| Douyin (抖音) | UNAVAILABLE | `douyin.com/video/<id>` | Strong anti-bot and regional controls; deliberately not bypassed. |
| Weibo (微博) | UNAVAILABLE | `weibo.com/<id>` | Authentication for most media; not collected. |
| Kuaishou (快手) | UNAVAILABLE | `kuaishou.com/short-video/<id>` | Regional/anti-bot controls. |
| Xiaohongshu / RedNote (小红书) | UNAVAILABLE | `xiaohongshu.com/explore/<id>`, `xhslink.com` | Access controls; not bypassed. |
| Bilibili (哔哩哔哩) | UNAVAILABLE | `bilibili.com/video/BV…`, `b23.tv` | Access controls, regional limits and signed streams; not bypassed. |
| Xigua Video (西瓜视频) | UNAVAILABLE | `ixigua.com/<id>` | Regional/access controls. |
| AcFun | UNAVAILABLE | `acfun.cn/v/ac<id>` | Regional/access controls. |
| Youku (优酷) | UNAVAILABLE | `youku.com/v_show/id_…` | Authentication/DRM for much content. |
| iQIYI (爱奇艺) | UNAVAILABLE | `iqiyi.com/v_…` | DRM and paid access; never circumvented. |
| Tencent Video | UNAVAILABLE | `v.qq.com/x/cover/…` | DRM and paid access; never circumvented. |
| WeChat Channels (视频号) | DISABLED | `weixin.qq.com` | No public web access path; deliberately not implemented. |

## Other Asian platforms

| Platform | Status | Common URL patterns | Restrictions / reason |
| --- | --- | --- | --- |
| Niconico | UNAVAILABLE | `nicovideo.jp/watch/sm<id>` | Login for most content; premium tiers. |
| NAVER TV | UNAVAILABLE | `tv.naver.com/v/<id>` | Regional/access controls. |
| SOOP / AfreecaTV | UNAVAILABLE | `sooplive.com`, `afreecatv.com` | Stream access controls. |
| LINE VOOM | UNAVAILABLE | `line.me` | Authentication/regional limits. |
| Zalo | UNAVAILABLE | `zalo.me` | Authentication/regional limits. |
| Lemon8 | UNAVAILABLE | `lemon8-app.com` | ToS/access controls. |
| Triller | UNAVAILABLE | `triller.co`, `triller.tv` | No verified permitted method. |
| Ximalaya (audio) | UNAVAILABLE | `ximalaya.com`, `xima.tv` | Mostly access-controlled audio; no verified permitted download path. |

## Adding or upgrading an adapter

1. Confirm a **lawful, permitted** access method (official API, documented export, or user-supplied direct media).
2. Add a `PlatformAdapter` implementation in `platform-adapters`, including typed errors and capability status.
3. Replace the catalogue entry's `CatalogAdapter` with the real adapter in `AdapterRegistry`.
4. Add mock-based JVM tests recognising the URL patterns and parsing fixtures; record last-tested date and evidence here.
5. Only after tests pass and a documented lawful observation exists may the status become `EXPERIMENTAL`, then `LIMITED`/`VERIFIED`.

No DRM circumvention, paywall bypass, private-account access, cookie/session theft, anti-bot evasion, or undocumented private API use is permitted at any step.
