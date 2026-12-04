package com.karrar.downloadmanager

import com.karrar.downloadmanager.core.download.LinkAnalyzer
import com.karrar.downloadmanager.core.model.AppError
import com.karrar.downloadmanager.core.model.MediaFormat
import com.karrar.downloadmanager.core.model.MediaInfo
import com.karrar.downloadmanager.core.model.Outcome
import com.karrar.downloadmanager.core.model.PlatformCapabilities
import com.karrar.downloadmanager.core.model.SupportStatus
import com.karrar.downloadmanager.platform.adapters.AdapterRegistry
import com.karrar.downloadmanager.platform.adapters.DirectMediaAdapter
import com.karrar.downloadmanager.platform.adapters.PlatformAdapter
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression tests for the shipped flow: the app used to hard-reject every
 * catalogue platform before the real engine could run. EXPERIMENTAL engine
 * results must reach the UI; DISABLED catalogue entries must still be rejected.
 */
class LinkAnalyzerTest {

    private val client = OkHttpClient()

    private fun mediaInfo(status: SupportStatus) = MediaInfo(
        platformId = "engine",
        title = "clip",
        sourceUrl = "https://www.youtube.com/watch?v=abc",
        formats = listOf(
            MediaFormat(
                id = "18",
                label = "360p",
                mimeType = "video/mp4",
                directUrl = "https://cdn.example.com/v.mp4",
            )
        ),
        status = status,
    )

    private class FakeEngine(
        private val status: SupportStatus,
        private val result: Outcome<MediaInfo>,
    ) : PlatformAdapter {
        override val platformId = "engine"
        override val displayName = "Engine"
        override val canonicalDomains = emptySet<String>()
        override val shortDomains = emptySet<String>()

        override fun canHandle(url: HttpUrl) = true

        override fun capabilities() = PlatformCapabilities(
            platformId = platformId,
            displayName = displayName,
            status = status,
            extractionCapable = true,
            downloadCapable = true,
        )

        override suspend fun resolve(url: HttpUrl, client: OkHttpClient) = result
    }

    private fun analyzerWith(status: SupportStatus): LinkAnalyzer {
        val engine = FakeEngine(status, Outcome.Success(mediaInfo(status)))
        val registry = AdapterRegistry(
            directAdapter = DirectMediaAdapter(),
            definitions = emptyList(),
            ytDlpAdapter = engine,
            htmlAdapter = null,
        )
        return LinkAnalyzer(registry, client)
    }

    private fun pageAdapter(): PlatformAdapter = object : PlatformAdapter {
        override val platformId = "page"
        override val displayName = "Page"
        override val canonicalDomains = emptySet<String>()
        override val shortDomains = emptySet<String>()
        override fun canHandle(url: HttpUrl) = true
        override fun capabilities() = PlatformCapabilities(
            platformId = platformId,
            displayName = displayName,
            status = SupportStatus.EXPERIMENTAL,
            extractionCapable = true,
            downloadCapable = true,
        )
        override suspend fun resolve(url: HttpUrl, client: OkHttpClient) =
            Outcome.Success(mediaInfo(SupportStatus.EXPERIMENTAL).copy(platformId = "page"))
    }

    private class ThrowingEngine(private val throwable: Throwable) : PlatformAdapter {
        override val platformId = "yt-dlp"
        override val displayName = "Engine"
        override val canonicalDomains = emptySet<String>()
        override val shortDomains = emptySet<String>()
        override fun canHandle(url: HttpUrl) = true
        override fun capabilities() = PlatformCapabilities(
            platformId = platformId,
            displayName = displayName,
            status = SupportStatus.EXPERIMENTAL,
            extractionCapable = true,
            downloadCapable = true,
        )
        override suspend fun resolve(url: HttpUrl, client: OkHttpClient): Outcome<MediaInfo> {
            throw throwable
        }
    }

    @Test
    fun `engine failure falls through to the page extractor`() = kotlinx.coroutines.runBlocking {
        val registry = AdapterRegistry(
            definitions = emptyList(),
            ytDlpAdapter = FakeEngine(
                SupportStatus.EXPERIMENTAL,
                Outcome.Failure(AppError.Engine("no formats")),
            ),
            htmlAdapter = pageAdapter(),
        )
        val result = LinkAnalyzer(registry, client)
            .analyze("https://www.youtube.com/watch?v=abc")
        assertTrue(result is Outcome.Success)
        assertEquals("page", (result as Outcome.Success).value.platformId)
    }

    @Test
    fun `engine failure is surfaced when no fallback exists`() = kotlinx.coroutines.runBlocking {
        val registry = AdapterRegistry(
            definitions = emptyList(),
            ytDlpAdapter = FakeEngine(
                SupportStatus.EXPERIMENTAL,
                Outcome.Failure(AppError.Engine("boom")),
            ),
            htmlAdapter = null,
        )
        val result = LinkAnalyzer(registry, client)
            .analyze("https://www.youtube.com/watch?v=abc")
        assertEquals(Outcome.Failure(AppError.Engine("boom")), result)
    }

    @Test
    fun `a native engine Error never escapes the analyzer`() = kotlinx.coroutines.runBlocking {
        val registry = AdapterRegistry(
            definitions = emptyList(),
            ytDlpAdapter = ThrowingEngine(UnsatisfiedLinkError("libpython3.so not found")),
            htmlAdapter = null,
        )
        val result = LinkAnalyzer(registry, client)
            .analyze("https://www.youtube.com/watch?v=abc")
        assertTrue(result is Outcome.Failure)
        val error = (result as Outcome.Failure).error
        assertTrue(error is AppError.Engine)
        assertTrue((error as AppError.Engine).reason.contains("libpython3.so"))
    }

    @Test
    fun `experimental engine result is not rejected before extraction`() = kotlinx.coroutines.runBlocking {
        val result = analyzerWith(SupportStatus.EXPERIMENTAL)
            .analyze("https://www.youtube.com/watch?v=abc")
        assertTrue(result is Outcome.Success)
        assertEquals(SupportStatus.EXPERIMENTAL, (result as Outcome.Success).value.status)
    }

    @Test
    fun `disabled adapter is rejected without extraction`() = kotlinx.coroutines.runBlocking {
        val result = analyzerWith(SupportStatus.DISABLED)
            .analyze("https://www.youtube.com/watch?v=abc")
        assertEquals(Outcome.Failure(AppError.PlatformUnavailable), result)
    }

    @Test
    fun `unavailable adapter is rejected without extraction`() = kotlinx.coroutines.runBlocking {
        val result = analyzerWith(SupportStatus.UNAVAILABLE)
            .analyze("https://www.youtube.com/watch?v=abc")
        assertEquals(Outcome.Failure(AppError.PlatformUnavailable), result)
    }
}
