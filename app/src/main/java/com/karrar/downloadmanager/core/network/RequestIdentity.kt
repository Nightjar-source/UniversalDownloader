package com.karrar.downloadmanager.core.network

/**
 * Identity sent with a request: the app or browser it claims to be, plus the
 * language and any context headers the site expects. It is not a network
 * proxy — it only makes the request look like the client the site serves.
 */
data class RequestIdentity(
    val userAgent: String,
    val acceptLanguage: String = DEFAULT_LANGUAGE,
    val extraHeaders: Map<String, String> = emptyMap(),
) {
    private companion object {
        const val DEFAULT_LANGUAGE = "en-US,en;q=0.9,ar;q=0.8"
    }
}

/**
 * Host-based identity table.
 *
 * Order is best-first and the first matching rule wins. Everything that is not
 * listed falls back to a current Chrome Android identity, so an unknown site
 * still receives a sane, modern browser request instead of a bare Java client.
 */
object RequestIdentities {

    // Current mobile/desktop Chrome baseline (2027-ready). WebView itself
    // updates through Play Store; a stale UA string still triggers "unsupported
    // browser" walls and old client downgrades, so it is refreshed with the app.
    const val CHROME_ANDROID =
        "Mozilla/5.0 (Linux; Android 16; K) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/143.0.0.0 Mobile Safari/537.36"

    private const val CHROME_DESKTOP =
        "Mozilla/5.0 (Windows NT 11.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36"

    private const val SAFARI_IOS =
        "Mozilla/5.0 (iPhone; CPU iPhone OS 26_0 like Mac OS X) " +
            "AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 " +
            "Mobile/15E148 Safari/604.1"

    // App identities. Versions are part of the moving target and are refreshed
    // with the app; sites mainly look at the shape, not the patch number.
    private const val YOUTUBE_APP =
        "com.google.android.youtube/19.45.36 (Linux; U; Android 14; en_US) gzip"
    private const val INSTAGRAM_APP =
        "Instagram 349.0.0.34.85 Android (34/14; 420dpi; 1080x2400; " +
            "samsung; SM-S918B; dm3q; qcom; en_US; 567067343352427)"
    private const val TIKTOK_APP =
        "com.zhiliaoapp.musically/2023405030 (Linux; U; Android 14; en; " +
            "SM-S918B; Build/UP1A.231005.007; Cronet/58.0.2991.0)"
    private const val THREADS_APP =
        "Barcelona/349.0.0.34.85 (Android 14; 420dpi; 1080x2400)"
    private const val REDDIT_APP =
        "Reddit/Version 2024.45.0/Build 1688000/Android 14"
    private const val DOUYIN_APP =
        "com.ss.android.ugc.aweme/290301 (Linux; U; Android 14; zh_CN; " +
            "SM-S918B; Build/UP1A.231005.007)"
    private const val XIAOHONGSHU_APP =
        "com.xingin.xhs/8030239 (Linux; U; Android 14; zh_CN)"

