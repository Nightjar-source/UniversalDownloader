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
    fun `returns nothing for a page without media`() {
        val page = HtmlMediaParser.parse("<html><body>hello</body></html>", base)

        assertNull(page.title)
        assertNull(page.thumbnailUrl)
        assertTrue(page.media.isEmpty())
        assertFalse(page.media.any { it.url.contains("javascript") })
    }
}
