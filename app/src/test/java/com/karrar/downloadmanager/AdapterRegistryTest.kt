package com.karrar.downloadmanager

import com.karrar.downloadmanager.core.model.SupportStatus
import com.karrar.downloadmanager.platform.adapters.AdapterRegistry
import com.karrar.downloadmanager.platform.adapters.PlatformCatalog
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdapterRegistryTest {

    private val registry = AdapterRegistry()

    @Test
    fun `selects direct media adapter for video extension`() {
        val adapter = registry.select("https://cdn.example.com/clip.mp4".toHttpUrl())
        assertEquals("direct", adapter.platformId)
        assertTrue(adapter.canHandle("https://cdn.example.com/clip.mp4".toHttpUrl()))
    }

    @Test
    fun `does not claim direct media for html page`() {
        assertFalse(registry.directAdapter.canHandle("https://example.com/watch?v=1".toHttpUrl()))
    }

    @Test
    fun `recognises catalog domains without claiming support`() {
        val adapter = registry.select("https://www.youtube.com/watch?v=abc".toHttpUrl())
        assertEquals("youtube", adapter.platformId)
        assertEquals(SupportStatus.DISABLED, adapter.capabilities().status)
        assertFalse(adapter.capabilities().supportsDirectDownload)
    }

    @Test
    fun `recognises short domains`() {
        assertEquals("youtube", registry.select("https://youtu.be/abc".toHttpUrl()).platformId)
        assertEquals("x", registry.select("https://t.co/abc".toHttpUrl()).platformId)
    }

    @Test
    fun `unknown host falls back to direct adapter`() {
        assertEquals("direct", registry.select("https://unknown.example/a.bin".toHttpUrl()).platformId)
    }

    @Test
    fun `no platform is falsely verified`() {
        PlatformCatalog.definitions.forEach {
            assert(it.status != SupportStatus.VERIFIED) { "${it.id} must not claim VERIFIED without evidence" }
        }
    }

    @Test
    fun `catalog covers all documented platforms`() {
        assertTrue(PlatformCatalog.definitions.size >= 38)
    }

    @Test
    fun `candidates put the engine and page extractor before catalogue entries`() {
        val registry = AdapterRegistry(
            htmlAdapter = com.karrar.downloadmanager.platform.adapters.HtmlMediaAdapter(),
            ytDlpAdapter = object : com.karrar.downloadmanager.platform.adapters.PlatformAdapter {
                override val platformId = "yt-dlp"
                override val displayName = "engine"
                override val canonicalDomains = emptySet<String>()
                override val shortDomains = emptySet<String>()
                override fun canHandle(url: okhttp3.HttpUrl) = true
                override fun capabilities() = com.karrar.downloadmanager.core.model.PlatformCapabilities(
                    platformId = platformId,
                    displayName = displayName,
                    status = SupportStatus.EXPERIMENTAL,
                    extractionCapable = true,
                    downloadCapable = true,
                )
                override suspend fun resolve(
                    url: okhttp3.HttpUrl,
                    client: okhttp3.OkHttpClient,
                ) = com.karrar.downloadmanager.core.model.Outcome.Failure(
                    com.karrar.downloadmanager.core.model.AppError.Unknown
                )
            },
        )
        val ids = registry.candidates("https://www.youtube.com/watch?v=abc".toHttpUrl())
            .map { it.platformId }
        assertEquals(listOf("yt-dlp", "page", "youtube"), ids.take(3))
        // A direct media URL still resolves through the direct adapter first.
        assertEquals(
            "direct",
            registry.candidates("https://cdn.example.com/clip.mp4".toHttpUrl()).first().platformId,
        )
    }

    @Test
    fun `engine adapter takes precedence over catalogue matching`() {
        val engine = object : com.karrar.downloadmanager.platform.adapters.PlatformAdapter {
            override val platformId = "yt-dlp"
            override val displayName = "yt-dlp engine"
            override val canonicalDomains = emptySet<String>()
            override val shortDomains = emptySet<String>()
            override fun canHandle(url: okhttp3.HttpUrl) = url.isHttps
            override fun capabilities() = com.karrar.downloadmanager.core.model.PlatformCapabilities(
                platformId = platformId,
                displayName = displayName,
                status = SupportStatus.EXPERIMENTAL,
                extractionCapable = true,
                downloadCapable = true,
            )
            override suspend fun resolve(
                url: okhttp3.HttpUrl,
                client: okhttp3.OkHttpClient,
            ) = com.karrar.downloadmanager.core.model.Outcome.Failure(
                com.karrar.downloadmanager.core.model.AppError.Unknown
            )
        }
        val withEngine = AdapterRegistry(ytDlpAdapter = engine)
        assertEquals("yt-dlp", withEngine.select("https://www.youtube.com/watch?v=abc".toHttpUrl()).platformId)
        // Direct media URLs are still resolved by the direct adapter first.
        assertEquals("direct", withEngine.select("https://cdn.example.com/clip.mp4".toHttpUrl()).platformId)
        // The engine never claims VERIFIED.
        assertTrue(withEngine.capabilities().any { it.status == SupportStatus.EXPERIMENTAL })
    }
}
