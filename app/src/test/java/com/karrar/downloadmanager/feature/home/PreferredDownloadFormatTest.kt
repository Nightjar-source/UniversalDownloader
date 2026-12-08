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
    fun `no formats means no automatic choice`() {
        assertNull(preferredDownloadFormat(info(emptyList())))
    }
}
