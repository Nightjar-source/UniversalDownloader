package com.universaldownloader.poc.engine

import com.fasterxml.jackson.databind.ObjectMapper
import com.yausername.youtubedl_android.mapper.VideoInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Random

/**
 * Property-style regression tests for the invariants behind bugs previously
 * found by CI and by the emulator run. Deterministic seed — no flakiness, no
 * network, no mocks pretending to be an extraction engine.
 *
 * Deliberately NOT claiming "every bug ever fixed is formally proven":
 * these are bounded randomized checks of pure functions, not proofs.
 */
class PocPropertyRegressionTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val random = Random(20261202L)
    private val mapper = ObjectMapper()

    /** Regression: filename sanitizer must never reintroduce traversal. */
    @Test
    fun sanitize_neverReturnsTraversalOrAbsoluteName() {
        val alphabet = "abcXYZ0123 .-/\\..:|?*\"<>"
        repeat(400) {
            val raw = buildString {
                repeat(1 + random.nextInt(40)) { append(alphabet[random.nextInt(alphabet.length)]) }
            }
            val safe = PocFileNames.sanitize(raw)
            assertTrue("blank result", safe.isNotBlank())
            assertFalse("slash in $safe", safe.contains('/'))
            assertFalse("backslash in $safe", safe.contains('\\'))
            assertFalse("traversal in $safe", safe.contains(".."))
            assertFalse("absolute", File(safe).isAbsolute)
            assertTrue("too long: ${safe.length}", safe.length <= 80)
        }
    }

    /** Regression: video-first / audio-last ordering must always hold. */
    @Test
    fun sortFormats_alwaysPutsVideoBeforeAudioAndDescendingHeight() {
        repeat(300) {
            val items = List(1 + random.nextInt(20)) { i ->
                PocFormat(
                    id = "f$i",
                    label = "f$i",
                    ext = null,
                    width = 0,
                    height = random.nextInt(5) * 360,
                    fps = 0,
                    vcodec = null,
                    acodec = null,
                    filesizeBytes = 0,
                    tbrKbps = 0,
                    isAudioOnly = random.nextBoolean(),
                    directUrl = null,
                )
            }
            val sorted = VideoInfoMapper.sortFormats(items)
            assertEquals(items.size, sorted.size)
            val firstAudio = sorted.indexOfFirst { it.isAudioOnly }
            if (firstAudio >= 0) {
                assertTrue(
                    "audio before video",
                    sorted.drop(firstAudio).all { it.isAudioOnly },
                )
            }
            val videoHeights = sorted.takeWhile { !it.isAudioOnly }.map { it.height }
            assertEquals(
                "heights not descending",
                videoHeights.sortedDescending(),
                videoHeights,
            )
        }
    }

    /** Regression: generic direct-file formats (empty codec fields) are kept. */
    @Test
    fun directFileFormats_classifiedByContainerExtension() {
        val videoExts = listOf("mp4", "webm", "mkv", "mov", "m4v")
        val imageExts = listOf("png", "jpg", "webp", "mhtml", "vtt")
        repeat(200) {
            val ext = if (random.nextBoolean()) {
                videoExts[random.nextInt(videoExts.size)]
            } else {
                imageExts[random.nextInt(imageExts.size)]
            }
            val info: VideoInfo = mapper.readValue(
                """
                {"id":"x","formats":[{"format_id":"f","ext":"$ext",
                  "url":"https://example.com/f.$ext"}]}
                """.trimIndent(),
                VideoInfo::class.java,
            )
            val formats = VideoInfoMapper.toMediaInfo(info, "u").formats
            if (ext in videoExts) {
                assertNotNull("video format dropped for $ext", formats.firstOrNull { it.id == "f" })
                assertFalse("video misclassified as audio", formats.first { it.id == "f" }.isAudioOnly)
            } else {
                assertTrue("non-media accepted: $ext", formats.isEmpty())
            }
        }
    }

    /** Regression: output parser never accepts .part, empty, or out-of-dir files. */
    @Test
    fun outputParser_onlyAcceptsRealNonPartFilesInsideDestination() {
        val inside = temp.newFolder("in")
        val outside = temp.newFolder("out")
        val valid = File(inside, "clip.mp4").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val part = File(inside, "clip.part").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val empty = File(inside, "empty.mp4").apply { writeBytes(byteArrayOf()) }
        val evil = File(outside, "evil.mp4").apply { writeBytes(byteArrayOf(1, 2, 3)) }

        repeat(200) {
            val lines = mutableListOf(
                "[download] Destination: ${evil.absolutePath}",
                "[download] ${part.absolutePath} has already been downloaded",
                empty.absolutePath,
                valid.absolutePath,
            )
            java.util.Collections.shuffle(lines, random)
            val stdout = lines.joinToString("\n")
            val result = YtDlpOutputParser.extractOutputPath(stdout, inside)
            assertNotNull("valid file rejected", result)
            assertEquals(valid.canonicalPath, result!!.canonicalPath)
        }
        assertNull(
            "outside file accepted",
            YtDlpOutputParser.extractOutputPath(evil.absolutePath, inside),
        )
        assertNull(
            "part file accepted",
            YtDlpOutputParser.extractOutputPath(part.absolutePath, inside),
        )
    }
}
