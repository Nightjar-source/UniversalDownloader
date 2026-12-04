# Supported and unsupported platforms

## Honest status model

- `LIMITED`: direct public media only; server content type authoritative.
- `EXPERIMENTAL`: real adapter/engine; no per-site permitted live test recorded.
- `VERIFIED`: reserved; no adapter claims it here.
- `UNAVAILABLE`: no verified permitted extraction path in this build.
- `DISABLED`: deliberately not implemented / disabled.
- `MediaInfo.verified=false` in `karrar-downloader`.
- `MediaInfo.status=EXPERIMENTAL` for yt-dlp results.

## Actually implemented now

1. **Direct media**: public `http(s)` media URLs. `mp4, webm, mov, m4v, mkv?,
   mp3, m4a, aac, ogg, wav, opus, flac?, jpg, jpeg, png, webp, gif, avif` where
   returned/allowed by adapter and server MIME. Direct adapter list includes
   mp4, webm, mov, m4v, mp3, m4a, aac, ogg, wav, opus, jpg, jpeg, png, webp,
   gif, avif. No DRM. No credentials.
2. **Public page fallback**: Open Graph, Twitter Card, `<video>`, `<source>`,
   `<audio>`, JSON-LD `contentUrl`, title/thumbnail. No JavaScript rendering.
   Experimental.
3. **yt-dlp engine**: real `YoutubeDL`. Platform coverage = exact extractors in
   the bundled engine version, minus sites requiring login/private/DRM/paywall/
   regional/anti-bot/rate-limit conditions. **Exact runtime list** is obtained
   with `YtDlpMediaExtractionEngine.supportedSites()` /
   `YtDlpAdapter.supportedSites()` / `KarrarDownloader.supportedSites()` or in
   app UI **Engine & supported sites**. It is not a guarantee any URL succeeds.
4. **Single public link**, no automatic playlist expansion in `YtDlpAdapter`
   (`--no-playlist`). Playlist support exists in researched upstreams but is not
   claimed unless tested in Karrar. `media-extraction-poc` has separate playlist
   research; no claim of live verified playlist downloading here.
5. **Subtitles** if engine returns them; no fabricated captions.
6. **MP3** audio extraction on engine-backed downloads; audio-only source
   formats when returned. No promise every site has audio-only.
7. **Media3** local playback of downloaded files.

## Target platform catalogue in `PlatformCatalog`

These names are **targets/catalog entries, not support promises**. `CatalogAdapter`
does not fake extraction. Real chance depends on `yt-dlp` extractor version,
public URL, source terms, DRM, login, region, rate limits, anti-bot, etc.

| Platform | Domains / target | Current honest status |
| --- | --- | --- |
| YouTube | youtube.com, youtu.be, youtube-nocookie.com, ytimg.com | Engine candidate; no Karrar permitted live test |
| TikTok | tiktok.com | Engine candidate; no Karrar permitted live test |
| Instagram | instagram.com, ig.me | Public-only engine candidate; no private access |
| Facebook | facebook.com, fb.com, facebook.net | Public-only engine candidate; no login |
| X / Twitter | x.com, twitter.com, twimg.com, t.co | Public-only engine candidate |
| Reddit | reddit.com, redd.it, i.redd.it, v.redd.it | Public direct + engine candidate |
| Pinterest | pinterest.com, pinimg.com | Unavailable in static catalogue; engine may differ |
| Snapchat | snapchat.com | Disabled; ephemeral/private; no method |
| Vimeo | vimeo.com, vumbnail.com | Unavailable verified; public only if source permits |
| Threads | threads.net, threads.com | Public-only engine candidate |
| Twitch | twitch.tv | Unavailable verified; VOD access controls |
| Dailymotion | dailymotion.com, dailymotion.cn | Unavailable verified |
| Likee | likee.video | Unavailable verified |
| Kwai | kwai.com | Unavailable verified |
| Bluesky | bsky.app | Unavailable verified; public API exists |
| Mastodon | mastodon.social, mastodon.online, federated instances | Instance-specific; unavailable verified |
| Rumble | rumble.com | Unavailable verified |
| Odysee | odysee.com | Unavailable verified |
| PeerTube | peertube.video, federated instances | Instance-specific; unavailable verified |
| Tumblr | tumblr.com | Unavailable verified |
| VK | vk.com, vk.ru | Public-only; no auth |
| OK.ru | ok.ru | Public-only; no auth |
| Rutube | rutube.ru | Unavailable verified |
| Douyin (抖音) | douyin.com | Unavailable verified; no regional/DRM bypass |
| Weibo (微博) | weibo.com, weibo.cn | Unavailable verified; no auth |
| Kuaishou (快手) | kuaishou.com | Unavailable verified |
| Xiaohongshu / RedNote (小红书) | xiaohongshu.com, xhslink.com | Unavailable verified |
| Bilibili (哔哩哔哩) | bilibili.com, b23.tv | Unavailable verified; no regional bypass |
| Xigua Video (西瓜视频) | ixigua.com | Unavailable verified |
| AcFun | acfun.cn | Unavailable verified |
| Youku (优酷) | youku.com | Unavailable verified |
| iQIYI (爱奇艺) | iqiyi.com | Unavailable verified |
| Tencent Video | v.qq.com | Unavailable verified |
| WeChat Channels (视频号) | weixin.qq.com, channels.weixin.qq.com | Disabled; no public web path |
| Niconico | nicovideo.jp, niconico.jp | Unavailable verified; no auth |
| NAVER TV | tv.naver.com | Unavailable verified |
| SOOP / AfreecaTV | sooplive.com, afreecatv.com | Unavailable verified |
| LINE VOOM | line.me | Unavailable verified |
| Zalo | zalo.me | Unavailable verified |
| Lemon8 | lemon8-app.com, lemon8.us | Unavailable verified |
| Triller | triller.co, triller.tv | Unavailable verified |
| Ximalaya (audio) | ximalaya.com, xima.tv | Unavailable verified; no auth |
| other platforms discovered | rely on `supportedSites()` | Unknown until real test |

## Unsupported always

- DRM-protected content.
- Paywalled, private, members-only, login-only, age-restricted requiring auth.
- Local/private network addresses.
- Credentials in URL; no cookie/session capture.
- `data:`, `blob:`, `file:`, `ftp`, `javascript`, `content:` input.
- Anti-bot / paywall / DRM / geo / rate-limit bypass.
- Unsupported codecs/formats not returned by source/FFmpeg.
- Claiming `VERIFIED` without recorded permitted test.

## Real test evidence

See `docs/REAL_EXTRACTION_TEST_RESULTS.md`. No permitted live URL test is claimed
unless explicitly recorded there.
