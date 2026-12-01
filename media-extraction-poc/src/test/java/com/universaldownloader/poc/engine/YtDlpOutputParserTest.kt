package com.universaldownloader.poc.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Real filesystem + real yt-dlp stdout shapes. Every case writes an actual
 * file and asserts the parser picks (or refuses) the right path.
 */
class YtDlpOutputParserTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `parses after_move filepath line`() {
        val dest = tmp.newFolder("out")
        val target = File(dest, "Video [abc123].mp4").apply { writeText("x") }
        val stdout = """
            [download] 100% of 10.00MiB in 00:01
            ${target.absolutePath}
        """.trimIndent()
        assertEquals(target.canonicalFile, YtDlpOutputParser.extractOutputPath(stdout, dest))
    }

    @Test
    fun `parses merger output path`() {
        val dest = tmp.newFolder("out")
        val target = File(dest, "Merged.mp4").apply { writeText("x") }
        val stdout = """[Merger] Merging formats into "${target.absolutePath}""""
        assertEquals(target.canonicalFile, YtDlpOutputParser.extractOutputPath(stdout, dest))
    }

    @Test
    fun `parses already downloaded line`() {
        val dest = tmp.newFolder("out")
        val target = File(dest, "Old.mp4").apply { writeText("x") }
        val stdout = "[download] ${target.absolutePath} has already been downloaded"
        assertEquals(target.canonicalFile, YtDlpOutputParser.extractOutputPath(stdout, dest))
    }

    @Test
    fun `ignores part temp files even when reported first`() {
        val dest = tmp.newFolder("out")
        val part = File(dest, "Video.mp4.part").apply { writeText("partial") }
        val target = File(dest, "Video.mp4").apply { writeText("final") }
        val stdout = """
            [download] Destination: ${part.absolutePath}
            ${target.absolutePath}
        """.trimIndent()
        val result = YtDlpOutputParser.extractOutputPath(stdout, dest)
        assertEquals(target.canonicalFile, result)
    }

    @Test
    fun `refuses paths outside the destination directory`() {
        val dest = tmp.newFolder("out")
        val outside = File(tmp.newFolder("elsewhere"), "evil.mp4").apply { writeText("x") }
        val stdout = outside.absolutePath
        assertNull(YtDlpOutputParser.extractOutputPath(stdout, dest))
    }

    @Test
    fun `refuses empty and missing files`() {
        val dest = tmp.newFolder("out")
        val empty = File(dest, "Empty.mp4").apply { createNewFile() }
        val stdout = empty.absolutePath
        assertNull(YtDlpOutputParser.extractOutputPath(stdout, dest))
        assertNull(YtDlpOutputParser.extractOutputPath("/no/such/file.mp4", dest))
    }

    @Test
    fun `returns null when nothing trustworthy is reported`() {
        val dest = tmp.newFolder("out")
        val stdout = """
            [youtube] abc123: Downloading webpage
            WARNING: unable to obtain file audio codec with ffprobe
            ERROR: unable to download video data
        """.trimIndent()
        assertNull(YtDlpOutputParser.extractOutputPath(stdout, dest))
        assertNotNull(dest)
    }

    @Test
    fun `last reported path wins`() {
        val dest = tmp.newFolder("out")
        val first = File(dest, "First.mp4").apply { writeText("1") }
        val second = File(dest, "Second.mp4").apply { writeText("2") }
        val stdout = """
            ${first.absolutePath}
            ${second.absolutePath}
        """.trimIndent()
        assertEquals(second.canonicalFile, YtDlpOutputParser.extractOutputPath(stdout, dest))
        assertTrue(first.exists())
    }
}
