package com.karrar.downloadmanager

import com.karrar.downloadmanager.platform.adapters.HtmlMediaParser
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The page extractor is the path that still works when the bundled Python
 * runtime cannot start, so its parsing rules are pinned by tests: entities are
 * decoded, relative URLs resolved, and non-files (data:, HLS, DASH) rejected.
 */
class HtmlMediaParserTest {

    private val base = "https://page.example.com/watch?v=1".toHttpUrl()

    @Test
    fun `reads open graph video, title and thumbnail`() {
        val html = """
            <html><head>
              <meta property="og:title" content="Real title">
              <meta property="og:image" content="/thumb.jpg">
              <meta property="og:video:secure_url" content="https://cdn.example.com/v.mp4?sig=1&amp;t=2">
              <meta name="twitter:player:stream" content="//cdn.example.com/s.webm">
            </head></html>
        """.trimIndent()

        val page = HtmlMediaParser.parse(html, base)

        assertEquals("Real title", page.title)
        assertEquals("https://page.example.com/thumb.jpg", page.thumbnailUrl)
        assertEquals(
            listOf(
                "https://page.example.com/thumb.jpg",
                "https://cdn.example.com/v.mp4?sig=1&t=2",
                "https://cdn.example.com/s.webm",
            ),
            page.media.map { it.url },
        )
        assertEquals("image/jpeg", page.media.first().mimeType)
        assertEquals("video/mp4", page.media[1].mimeType)
        assertEquals("video/webm", page.media[2].mimeType)
    }

    @Test
    fun `resolves relative video and source tags`() {
        val html = """
            <video src="/rel/clip.mp4"></video>
            <source src="media/audio.m4a">
        """.trimIndent()

        val page = HtmlMediaParser.parse(html, base)

        assertEquals(
            listOf(
                "https://page.example.com/rel/clip.mp4",
                "https://page.example.com/media/audio.m4a",
            ),
            page.media.map { it.url },
        )
        assertTrue(page.media[1].mimeType.startsWith("audio/"))
    }

    @Test
    fun `reads image-only X Twitter tweet webp image`() {
        val html = """
            <html><head>
              <meta property="og:title" content="Mitchell on X: How I see every big AI CEO">
              <meta property="og:image" content="https://pbs.twimg.com/media/HY577GUWUAA6DYk?format=webp&amp;name=large">
              <meta property="og:image" content="https://pbs.twimg.com/media/HY577GUWUAA6DYk?format=webp&amp;name=large">
              <meta name="twitter:card" content="summary_large_image">
              <meta name="twitter:image" content="https://pbs.twimg.com/media/HY577GUWUAA6DYk?format=webp&amp;name=large">
            </head></html>
        """.trimIndent()

        val page = HtmlMediaParser.parse(html, "https://x.com/i/status/2129953829663965405".toHttpUrl())

        assertEquals(1, page.media.size)
        assertEquals("image/webp", page.media.single().mimeType)
        assertEquals("WEBP", page.media.single().label)
    }

    @Test
    fun `reads json-ld contentUrl`() {
        val html = """
            <script type="application/ld+json">
              {"@type":"VideoObject","contentUrl":"https:\/\/cdn.example.com\/ld.mp4"}
            </script>
        """.trimIndent()

        val page = HtmlMediaParser.parse(html, base)

        assertEquals(listOf("https://cdn.example.com/ld.mp4"), page.media.map { it.url })
    }

    @Test
    fun `rejects inline, hls and dash payloads`() {
        val html = """
            <source src="data:video/mp4;base64,AAAA">
            <source src="https://cdn.example.com/live/index.m3u8">
            <source src="https://cdn.example.com/live/manifest.mpd">
            <source src="blob:https://page.example.com/1234">
        """.trimIndent()

        val page = HtmlMediaParser.parse(html, base)

        assertTrue(page.media.isEmpty())
    }

    @Test
    fun `never treats an embed page url as a media file`() {
        val html = """
            <meta property="og:video" content="https://www.youtube.com/embed/abc123">
            <meta property="og:video:url" content="https://player.example.com/watch/42">
            <meta property="twitter:player:stream" content="https://cdn.example.com/ok.mp4">
        """.trimIndent()

        val page = HtmlMediaParser.parse(html, base)

        // Only the real file survives; player/embed pages are not formats.
        assertEquals(listOf("https://cdn.example.com/ok.mp4"), page.media.map { it.url })
    }

    @Test
    fun `falls back to the document title and deduplicates urls`() {
        val html = """
            <html><head><title>  Document title  </title></head>
            <body>
              <video src="https://cdn.example.com/same.mp4"></video>
              <source src="https://cdn.example.com/same.mp4">
            </body></html>
        """.trimIndent()

        val page = HtmlMediaParser.parse(html, base)

        assertEquals("Document title", page.title)
        assertEquals(1, page.media.size)
    }

    @Test
    fun `reads preload links, lazy video attributes and unicode json-ld`() {
        val html = """
            <html><head>
              <link rel="preload" as="video" href="https://cdn.example.com/hero.mp4">
              <script type="application/ld+json">
                {"@type":"VideoObject","contentUrl":"https:\u002F\u002Fcdn.example.com\u002Fld.mp4"}
              </script>
            </head><body>
              <video data-src="https://cdn.example.com/lazy.mp4" poster="/poster.jpg"></video>
              <a href="https://cdn.example.com/not-a-video.html">html page</a>
            </body></html>
        """.trimIndent()

        val page = HtmlMediaParser.parse(html, base)

        assertEquals(
            listOf(
                "https://cdn.example.com/lazy.mp4",
                "https://page.example.com/poster.jpg",
                "https://cdn.example.com/hero.mp4",
                "https://cdn.example.com/ld.mp4",
            ),
            page.media.map { it.url },
        )
        assertEquals("video/mp4", page.media.first().mimeType)
    }