    private val RULES: List<Pair<Regex, RequestIdentity>> = listOf(
        rule(
            "youtube\\.com|youtu\\.be|youtube-nocookie\\.com|googlevideo\\.com|ytimg\\.com",
            RequestIdentity(
                userAgent = YOUTUBE_APP,
                acceptLanguage = "en-US,en;q=0.9",
                extraHeaders = mapOf("Origin" to "https://www.youtube.com"),
            ),
        ),
        rule(
            "instagram\\.com|cdninstagram\\.com|igcdn\\.com|fbcdn\\.net",
            RequestIdentity(INSTAGRAM_APP, "en-US,en;q=0.9"),
        ),
        rule(
            "tiktok\\.com|tiktokcdn\\.com|tiktokv\\.com|musical\\.ly|ibytedtos\\.com",
            RequestIdentity(TIKTOK_APP, "en-US,en;q=0.9"),
        ),
        rule("threads\\.net|threads\\.com", RequestIdentity(THREADS_APP, "en-US,en;q=0.9")),
        rule(
            "sc-cdn\\.net|snapchat\\.com|snap\\.com",
            RequestIdentity(
                userAgent = CHROME_ANDROID,
                acceptLanguage = "en-US,en;q=0.9",
                extraHeaders = mapOf(
                    "Referer" to "https://www.snapchat.com/",
                    "Origin" to "https://www.snapchat.com",
                ),
            ),
        ),
        rule(
            "twimg\\.com|x\\.com|twitter\\.com|t\\.co",
            RequestIdentity(
                userAgent = CHROME_ANDROID,
                acceptLanguage = "en-US,en;q=0.9",
                extraHeaders = mapOf("Referer" to "https://x.com/"),
            ),
        ),
        rule(
            "soundcloud\\.com|sndcdn\\.com|snd\\.sc",
            RequestIdentity(
                userAgent = CHROME_ANDROID,
                acceptLanguage = "en-US,en;q=0.9",
                extraHeaders = mapOf("Referer" to "https://soundcloud.com/"),
            ),
        ),
        rule(
            "bandcamp\\.com|bcbits\\.com",
            RequestIdentity(
                userAgent = CHROME_ANDROID,
                acceptLanguage = "en-US,en;q=0.9",
                extraHeaders = mapOf("Referer" to "https://bandcamp.com/"),
            ),
        ),
        rule("reddit\\.com|redd\\.it|redditmedia\\.com", RequestIdentity(REDDIT_APP, "en-US,en;q=0.9")),
        rule(
            "bilibili\\.com|bilivideo\\.com|hdslb\\.com|acgvideo\\.com|b23\\.tv",
            RequestIdentity(
                userAgent = CHROME_ANDROID,
                acceptLanguage = "zh-CN,zh;q=0.9,en;q=0.8",
                extraHeaders = mapOf("Referer" to "https://www.bilibili.com/"),
            ),
        ),
        rule(
            "douyin\\.com|iesdouyin\\.com|amemv\\.com|douyincdn\\.com|douyinpic\\.com",
            RequestIdentity(DOUYIN_APP, "zh-CN,zh;q=0.9"),
        ),
        rule(
            "xiaohongshu\\.com|xhscdn\\.com|xhs\\.link",
            RequestIdentity(XIAOHONGSHU_APP, "zh-CN,zh;q=0.9"),
        ),
        rule(
            "weibo\\.com|weibo\\.cn|sinaimg\\.cn|weibocdn\\.com",
            RequestIdentity(CHROME_ANDROID, "zh-CN,zh;q=0.9", mapOf("Referer" to "https://weibo.com/")),
        ),
        rule(
            "youku\\.com|iqiyi\\.com|iq\\.com|mgtv\\.com|qq\\.com|v\\.qq\\.com|sohu\\.com|" +
                "huya\\.com|douyu\\.com|acfun\\.cn|zhihu\\.com|163\\.com|kuwo\\.cn|" +
                "kugou\\.com|ximalaya\\.com|ixigua\\.com|kuaishou\\.com",
            RequestIdentity(CHROME_ANDROID, "zh-CN,zh;q=0.9"),
        ),
        rule(
            "pixiv\\.net|pximg\\.net|nicovideo\\.jp|nico\\.ms|abema\\.tv",
            RequestIdentity(CHROME_ANDROID, "ja-JP,ja;q=0.9,en;q=0.8"),
        ),
        rule(
            "naver\\.com|vlive\\.tv|kakao\\.com|daum\\.net|afreecatv\\.com",
            RequestIdentity(CHROME_ANDROID, "ko-KR,ko;q=0.9,en;q=0.8"),
        ),
        rule(
            "vk\\.com|vkvideo\\.ru|ok\\.ru|rutube\\.ru|dzen\\.ru|yandex\\.ru|mail\\.ru",
            RequestIdentity(CHROME_ANDROID, "ru-RU,ru;q=0.9,en;q=0.8"),
        ),
        rule(
            "vimeo\\.com|dailymotion\\.com|soundcloud\\.com|bandcamp\\.com|rumble\\.com|" +
                "odysee\\.com|bitchute\\.com|peertube|twitch\\.tv|kick\\.com|" +
                "telegram\\.org|t\\.me|snapchat\\.com|pinterest\\.com|bluesky|" +
                "mastodon|tumblr\\.com|imgur\\.com|flickr\\.com|linkedin\\.com|" +
                "likee\\.video|moj\\.com|shahid\\.net|ted\\.com|bbc\\.com|bbc\\.co\\.uk|" +
                "cnn\\.com|aljazeera\\.net|mixcloud\\.com|audiomack\\.com|iheart\\.com|" +
                "tunein\\.com|redgifs\\.com",
            RequestIdentity(CHROME_ANDROID),
        ),
    )

    /** Chrome desktop profile, used when the browser is switched to desktop mode. */
    val desktopBrowser: RequestIdentity = RequestIdentity(CHROME_DESKTOP, "en-US,en;q=0.9,ar;q=0.8")
    val mobileBrowser: RequestIdentity = RequestIdentity(CHROME_ANDROID, "en-US,en;q=0.9,ar;q=0.8")
    val iosBrowser: RequestIdentity = RequestIdentity(SAFARI_IOS, "en-US,en;q=0.9,ar;q=0.8")

    /** Identity for a request to [host]; never null, always browser-safe. */
    fun forHost(host: String?): RequestIdentity {
        val normalized = host?.lowercase()?.substringAfterLast('@') ?: return mobileBrowser
        val bare = normalized.substringBefore(':')
        return RULES.firstOrNull { (pattern, _) -> pattern.containsMatchIn(bare) }?.second
            ?: mobileBrowser
    }

    private val CHROME_MAJOR = Regex("""Chrome/(\d+)""")

    /**
     * Client hints matching a Chrome UA. Modern sites compare Sec-CH-UA with
     * the User-Agent header; OkHttp does not add them on its own. Empty for
     * non-Chrome / app identities so those requests stay honest.
     */
    fun clientHints(userAgent: String): Map<String, String> {
        val major = CHROME_MAJOR.find(userAgent)?.groupValues?.getOrNull(1) ?: return emptyMap()
        val mobile = if (userAgent.contains("Mobile", ignoreCase = true)) "?1" else "?0"
        val platform = when {
            userAgent.contains("Android", ignoreCase = true) -> "\"Android\""
            userAgent.contains("Windows", ignoreCase = true) -> "\"Windows\""
            userAgent.contains("Mac OS", ignoreCase = true) -> "\"macOS\""
            userAgent.contains("Linux", ignoreCase = true) -> "\"Linux\""
            else -> "\"Unknown\""
        }
        return mapOf(
            "Sec-CH-UA" to "\"Chromium\";v=\"$major\", \"Google Chrome\";v=\"$major\", \"Not_A Brand\";v=\"24\"",
            "Sec-CH-UA-Mobile" to mobile,
            "Sec-CH-UA-Platform" to platform,
        )
    }

    /**
     * Identity for the visible WebView. It keeps the destination's language but
     * always stays a real browser: an app agent in a WebView makes most sites
     * show an "open in app" wall instead of the page the user wants to read.
     */
    fun browserForHost(host: String?): RequestIdentity =
        RequestIdentity(CHROME_ANDROID, forHost(host).acceptLanguage)

    /** The pair only exists to keep the rule table readable. */
    private fun rule(pattern: String, identity: RequestIdentity): Pair<Regex, RequestIdentity> =
        Regex(pattern, RegexOption.IGNORE_CASE) to identity
}
