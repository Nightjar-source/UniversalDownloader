package com.karrar.downloadmanager.platform.adapters

import com.karrar.downloadmanager.core.model.SupportStatus

/**
 * Research catalogue. This is a discovery backlog, NOT a support promise.
 * Every entry is UNAVAILABLE or DISABLED until an adapter is tested with
 * permitted public content and recorded with evidence in docs/PLATFORM_SUPPORT.md.
 */
data class PlatformDefinition(
    val id: String,
    val displayName: String,
    val domains: Set<String>,
    val shortDomains: Set<String> = emptySet(),
    val status: SupportStatus,
    val limitation: String,
    val authenticationRequired: Boolean = false,
    val evidence: String = "Research only; no successful permitted extraction test recorded.",
    val lastTested: String? = null,
)

object PlatformCatalog {
    private const val NO_METHOD =
        "No verified permitted extraction path in this build. Do not treat this entry as supported."
    private const val TO_S =
        "Downloading may conflict with the service terms or protected content policies; no permitted method is implemented."
    private const val AUTH =
        "Public, account-free content only; authenticated or private content is deliberately not accessed."
    private const val REGION =
        "Regional availability and access controls prevent a reliable permitted method in this build."

    val definitions: List<PlatformDefinition> = listOf(
        def("youtube", "YouTube", setOf("youtube.com", "youtube-nocookie.com", "ytimg.com"), setOf("youtu.be"), SupportStatus.DISABLED, TO_S),
        def("tiktok", "TikTok", setOf("tiktok.com"), status = SupportStatus.DISABLED, limitation = TO_S),
        def("instagram", "Instagram", setOf("instagram.com"), setOf("ig.me"), SupportStatus.DISABLED, TO_S),
        def("facebook", "Facebook", setOf("facebook.com", "fb.com", "facebook.net"), status = SupportStatus.DISABLED, limitation = TO_S),
        def("x", "X / Twitter", setOf("x.com", "twitter.com", "twimg.com"), setOf("t.co"), SupportStatus.DISABLED, TO_S),
        def("reddit", "Reddit", setOf("reddit.com", "redd.it", "i.redd.it", "v.redd.it"), status = SupportStatus.UNAVAILABLE, limitation = "Only public direct media hosts such as i.redd.it are handled by the direct-media adapter."),
        def("pinterest", "Pinterest", setOf("pinterest.com", "pinimg.com"), status = SupportStatus.UNAVAILABLE, limitation = NO_METHOD),
        def("snapchat", "Snapchat", setOf("snapchat.com", "sc-cdn.net"), status = SupportStatus.EXPERIMENTAL, limitation = "Public Snap pages and media URLs visible to the in-app browser session; private or expired snaps are not retrieved."),
        def("vimeo", "Vimeo", setOf("vimeo.com", "vumbnail.com"), status = SupportStatus.UNAVAILABLE, limitation = "Only explicitly public, downloadable media would be eligible; no verified method."),
        def("threads", "Threads", setOf("threads.net", "threads.com"), status = SupportStatus.DISABLED, limitation = TO_S),
        def("twitch", "Twitch", setOf("twitch.tv"), status = SupportStatus.UNAVAILABLE, limitation = "VOD access controls and rate limits; no verified permitted method."),
        def("dailymotion", "Dailymotion", setOf("dailymotion.com", "dailymotion.cn"), status = SupportStatus.UNAVAILABLE, limitation = NO_METHOD),
        def("likee", "Likee", setOf("likee.video"), status = SupportStatus.UNAVAILABLE, limitation = REGION),
        def("kwai", "Kwai", setOf("kwai.com"), status = SupportStatus.UNAVAILABLE, limitation = REGION),
        def("bluesky", "Bluesky", setOf("bsky.app"), status = SupportStatus.UNAVAILABLE, limitation = "Public API exists; no verified permitted media download path recorded."),
        def("mastodon", "Mastodon", setOf("mastodon.social", "mastodon.online"), status = SupportStatus.UNAVAILABLE, limitation = "Instance-specific APIs; no verified permitted download path recorded."),
        def("rumble", "Rumble", setOf("rumble.com"), status = SupportStatus.UNAVAILABLE, limitation = NO_METHOD),
        def("odysee", "Odysee", setOf("odysee.com"), status = SupportStatus.UNAVAILABLE, limitation = NO_METHOD),
        def("peertube", "PeerTube", setOf("peertube.video"), status = SupportStatus.UNAVAILABLE, limitation = "Instance-specific APIs; no verified permitted download path recorded."),
        def("tumblr", "Tumblr", setOf("tumblr.com"), status = SupportStatus.UNAVAILABLE, limitation = NO_METHOD),
        def("vk", "VK", setOf("vk.com", "vk.ru"), status = SupportStatus.UNAVAILABLE, limitation = AUTH),
        def("okru", "OK.ru", setOf("ok.ru"), status = SupportStatus.UNAVAILABLE, limitation = AUTH),
        def("rutube", "Rutube", setOf("rutube.ru"), status = SupportStatus.UNAVAILABLE, limitation = REGION),

        def("douyin", "Douyin (抖音)", setOf("douyin.com"), status = SupportStatus.UNAVAILABLE, limitation = REGION),
        def("weibo", "Weibo (微博)", setOf("weibo.com", "weibo.cn"), status = SupportStatus.EXPERIMENTAL, limitation = "Public post payload only (large images / mp4 streams); login-gated or deleted posts are not retrieved."),
        def("kuaishou", "Kuaishou (快手)", setOf("kuaishou.com"), status = SupportStatus.EXPERIMENTAL, limitation = "Public page payload only (mp4 / images); login or region gated content is not retrieved."),
        def("xiaohongshu", "Xiaohongshu / RedNote (小红书)", setOf("xiaohongshu.com", "xhslink.com"), status = SupportStatus.EXPERIMENTAL, limitation = "Public note payload only (images / video streams); login or region gated notes are not retrieved."),
        def("bilibili", "Bilibili (哔哩哔哩)", setOf("bilibili.com", "b23.tv"), status = SupportStatus.EXPERIMENTAL, limitation = "Public progressive mp4 payloads only; DRM, DASH-only and region locked videos are not retrieved."),
        def("xigua", "Xigua Video (西瓜视频)", setOf("ixigua.com"), status = SupportStatus.UNAVAILABLE, limitation = REGION),
        def("acfun", "AcFun", setOf("acfun.cn"), status = SupportStatus.UNAVAILABLE, limitation = REGION),
        def("youku", "Youku (优酷)", setOf("youku.com"), status = SupportStatus.UNAVAILABLE, limitation = AUTH),
        def("iqiyi", "iQIYI (爱奇艺)", setOf("iqiyi.com"), status = SupportStatus.UNAVAILABLE, limitation = AUTH),
        def("tencent-video", "Tencent Video", setOf("v.qq.com"), status = SupportStatus.UNAVAILABLE, limitation = AUTH),
        def("wechat-channels", "WeChat Channels (视频号)", setOf("weixin.qq.com"), status = SupportStatus.DISABLED, limitation = "No public web access path; deliberately not implemented."),

        def("niconico", "Niconico", setOf("nicovideo.jp", "niconico.jp"), status = SupportStatus.UNAVAILABLE, limitation = AUTH),
        def("naver-tv", "NAVER TV", setOf("tv.naver.com"), status = SupportStatus.UNAVAILABLE, limitation = REGION),
        def("soop", "SOOP / AfreecaTV", setOf("sooplive.com", "afreecatv.com"), status = SupportStatus.UNAVAILABLE, limitation = REGION),
        def("line-voom", "LINE VOOM", setOf("line.me"), status = SupportStatus.UNAVAILABLE, limitation = REGION),
        def("zalo", "Zalo", setOf("zalo.me"), status = SupportStatus.UNAVAILABLE, limitation = REGION),
        def("lemon8", "Lemon8", setOf("lemon8-app.com", "lemon8.us"), status = SupportStatus.UNAVAILABLE, limitation = REGION),
        def("triller", "Triller", setOf("triller.co", "triller.tv"), status = SupportStatus.UNAVAILABLE, limitation = NO_METHOD),
        def("ximalaya", "Ximalaya (audio)", setOf("ximalaya.com", "xima.tv"), status = SupportStatus.UNAVAILABLE, limitation = "Audio catalogue is largely access-controlled; no verified permitted download path."),
    )

    private fun def(
        id: String,
        name: String,
        domains: Set<String>,
        shortDomains: Set<String> = emptySet(),
        status: SupportStatus,
        limitation: String,
    ) = PlatformDefinition(
        id = id, displayName = name, domains = domains, shortDomains = shortDomains,
        status = status, limitation = limitation,
    )
}
