package com.karrar.downloadmanager

import com.karrar.downloadmanager.feature.browser.BrowserMediaSniffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserMediaSnifferTest {

    private val page = "https://www.douyin.com/video/7717141988521644779"
    private val ua = "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 Chrome/131.0 Mobile Safari/537.36"

    @Test
    fun `whole mp4 request becomes a direct video format`() {
        val url = "https://v3-web.douyinvod.com/abc/video/tos/cn/tos-cn/xyz/?a=1&br=2000"
        val info = BrowserMediaSniffer.sniff(url, null, page, "Douyin clip", ua)

        assertNotNull(info)
        val format = info!!.formats.single()
        assertEquals("video/mp4", format.mimeType)
        assertEquals("mp4", format.container)
        assertEquals(url, format.directUrl)
        assertEquals(page, format.sourceUrl)
        assertEquals(page, format.headers["Referer"])
        assertEquals(ua, format.headers["User-Agent"])
        assertTrue(format.hasVideo)
        assertEquals("Douyin clip", info.title)
    }

    @Test
    fun `extensionless douyin play endpoint is accepted`() {
        val url = "https://www.iesdouyin.com/aweme/v1/play/?video_id=v0200fg10000&ratio=1080p"
        val info = BrowserMediaSniffer.sniff(url, null, page, null, ua)
        assertNotNull(info)
        assertEquals("video/mp4", info!!.formats.single().mimeType)
        assertEquals("www.iesdouyin.com", info.title)
    }

    @Test
    fun `streaming fragments are never offered`() {
        listOf(
            "https://cdn.example.com/master.m3u8",
            "https://cdn.example.com/segment-1.m4s",
            "https://cdn.example.com/chunk.ts",
            "https://cdn.example.com/manifest.mpd",
            "https://cdn.example.com/subtitles.vtt",
        ).forEach { url ->
            assertNull("expected rejection for $url", BrowserMediaSniffer.sniff(url, null, page, null, ua))
        }
    }

    @Test
    fun `images and page assets are never offered`() {
        listOf(
            "https://p3-sign.douyinpic.com/obj/cover.jpeg",
            "https://cdn.example.com/app.js",
            "https://cdn.example.com/site.css",
            "https://cdn.example.com/photo.webp",
        ).forEach { url ->
            assertNull("expected rejection for $url", BrowserMediaSniffer.sniff(url, null, page, null, ua))
        }
    }

    @Test
    fun `the page url itself is not media`() {
        assertNull(BrowserMediaSniffer.sniff(page, null, page, null, ua))
    }

    @Test
    fun `existing mp4 query parameters keep the clean direct url`() {
        val url = "https://example.com/clip.mp4?token=abc&expires=1796932265"
        val info = BrowserMediaSniffer.sniff(url, null, page, null, ua)
        assertEquals(url, info!!.formats.single().directUrl)
    }

    @Test
    fun `audio container is marked audio only`() {
        val info = BrowserMediaSniffer.sniff("https://example.com/track.m4a", null, page, null, ua)
        assertNotNull(info)
        val format = info!!.formats.single()
        assertTrue(format.audioOnly)
        assertEquals("audio/mp4", format.mimeType)
    }

    @Test
    fun `declared media mime is accepted without an extension`() {
        val info = BrowserMediaSniffer.sniff(
            "https://cdn.example.com/media/stream123",
            "video/mp4",
            page,
            null,
            ua,
        )
        assertNotNull(info)
        assertEquals("video/mp4", info!!.formats.single().mimeType)
    }

    @Test
    fun `non http schemes are rejected`() {
        assertNull(BrowserMediaSniffer.sniff("blob:https://douyin.com/123", null, page, null, ua))
        assertNull(BrowserMediaSniffer.sniff("data:video/mp4;base64,AAAA", null, page, null, ua))
    }

    @Test
    fun `googlevideo videoplayback is recognized as media`() {
        val url = "https://rr5---sn-example.googlevideo.com/videoplayback?expire=1&mime=video%2Fmp4&itag=22"
        val info = BrowserMediaSniffer.sniff(url, null, "https://www.youtube.com/watch?v=abc", "YT", ua)
        assertNotNull(info)
        val format = info!!.formats.single()
        assertEquals("video/mp4", format.mimeType)
        assertEquals("mp4", format.container)
        assertTrue(format.hasVideo)
    }
}
