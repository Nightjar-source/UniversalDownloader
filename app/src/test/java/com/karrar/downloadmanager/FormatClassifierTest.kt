package com.karrar.downloadmanager

import com.karrar.downloadmanager.core.model.FormatClassifier
import com.karrar.downloadmanager.core.model.MediaFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FormatClassifierTest {

    private fun format(
        id: String,
        mime: String = "video/mp4",
        width: Int? = null,
        height: Int? = null,
        container: String? = "mp4",
        hasVideo: Boolean = mime.startsWith("video/"),
        hasAudio: Boolean = false,
        size: Long? = null,
        bitrate: Int? = null,
        audioOnly: Boolean = false,
    ) = MediaFormat(
        id = id,
        label = id,
        mimeType = mime,
        width = width,
        height = height,
        contentLength = size,
        directUrl = "https://example.com/$id",
        audioOnly = audioOnly,
        bitrateKbps = bitrate,
        container = container,
        hasVideo = hasVideo,
        hasAudio = hasAudio,
    )

    @Test
    fun `html and storyboard pseudo formats never reach the picker`() {
        val grouped = FormatClassifier.group(
            listOf(
                format("18", height = 360, hasAudio = true),
                format("sb0", mime = "application/octet-stream", container = "mhtml", hasVideo = false),
                format("233", mime = "application/octet-stream", container = "html", hasVideo = false),
                format("sub", mime = "text/vtt", container = "vtt", hasVideo = false),
            )
        )
        assertEquals(listOf("18"), grouped.videos.map { it.id })
        assertEquals(0, grouped.audios.size)
        assertEquals(0, grouped.images.size)
        assertTrue(grouped.others.isEmpty())
    }

    @Test
    fun `videos are ranked by resolution and combined audio wins a tie`() {
        val grouped = FormatClassifier.group(
            listOf(
                format("360p-video", height = 360, hasAudio = false),
                format("1080p-video", height = 1080, hasAudio = false),
                format("720p-merged", height = 720, hasAudio = true),
            )
        )
        // A direct progressive (video+audio) file is preferred because it plays/downloads
        // without merge; among the rest, higher resolution wins.
        assertEquals(listOf("720p-merged", "1080p-video", "360p-video"), grouped.videos.map { it.id })
    }

    @Test
    fun `same resolution and container keep the merged variant`() {
        val grouped = FormatClassifier.group(
            listOf(
                format("video-only", height = 720, hasAudio = false, bitrate = 4000),
                format("merged", height = 720, hasAudio = true, bitrate = 1500),
            )
        )
        assertEquals(1, grouped.videos.size)
        assertEquals("merged", grouped.videos.first().id)
    }

    @Test
    fun `audio and images are separated and sorted`() {
        val grouped = FormatClassifier.group(
            listOf(
                format("a-low", mime = "audio/mp4", container = "m4a", hasVideo = false, hasAudio = true, bitrate = 64),
                format("a-high", mime = "audio/mp4", container = "m4a", hasVideo = false, hasAudio = true, bitrate = 128),
                format("img", mime = "image/jpeg", container = "jpg", hasVideo = false, size = 2048),
            )
        )
        assertEquals(1, grouped.audios.size)
        assertEquals("a-high", grouped.audios.first().id)
        assertEquals(1, grouped.images.size)
        assertEquals("img", grouped.images.first().id)
        assertFalse(grouped.isEmpty)
    }

    @Test
    fun `portrait video is named by the short side, never the long edge`() {
        val portrait = format("portrait-1080", width = 1080, height = 1350, hasAudio = true)
        assertEquals(1080, FormatClassifier.qualityHeight(portrait))
        val landscape = format("landscape-1080", width = 1920, height = 1080, hasAudio = true)
        assertEquals(1080, FormatClassifier.qualityHeight(landscape))
        // A 1350-long portrait clip must not outrank a real 1440p frame.
        val taller = format("2k", width = 2560, height = 1440, hasAudio = true)
        val ranked = FormatClassifier.group(listOf(portrait, landscape, taller)).videos
        assertEquals("2k", ranked.first().id)
    }

    @Test
    fun `technical streams stay behind the other formats list`() {
        val grouped = FormatClassifier.group(
            listOf(
                format("hls", mime = "application/x-mpegURL", container = "m3u8", hasVideo = true),
            )
        )
        assertTrue(grouped.videos.isEmpty())
        assertEquals(1, grouped.others.size)
    }
}
