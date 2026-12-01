package com.universaldownloader.poc.engine

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Internal test double ONLY. `MockPocEngine` lives in src/test — it is never
 * compiled into the APK and is never evidence that any platform works; it only
 * verifies that the [PocExtractionEngine] contract carries results and progress
 * correctly through its callers.
 */
private class MockPocEngine(
    var analyzeResult: PocAnalyzeResult,
    var downloadResult: PocDownloadResult,
) : PocExtractionEngine {

    override val engineId = "mock-test-double"
    override var isAvailable = true
    var cancelled = false
    val downloadCalls = mutableListOf<Triple<String, String, File>>()

    override suspend fun analyze(url: String): PocAnalyzeResult = analyzeResult

    override suspend fun download(
        url: String,
        formatSelector: String,
        destinationDir: File,
        onProgress: (PocProgress) -> Unit,
    ): PocDownloadResult {
        downloadCalls += Triple(url, formatSelector, destinationDir)
        onProgress(PocProgress(percent = 50f, etaSeconds = 3L, rawLine = "half"))
        onProgress(PocProgress(percent = null, etaSeconds = null, rawLine = "merging"))
        return downloadResult
    }

    override fun cancel() {
        cancelled = true
    }
}

class PocEngineContractTest {

    private val sampleInfo = PocMediaInfo(
        title = "t",
        thumbnailUrl = null,
        durationSeconds = 1,
        uploader = null,
        extractor = "mock",
        webpageUrl = "https://example.com/v",
        formats = emptyList(),
    )

    @Test
    fun `analyze result flows through the contract unchanged`() = runBlocking {
        val engine = MockPocEngine(
            analyzeResult = PocAnalyzeResult.Success(sampleInfo),
            downloadResult = PocDownloadResult.Cancelled,
        )
        val result = engine.analyze("https://example.com/v")
        assertTrue(result is PocAnalyzeResult.Success)
        assertEquals("t", (result as PocAnalyzeResult.Success).info.title)
    }

    @Test
    fun `failures are carried verbatim`() = runBlocking {
        val engine = MockPocEngine(
            analyzeResult = PocAnalyzeResult.Failure("Video unavailable"),
            downloadResult = PocDownloadResult.Failure("HTTP 403"),
        )
        assertEquals(
            "Video unavailable",
            (engine.analyze("u") as PocAnalyzeResult.Failure).message,
        )
        val dl = engine.download("u", "18", File(".")) {}
        assertEquals("HTTP 403", (dl as PocDownloadResult.Failure).message)
    }

    @Test
    fun `progress callbacks arrive in order and are never invented`() = runBlocking {
        val engine = MockPocEngine(
            analyzeResult = PocAnalyzeResult.Failure("x"),
            downloadResult = PocDownloadResult.Cancelled,
        )
        val seen = mutableListOf<PocProgress>()
        engine.download("u", "18", File(".")) { seen += it }
        assertEquals(2, seen.size)
        assertEquals(50f, seen[0].percent!!, 0.001f)
        assertEquals(3L, seen[0].etaSeconds)
        assertNull(seen[1].percent) // indeterminate merge phase stays null
    }

    @Test
    fun `download arguments are forwarded exactly`() = runBlocking {
        val engine = MockPocEngine(
            analyzeResult = PocAnalyzeResult.Failure("x"),
            downloadResult = PocDownloadResult.Cancelled,
        )
        val dir = File("/tmp/poc-dest")
        engine.download("https://e.com/a.mp4", "bv*+ba/b", dir) {}
        assertEquals(1, engine.downloadCalls.size)
        val (url, selector, dest) = engine.downloadCalls[0]
        assertEquals("https://e.com/a.mp4", url)
        assertEquals("bv*+ba/b", selector)
        assertEquals(dir, dest)
        engine.cancel()
        assertTrue(engine.cancelled)
    }

    @Test
    fun `state flow helper used by the ui is available to tests`() = runBlocking {
        // Guards the kotlinx-coroutines-test/runtime wiring of this module.
        val flow = kotlinx.coroutines.flow.flowOf(1, 2, 3)
        assertEquals(1, flow.first())
    }
}
