package com.karrar.downloadmanager

import com.karrar.downloadmanager.core.model.AppError
import com.karrar.downloadmanager.core.model.Outcome
import com.karrar.downloadmanager.platform.adapters.DirectMediaAdapter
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

class DirectMediaAdapterTest {

    private fun clientWith(
        code: Int = 200,
        mime: String = "video/mp4",
        contentLength: Long = 128L,
        redirectTo: String? = null,
    ): OkHttpClient = OkHttpClient.Builder().addInterceptor { chain: Interceptor.Chain ->
        val request = chain.request()
        val target = redirectTo?.let { chain.request().url.resolve(it)!! } ?: request.url
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("test")
            .apply {
                if (target != request.url) header("Location", target.toString())
                if (code == 206) header("Content-Range", "bytes 0-0/$contentLength")
            }
            .body("x".repeat(contentLength.toInt()).toResponseBody(mime.toMediaTypeOrNull()))
            .build()
    }.build()

    @Test
    fun `probe returns mime and length from headers`() = runBlocking {
        val result = DirectMediaAdapter().resolve(
            "https://cdn.example.com/movie.mp4".toHttpUrl(),
            clientWith(),
        )
        assertTrue(result is Outcome.Success)
        val info = (result as Outcome.Success).value
        assertEquals("video/mp4", info.formats.single().mimeType)
        assertEquals(128L, info.formats.single().contentLength)
        assertEquals("direct", info.platformId)
    }

    @Test
    fun `non media content type is rejected`() = runBlocking {
        val result = DirectMediaAdapter().resolve(
            "https://cdn.example.com/payload.bin".toHttpUrl(),
            clientWith(mime = "text/html"),
        )
        assertTrue(result is Outcome.Failure)
        assertEquals(AppError.DirectOnly, (result as Outcome.Failure).error)
    }

    @Test
    fun `http error is surfaced`() = runBlocking {
        val result = DirectMediaAdapter().resolve(
            "https://cdn.example.com/movie.mp4".toHttpUrl(),
            clientWith(code = 404),
        )
        assertTrue(result is Outcome.Failure)
        assertEquals(AppError.Http(404), (result as Outcome.Failure).error)
    }

    @Test
    fun `redirect to private address is blocked`() = runBlocking {
        val result = DirectMediaAdapter().resolve(
            "https://cdn.example.com/movie.mp4".toHttpUrl(),
            clientWith(code = 302, redirectTo = "https://127.0.0.1/secret.mp4"),
        )
        // OkHttp follows the redirect; SafeDns/UrlGuard rejects the private target.
        assertTrue(result is Outcome.Failure)
    }
}
