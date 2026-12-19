package com.karrar.downloadmanager

import com.karrar.downloadmanager.core.model.FormatClassifier
import com.karrar.downloadmanager.core.model.MediaFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FormatClassifierInvariantsTest {

    private fun format(
        id: String,
        mime: String = "video/mp4",
        width: Int? = null,
        height: Int? = null,
        container: String? = "mp4",
        hasVideo: Boolean = mime.startsWith("video/"),
        hasAudio: Boolean = false,
        directUrl: String = "https://cdn.example.com/$id",
        itemKey: String? = null,
    ) = MediaFormat(
        id = id,
        label = id,
        mimeType = mime,
        width = width,
        height = height,
        contentLength = null,
        directUrl = directUrl,
        audioOnly = mime.startsWith("audio/"),
        bitrateKbps = null,
        container = container,
        hasVideo = hasVideo,
        hasAudio = hasAudio,
        itemKey = itemKey,
    )

    @Test
    fun group_dropsPseudoMediaAndKeepsRealMedia() {
        val grouped = FormatClassifier.group(
            listOf(
                format(id = "html", container = "html"),
                format(id = "sb0", container = "mhtml"),
                format(id = "v1", width = 1920, height = 1080),
                format(id = "a1", mime = "audio/mp4", container = "m4a", hasAudio = true),
            )
        )
        assertEquals(1, grouped.videos.size)
        assertEquals(1, grouped.audios.size)
        assertEquals(0, grouped.others.size)
    }

    @Test
    fun group_streamContainersGoToOthers() {
        val grouped = FormatClassifier.group(
            listOf(format(id = "hls", container = "m3u8"))
        )
        assertTrue(grouped.videos.isEmpty())
        assertEquals(1, grouped.others.size)
    }

    @Test
    fun group_dedupesSameResolutionAndPrefersRowWithAudio() {
        val grouped = FormatClassifier.group(
            listOf(
                format(id = "v-silent", width = 1920, height = 1080, hasAudio = false),
                format(id = "v-sound", width = 1920, height = 1080, hasAudio = true),
            )
        )
        assertEquals(1, grouped.videos.size)
        assertTrue(grouped.videos.first().hasAudio)
    }

    @Test
    fun qualityHeight_usesShortSideSoPortraitIsNotInflated() {
        val portrait = format(id = "p", width = 1080, height = 1920)
        assertEquals(1080, FormatClassifier.qualityHeight(portrait))
    }

    @Test
    fun group_prefersDirectProgressiveOverHigherResVideoOnly() {
        val grouped = FormatClassifier.group(
            listOf(
                format(id = "1080-video-only", width = 1920, height = 1080, hasAudio = false),
                format(id = "720-progressive", width = 1280, height = 720, hasAudio = true, hasVideo = true),
            )
        )
        assertEquals("720-progressive", grouped.videos.first().id)
    }

    @Test
    fun group_doesNotTreatVideoOnlyAsProgressive() {
        val grouped = FormatClassifier.group(
            listOf(
                format(id = "1080-video-only", width = 1920, height = 1080, hasAudio = false, hasVideo = true),
                format(id = "audio", mime = "audio/mp4", container = "m4a", hasAudio = true, hasVideo = false),
            )
        )
        // video-only should still be listed (not dropped), but it must not be promoted as progressive-best
        assertEquals("1080-video-only", grouped.videos.first().id)
        assertEquals(1, grouped.audios.size)
    }
}
