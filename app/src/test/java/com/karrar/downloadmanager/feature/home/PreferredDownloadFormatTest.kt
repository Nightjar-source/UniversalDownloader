package com.karrar.downloadmanager.feature.home

import com.karrar.downloadmanager.core.model.MediaFormat
import com.karrar.downloadmanager.core.model.MediaInfo
import com.karrar.downloadmanager.core.model.SupportStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PreferredDownloadFormatTest {
    private fun format(id: String, mimeType: String): MediaFormat = MediaFormat(
        id = id,
        label = id,
        mimeType = mimeType,
        directUrl = "https://example.com/$id",
        hasVideo = mimeType.startsWith("video/"),
        hasAudio = mimeType.startsWith("audio/"),
    )

    private fun info(formats: List<MediaFormat>): MediaInfo = MediaInfo(
        platformId = "test",
        title = "test",
        sourceUrl = "https://example.com",
        formats = formats,
        status = SupportStatus.VERIFIED,
    )

    @Test
    fun `image-only shared posts choose image`() {
        val image = format("image", "image/webp")
        assertEquals(image, preferredDownloadFormat(info(listOf(image))))
    }

    @Test
    fun `audio-only shared posts choose audio`() {
        val audio = format("audio", "audio/mpeg")
        assertEquals(audio, preferredDownloadFormat(info(listOf(audio))))
    }

    @Test
    fun `video is preferred over audio and image`() {
        val video = format("video", "video/mp4")
        val audio = format("audio", "audio/mpeg")
        val image = format("image", "image/jpeg")
        assertEquals(video, preferredDownloadFormat(info(listOf(image, audio, video))))
    }

    @Test
    fun `mixed image video and audio posts keep every distinct item`() {
        val video = format("video", "video/mp4").copy(itemKey = "video-1", container = "mp4")
        val videoLowerQuality = format("video-low", "video/mp4").copy(
            itemKey = "video-1",
            container = "mp4",
            height = 480,
        )
        val videoBestQuality = video.copy(height = 1080)
        val image1 = format("image-1", "image/jpeg")
        val image2 = format("image-2", "image/webp")
        val audio = format("audio", "audio/mpeg")

        val selected = preferredDownloadFormats(
            info(listOf(image1, videoLowerQuality, image2, audio, videoBestQuality)),
        )

        assertEquals(listOf(videoBestQuality, audio, image1, image2), selected)
    }

    @Test
    fun `multiple videos are not collapsed by shared resolution and container`() {
        val first = format("first", "video/mp4").copy(itemKey = "1", container = "mp4", height = 1080)
        val second = format("second", "video/mp4").copy(itemKey = "2", container = "mp4", height = 1080)
        assertEquals(listOf(first, second), preferredDownloadFormats(info(listOf(first, second))))
    }

    @Test
    fun `no formats means no automatic choice`() {
        assertNull(preferredDownloadFormat(info(emptyList())))
        assertEquals(emptyList<MediaFormat>(), preferredDownloadFormats(info(emptyList())))
    }
}