    @Test
    fun `reads x style video variant objects and ignores hls variants`() {
        val html = """
            <script>window.__INITIAL_STATE__={"entities":{"videos":[{"variants":[
              {"bitrate":2176000,"content_type":"video/mp4","url":"https:\/\/video.twimg.com\/ext\/clip.mp4?tag=1"},
              {"content_type":"application/x-mpegURL","url":"https:\/\/video.twimg.com\/pl\/playlist.m3u8"}
            ]}]}}</script>
        """.trimIndent()

        val page = HtmlMediaParser.parse(html, "https://x.com/user/status/123".toHttpUrl())

        assertEquals(
            listOf("https://video.twimg.com/ext/clip.mp4?tag=1"),
            page.media.map { it.url },
        )
        assertEquals("video/mp4", page.media.single().mimeType)
    }

    @Test
    fun `returns nothing for a page without media`() {
        val page = HtmlMediaParser.parse("<html><body>hello</body></html>", base)

        assertNull(page.title)
        assertNull(page.thumbnailUrl)
        assertTrue(page.media.isEmpty())
        assertFalse(page.media.any { it.url.contains("javascript") })
    }

    @Test
    fun `reads weibo public payload images and mp4 stream`() {
        val html = """
            <script>
              ${'$'}render_data = {"status":{
                "pic_infos":{
                  "001":{"large":{"url":"https:\/\/wx1.sinaimg.cn\/large\/abc.jpg"}},
                  "002":{"large":{"url":"https:\/\/wx2.sinaimg.cn\/large\/def.png"}},
                  "avatar":{"large":{"url":"https:\/\/tvax1.sinaimg.cn\/avatar\/me.jpg"}}
                },
                "page_info":{"media_info":{"stream_url":"https:\/\/f.video.weibocdn.com\/o0\/clip.mp4?label=mp4_720p"}}
              }};
            </script>
        """.trimIndent()

        val page = HtmlMediaParser.parse(html, "https://weibo.com/1/abc".toHttpUrl())

        assertEquals(
            listOf(
                "https://wx1.sinaimg.cn/large/abc.jpg",
                "https://wx2.sinaimg.cn/large/def.png",
                "https://f.video.weibocdn.com/o0/clip.mp4?label=mp4_720p",
            ),
            page.media.map { it.url },
        )
        assertEquals("image/jpeg", page.media[0].mimeType)
        assertEquals("image/png", page.media[1].mimeType)
        assertEquals("video/mp4", page.media[2].mimeType)
    }

    @Test
    fun `reads xiaohongshu note payload with unicode escaped slashes`() {
        val html = """
            <script>window.__INITIAL_STATE__={
              "note":{"imageList":[
                {"urlDefault":"http:\u002F\u002Fsns-webpic-qc.xhscdn.com\u002F2026\u002Fabc!nd_dft_wlteh_webp_3"},
                {"urlDefault":"http:\u002F\u002Fsns-webpic-qc.xhscdn.com\u002F2026\u002Fdef!nd_dft_wlteh_webp_3"}
              ],"video":{"media":{"stream":{"h264":[
                {"masterUrl":"http:\u002F\u002Fsns-video-bd.xhscdn.com\u002Fstream\u002Fvid"}
              ]}}}}
            }</script>
        """.trimIndent()

        val page = HtmlMediaParser.parse(html, "https://www.xiaohongshu.com/explore/123".toHttpUrl())

        assertEquals(3, page.media.size)
        assertEquals("image/jpeg", page.media[0].mimeType)
        assertEquals("image/jpeg", page.media[1].mimeType)
        assertEquals("video/mp4", page.media[2].mimeType)
        assertEquals(
            "http://sns-video-bd.xhscdn.com/stream/vid",
            page.media[2].url,
        )
    }

    @Test
    fun `reads bilibili progressive mp4 and rejects avatars`() {
        val html = """
            <script>window.__playinfo__={"data":{"durl":[
              {"url":"https:\/\/upos-sz-mirrorcos.bilivideo.com\/upgcxcode\/clip.mp4?e=1"},
              {"backup_url":["https:\/\/upos-hz-mirrorakam.akamaized.net\/upgcxcode\/backup.mp4?e=2"]}
            ]}}</script>
            <img src="https://i0.hdslb.com/bfs/face/avatar_icon.jpg">
        """.trimIndent()

        val page = HtmlMediaParser.parse(html, "https://www.bilibili.com/video/BV1abc".toHttpUrl())

        assertEquals(
            listOf(
                "https://upos-sz-mirrorcos.bilivideo.com/upgcxcode/clip.mp4?e=1",
                "https://upos-hz-mirrorakam.akamaized.net/upgcxcode/backup.mp4?e=2",
            ),
            page.media.map { it.url },
        )
        assertTrue(page.media.all { it.mimeType == "video/mp4" })
        assertFalse(page.media.any { it.url.contains("avatar") })
    }

    @Test
    fun `reads kuaishou mp4 but not avatar photoUrl`() {
        val html = """
            <script>window.__APOLLO_STATE__={
              "Photo:1":{"photoUrl":"https:\/\/v1.kwaicdn.com\/upic\/clip.mp4?tag=1"},
              "User:1":{"photoUrl":"https:\/\/p1.a.kwimgs.com\/avatar\/me.jpg"}
            }</script>
        """.trimIndent()

        val page = HtmlMediaParser.parse(html, "https://www.kuaishou.com/short-video/3xabc".toHttpUrl())

        assertEquals(
            listOf("https://v1.kwaicdn.com/upic/clip.mp4?tag=1"),
            page.media.map { it.url },
        )
        assertEquals("video/mp4", page.media.single().mimeType)
    }
}
