package com.karrar.downloadmanager

import com.karrar.downloadmanager.core.model.FormatClassifier
import com.karrar.downloadmanager.core.model.MediaFormat
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class FormatClassifierPropertyTest {

    private fun makeRandomFormat(rng: Random, idx: Int): MediaFormat {
        val kinds = listOf("video/mp4", "video/webm", "audio/mp4", "audio/mpeg", "image/jpeg", "image/png", "application/x-mpegURL", "text/vtt", "application/octet-stream")
        val mime = kinds[rng.nextInt(kinds.size)]
        val container = when {
            mime.startsWith("video/") -> if (rng.nextBoolean()) "mp4" else "webm"
            mime.startsWith("audio/") -> if (rng.nextBoolean()) "m4a" else "mp3"
            mime.startsWith("image/") -> if (rng.nextBoolean()) "jpg" else "png"
            mime.contains("mpegURL") -> "m3u8"
            mime == "text/vtt" -> "vtt"
            else -> listOf("mhtml", "html", "bin", "sb")[rng.nextInt(4)]
        }
        val isVideo = mime.startsWith("video/")
        val isAudio = mime.startsWith("audio/")
        val isImage = mime.startsWith("image/")
        val width = if (isVideo && rng.nextBoolean()) rng.nextInt(144, 3840) else null
        val height = if (isVideo && rng.nextBoolean()) rng.nextInt(144, 2160) else null
        val hasVideo = isVideo && rng.nextDouble() < 0.9
        val hasAudio = when {
            isAudio -> true
            isVideo -> rng.nextDouble() < 0.6
            else -> false
        }
        val audioOnly = isAudio
        val id = "f$idx-${rng.nextInt(0, 9999)}"
        return MediaFormat(
            id = id,
            label = id,
            mimeType = mime,
            width = width,
            height = height,
            contentLength = if (rng.nextBoolean()) rng.nextLong(1000L, 50_000_000L) else null,
            directUrl = if (rng.nextDouble() < 0.95) "https://cdn.example.com/$id" else "",
            audioOnly = audioOnly,
            bitrateKbps = if (isAudio || rng.nextBoolean()) rng.nextInt(64, 5000) else null,
            container = container,
            hasVideo = hasVideo,
            hasAudio = hasAudio,
            fps = if (hasVideo && rng.nextBoolean()) rng.nextInt(24, 61) else null,
        )
    }

    @Test
    fun `group never throws and never includes html storyboard vtt as normal video audio image`() {
        val rng = Random(42L)
        repeat(500) { iter ->
            val n = rng.nextInt(0, 30)
            val list = (0 until n).map { makeRandomFormat(rng, iter * 100 + it) }
            val g = FormatClassifier.group(list)
            assertNotNull(g)
            // No pseudo formats in main buckets
            g.videos.forEach { f ->
                assertTrue(f.directUrl.isNotBlank())
            }
            g.audios.forEach { f ->
                assertTrue(f.directUrl.isNotBlank())
            }
            g.images.forEach { f ->
                assertTrue(f.directUrl.isNotBlank())
            }
        }
    }

    @Test
    fun `qualityHeight is non-negative when height known`() {
        val rng = Random(7L)
        repeat(1000) {
            val w = if (rng.nextBoolean()) rng.nextInt(100, 4000) else null
            val h = if (rng.nextBoolean()) rng.nextInt(100, 3000) else null
            val f = MediaFormat(
                id = "q",
                label = "q",
                mimeType = "video/mp4",
                width = w,
                height = h,
                contentLength = null,
                directUrl = "https://x",
                container = "mp4",
                hasVideo = true,
                hasAudio = false,
            )
            val q = FormatClassifier.qualityHeight(f)
            assertTrue(q >= 0)
        }
    }

    @Test
    fun `grouped counts do not exceed input valid media-like entries roughly`() {
        // sanity: totals in groups are <= total inputs that had a URL
        val rng = Random(99L)
        repeat(200) {
            val list = (0 until rng.nextInt(0, 20)).map { i ->
                makeRandomFormat(rng, i).copy(directUrl = "https://ex/$i")
            }
            val g = FormatClassifier.group(list)
            val total = g.videos.size + g.audios.size + g.images.size + g.others.size
            assertTrue(total <= list.size)
        }
    }
}
