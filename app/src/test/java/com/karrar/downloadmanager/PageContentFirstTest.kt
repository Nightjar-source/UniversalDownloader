package com.karrar.downloadmanager

import com.karrar.downloadmanager.core.model.Outcome
import com.karrar.downloadmanager.platform.adapters.HtmlMediaAdapter
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Discovery is content-first: the link itself is probed and the server's
 * content type decides, not the host name and not a URL pattern.
 */
class PageContentFirstTest {

    private fun clientServing(mime: String, body: String): OkHttpClient =
        OkHttpClient.Builder().addInterceptor { chain: Interceptor.Chain ->
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(body.toResponseBody(mime.toMediaTypeOrNull()))
                .build()
        }.build()

    @Test
    fun `a media link with no extension is still one format`() = runBlocking {
        val result = HtmlMediaAdapter().resolve(
            "https://unknown.example/track?id=abc&sig=xyz".toHttpUrl(),
            clientServing("video/mp4", "not-read"),
        )

        val info = (result as Outcome.Success).value
        assertEquals(1, info.formats.size)
        assertEquals("video/mp4", info.formats.single().mimeType)
        assertEquals("unknown.example", info.title)
    }

    @Test
    fun `an octet-stream link falls back to the extension hint`() = runBlocking {
        val result = HtmlMediaAdapter().resolve(
            "https://unknown.example/file/clip.webm".toHttpUrl(),
            clientServing("application/octet-stream", "not-read"),
        )

        val info = (result as Outcome.Success).value
        assertEquals("video/webm", info.formats.single().mimeType)
    }

    @Test
    fun `a plain page exposes lazy images and srcset candidates`() = runBlocking {
        val html = """
            <html><head><title>Gallery</title></head><body>
              <img src="data:image/gif;base64,AAAA" data-src="/full/one.jpg">
              <img src="/small/two.webp"
                   srcset="/small/two.webp 320w, /large/two.webp 1280w">
              <picture><source srcset="/hero.avif"><img src="/hero.jpg"></picture>
            </body></html>
        """.trimIndent()

        val result = HtmlMediaAdapter().resolve(
            "https://blog.example/post/7".toHttpUrl(),
            clientServing("text/html; charset=utf-8", html),
        )

        val urls = (result as Outcome.Success).value.formats.map { it.directUrl }
        assertTrue(urls.contains("https://blog.example/full/one.jpg"))
        assertTrue(urls.contains("https://blog.example/large/two.webp"))
        assertTrue(urls.contains("https://blog.example/hero.avif"))
        // The inline data: placeholder is never offered as a file.
        assertTrue(urls.none { it.startsWith("data:") })
    }

    @Test
    fun `parses live session cookie header into host-only cookies`() {
        val url = "https://page.example.com/watch?v=1".toHttpUrl()
        val cookies = com.karrar.downloadmanager.platform.adapters.parseCookieHeader(
            url,
            "sessionid=abc123; csrftoken=xy=z; malformed",
        )

        assertEquals(listOf("sessionid", "csrftoken"), cookies.map { it.name })
        assertEquals(listOf("abc123", "xy=z"), cookies.map { it.value })
        assertTrue(cookies.all { it.hostOnly && it.domain == "page.example.com" })
        assertTrue(cookies.all { it.path == "/" })
        assertTrue(
            com.karrar.downloadmanager.platform.adapters.parseCookieHeader(url, null).isEmpty()
        )
    }

    @Test
    fun `a page with no media fails honestly`() = runBlocking {
        val result = HtmlMediaAdapter().resolve(
            "https://empty.example/".toHttpUrl(),
            clientServing("text/html", "<html><body>nothing</body></html>"),
        )

        assertTrue(result is Outcome.Failure)
    }
}
