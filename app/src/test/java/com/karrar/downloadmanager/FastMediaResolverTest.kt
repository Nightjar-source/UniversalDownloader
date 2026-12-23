package com.karrar.downloadmanager

import com.karrar.downloadmanager.core.download.FastMediaResolver
import com.karrar.downloadmanager.core.download.LinkAnalyzer
import com.karrar.downloadmanager.core.model.AppError
import com.karrar.downloadmanager.core.model.MediaFormat
import com.karrar.downloadmanager.core.model.MediaInfo
import com.karrar.downloadmanager.core.model.Outcome
import com.karrar.downloadmanager.core.model.PlatformCapabilities
import com.karrar.downloadmanager.core.model.SupportStatus
import com.karrar.downloadmanager.platform.adapters.AdapterRegistry
import com.karrar.downloadmanager.platform.adapters.PlatformAdapter
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FastMediaResolverTest {

    private val page = "https://www.youtube.com/watch?v=abc"

    private fun info(platformId: String, vararg formats: MediaFormat) = MediaInfo(
        platformId = platformId,
        title = "clip",
        sourceUrl = page,
        formats = formats.toList(),
        status = SupportStatus.EXPERIMENTAL,
        extractor = platformId,
    )

    private fun video(id: String, height: Int) = MediaFormat(
        id = id,
        label = "${height}p",
        mimeType = "video/mp4",
        directUrl = "https://cdn.example.com/$id.mp4",
        height = height,
        width = height,
        hasVideo = true,
        hasAudio = true,
        container = "mp4",
    )

    private fun image(id: String) = MediaFormat(
        id = id,
        label = "JPG",
        mimeType = "image/jpeg",
        directUrl = "https://cdn.example.com/$id.jpg",
        hasVideo = false,
        hasAudio = false,
        container = "jpg",
    )

    private class FakeAdapter(
        override val platformId: String,
        private val block: suspend (HttpUrl) -> Outcome<MediaInfo>,
    ) : PlatformAdapter {
        override val displayName = platformId
        override val canonicalDomains: Set<String> = emptySet()
        override val shortDomains: Set<String> = emptySet()

        override fun canHandle(url: HttpUrl) = true

        override fun capabilities() = PlatformCapabilities(
            platformId = platformId,
            displayName = displayName,
            status = SupportStatus.EXPERIMENTAL,
            extractionCapable = true,
            downloadCapable = true,
        )

        override suspend fun resolve(url: HttpUrl, client: OkHttpClient) = block(url)
    }

    private fun analyzer(
        fast: FakeAdapter,
        full: FakeAdapter,
    ): LinkAnalyzer {
        val registry = AdapterRegistry(
            definitions = emptyList(),
            ytDlpAdapter = full,
            htmlAdapter = fast,
        )
        return LinkAnalyzer(registry, OkHttpClient())
    }

    @Test
    fun `fast playable result publishes immediately and full result enriches it`() = runBlocking {
        val fast = FakeAdapter("page") { Outcome.Success(info("page", video("fast", 720))) }
        val full = FakeAdapter("yt-dlp") {
            delay(120)
            Outcome.Success(info("yt-dlp", video("full", 1080), video("fast", 720)))
        }
        val updates = mutableListOf<MediaInfo>()
        val result = analyzer(fast, full).let { FastMediaResolver(it) }
            .resolve(page) { updates += it }

        assertTrue(result is Outcome.Success)
        assertEquals(listOf("page", "yt-dlp"), updates.map { it.platformId })
        assertEquals("yt-dlp", (result as Outcome.Success).value.platformId)
    }

    @Test
    fun `image-only fast pass waits for the full video result`() = runBlocking {
        val fast = FakeAdapter("page") { Outcome.Success(info("page", image("poster"))) }
        val full = FakeAdapter("yt-dlp") {
            delay(50)
            Outcome.Success(info("yt-dlp", video("real", 1080)))
        }
        val updates = mutableListOf<MediaInfo>()
        val result = analyzer(fast, full).let { FastMediaResolver(it) }
            .resolve(page) { updates += it }

        assertTrue(result is Outcome.Success)
        assertEquals(listOf("yt-dlp"), updates.map { it.platformId })
        assertEquals("video/mp4", (result as Outcome.Success).value.formats.single().mimeType)
    }

    @Test
    fun `sniffer runs in parallel when both extractors produce no media`() = runBlocking {
        val fast = FakeAdapter("page") { Outcome.Failure(AppError.Engine("no html media")) }
        val full = FakeAdapter("yt-dlp") {
            delay(80)
            Outcome.Failure(AppError.Engine("no formats"))
        }
        val sniffed = info("browser", video("sniffed", 720))
        val updates = mutableListOf<MediaInfo>()
        val result = FastMediaResolver(analyzer(fast, full), sniff = {
            delay(10)
            sniffed
        }).resolve(page) { updates += it }

        assertTrue(result is Outcome.Success)
        assertEquals("browser", (result as Outcome.Success).value.platformId)
        assertEquals(listOf("browser"), updates.map { it.platformId })
    }


    @Test
    fun `image-only fast result is kept when the engine fails`() = runBlocking {
        val fast = FakeAdapter("page") { Outcome.Success(info("page", image("poster"))) }
        val full = FakeAdapter("yt-dlp") { Outcome.Failure(AppError.Engine("engine unavailable")) }
        val result = FastMediaResolver(analyzer(fast, full)).resolve(page)

        assertTrue(result is Outcome.Success)
        assertEquals("page", (result as Outcome.Success).value.platformId)
        assertEquals("image/jpeg", result.value.formats.single().mimeType)
    }

    @Test
    fun `login HTTP failure is preserved instead of a generic engine error`() = runBlocking {
        val fast = FakeAdapter("page") { Outcome.Failure(AppError.Http(401)) }
        val full = FakeAdapter("yt-dlp") { Outcome.Failure(AppError.Engine("no formats")) }
        val result = FastMediaResolver(analyzer(fast, full)).resolve(page)

        assertTrue(result is Outcome.Failure)
        assertEquals(AppError.Http(401), (result as Outcome.Failure).error)
    }
}
