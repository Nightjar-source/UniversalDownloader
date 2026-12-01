package com.universaldownloader.poc.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineRouterTest {

    @Test
    fun `valid link prefers yt-dlp whenever the runtime is up`() {
        assertEquals(
            EngineRouter.Target.YT_DLP,
            EngineRouter.route("https://example.com/watch?v=abc", ytDlpAvailable = true),
        )
        assertEquals(
            EngineRouter.Target.YT_DLP,
            EngineRouter.route("https://example.com/video.mp4", ytDlpAvailable = true),
        )
    }

    @Test
    fun `without yt-dlp only direct media files fall back to http`() {
        assertEquals(
            EngineRouter.Target.DIRECT,
            EngineRouter.route("https://example.com/a.mp4", ytDlpAvailable = false),
        )
        assertEquals(
            EngineRouter.Target.NONE,
            EngineRouter.route("https://example.com/watch?v=abc", ytDlpAvailable = false),
        )
        assertEquals(
            EngineRouter.Target.NONE,
            EngineRouter.route("https://www.youtube.com/watch?v=abc", ytDlpAvailable = false),
        )
    }

    @Test
    fun `invalid or unsafe urls are refused`() {
        assertEquals(EngineRouter.Target.NONE, EngineRouter.route("", ytDlpAvailable = true))
        assertEquals(EngineRouter.Target.NONE, EngineRouter.route("   ", ytDlpAvailable = true))
        assertEquals(
            EngineRouter.Target.NONE,
            EngineRouter.route("file:///etc/passwd", ytDlpAvailable = true),
        )
        assertEquals(
            EngineRouter.Target.NONE,
            EngineRouter.route("javascript:alert(1)", ytDlpAvailable = true),
        )
        assertEquals(
            EngineRouter.Target.NONE,
            EngineRouter.route("https://user:pass@example.com/a.mp4", ytDlpAvailable = true),
        )
        assertEquals(
            EngineRouter.Target.NONE,
            EngineRouter.route("not a url at all", ytDlpAvailable = true),
        )
    }

    @Test
    fun `refusal reasons are specific and honest`() {
        assertNotNull(EngineRouter.refusalReason("", ytDlpAvailable = true))
        assertNotNull(
            EngineRouter.refusalReason("https://example.com/watch?v=1", ytDlpAvailable = false),
        )
        assertNull(
            EngineRouter.refusalReason("https://example.com/watch?v=1", ytDlpAvailable = true),
        )
        val reason = EngineRouter.refusalReason(
            "https://example.com/watch?v=1",
            ytDlpAvailable = false,
        )!!
        assertTrue(reason.contains("yt-dlp"))
        assertTrue(reason.contains("direct"))
    }

    @Test
    fun `url validation accepts plain public links`() {
        assertEquals(
            "https://example.com/a.mp4",
            PocUrls.validate("  https://example.com/a.mp4  "),
        )
        assertEquals("http://example.com/x", PocUrls.validate("http://example.com/x"))
        assertNull(PocUrls.validate(""))
        assertNull(PocUrls.validate("ftp://example.com/x.mp4"))
        assertNull(PocUrls.validate("https:///nohost"))
    }

    @Test
    fun `direct detection only matches known media extensions`() {
        assertTrue(PocUrls.looksDirect("https://example.com/clip.mp4"))
        assertTrue(PocUrls.looksDirect("https://example.com/song.m4a?sig=1"))
        assertTrue(!PocUrls.looksDirect("https://example.com/page.html"))
        assertTrue(!PocUrls.looksDirect("https://example.com/watch?v=abc"))
    }
}
