package com.universaldownloader

import com.universaldownloader.core.download.LinkAnalyzer
import com.universaldownloader.core.model.AppError
import com.universaldownloader.core.model.MediaFormat
import com.universaldownloader.core.model.MediaInfo
import com.universaldownloader.core.model.Outcome
import com.universaldownloader.core.model.PlatformCapabilities
import com.universaldownloader.core.model.SupportStatus
import com.universaldownloader.platform.adapters.AdapterRegistry
import com.universaldownloader.platform.adapters.DirectMediaAdapter
import com.universaldownloader.platform.adapters.PlatformAdapter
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
        )
        return LinkAnalyzer(registry, client)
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
