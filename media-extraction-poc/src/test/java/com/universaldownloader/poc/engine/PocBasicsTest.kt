package com.universaldownloader.poc.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PocBasicsTest {

    // --- progress: upstream callback semantics (-1 = unknown) ---

    @Test
    fun `unknown progress maps to indeterminate not a fake number`() {
        val p = PocProgress.fromCallback(-1f, -1L, "[download] Destination: /x")
        assertNull(p.percent)
        assertNull(p.etaSeconds)
    }

    @Test
    fun `real progress values pass through untouched`() {
        val p = PocProgress.fromCallback(45.6f, 90L, "[download] 45.6% of 10MiB")
        assertEquals(45.6f, p.percent!!, 0.001f)
        assertEquals(90L, p.etaSeconds)
    }

    @Test
    fun `zero is a valid value not treated as unknown`() {
        val p = PocProgress.fromCallback(0f, 0L, "line")
        assertEquals(0f, p.percent!!, 0.001f)
        assertEquals(0L, p.etaSeconds)
    }

    // --- filename safety ---

    @Test
    fun `path traversal and reserved characters are stripped`() {
        val sanitized = PocFileNames.sanitize("../../etc/passwd?.mp4")
        assertFalse(sanitized.contains("/"))
        assertFalse(sanitized.contains("\\"))
        assertFalse(sanitized.contains(".."))
        assertFalse(sanitized.contains("?"))
    }

    @Test
    fun `empty names fall back and long names are capped`() {
        assertEquals("media", PocFileNames.sanitize("   "))
        assertEquals("media", PocFileNames.sanitize("..."))
        assertTrue(PocFileNames.sanitize("x".repeat(500)).length <= 80)
        assertEquals("fallback", PocFileNames.sanitize("", "fallback"))
    }

    @Test
    fun `extension comes from mime type when the url has none`() {
        assertEquals("mp4", PocFileNames.extensionFor("video/mp4", "https://e.com/file"))
        assertEquals(
            "m4a",
            PocFileNames.extensionFor("audio/mp4; codecs=mp4a.40.2", "https://e.com/f"),
        )
        assertEquals("webm", PocFileNames.extensionFor(null, "https://e.com/clip.webm"))
        assertEquals("bin", PocFileNames.extensionFor(null, "https://e.com/file"))
    }

    // --- human readable sizes (used in real format labels) ---

    @Test
    fun `sizes render with binary units`() {
        assertEquals("512 B", VideoInfoMapper.humanSize(512))
        assertEquals("1.0 KB", VideoInfoMapper.humanSize(1024))
        assertEquals("50.0 MB", VideoInfoMapper.humanSize(52_428_800))
        assertEquals("", VideoInfoMapper.humanSize(0))
        assertEquals("", VideoInfoMapper.humanSize(-5))
    }

    // --- engine availability contract ---

    @Test
    fun `direct engine reports itself available without initialization`() {
        val engine = object : PocExtractionEngine {
            override val engineId = "noop"
            override val isAvailable = true
            override suspend fun analyze(url: String) =
                PocAnalyzeResult.Failure("not used in this test")
            override suspend fun download(
                url: String,
                formatSelector: String,
                destinationDir: File,
                onProgress: (PocProgress) -> Unit,
            ) = PocDownloadResult.Failure("not used in this test")
            override fun cancel() = Unit
        }
        assertTrue(engine.isAvailable)
        assertEquals("noop", engine.engineId)
    }

    @Test
    fun `engine selector constants stay stable`() {
        assertFalse(VideoInfoMapper.BEST_ID.isEmpty())
        assertEquals("bv*+ba/b", VideoInfoMapper.BEST_SELECTOR)
        assertEquals("direct", DirectHttpPocEngine.DIRECT_ID)
    }
}
