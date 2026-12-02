package com.universaldownloader.poc.engine

import com.fasterxml.jackson.databind.ObjectMapper
import com.yausername.youtubedl_android.mapper.VideoInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Exercises the REAL parse → map pipeline: Jackson (same version the engine
 * ships: 2.11.1, verified from the published POM) parses a yt-dlp shaped
 * `--dump-json` payload into the upstream [VideoInfo] model, then the PoC
 * mapper produces UI models. No network, no mocks of the data itself — the
 * JSON below mirrors yt-dlp's documented output schema.
 */
class VideoInfoMapperTest {

    private val json = """
        {
          "id": "abc123",
          "title": "Sample Video",
          "duration": 125,
          "thumbnail": "https://cdn.example.com/thumb.jpg",
          "uploader": "Example Uploader",
          "extractor_key": "ExampleSite",
          "webpage_url": "https://example.com/watch?v=abc123",
          "formats": [
            {
              "format_id": "sb0",
              "ext": "mhtml",
              "vcodec": "none",
              "acodec": "none"
            },
            {
              "format_id": "18",
              "ext": "mp4",
              "width": 640,
              "height": 360,
              "fps": 30,
              "vcodec": "avc1.42001E",
              "acodec": "mp4a.40.2",
              "filesize": 10485760,
              "tbr": 500,
              "url": "https://cdn.example.com/format18.mp4"
            },
            {
              "format_id": "137",
              "ext": "mp4",
              "width": 1920,
              "height": 1080,
              "fps": 30,
              "vcodec": "avc1.640028",
              "acodec": "none",
              "filesize_approx": 52428800,
              "tbr": 4000
            },
            {
              "format_id": "140",
              "ext": "m4a",
              "width": 0,
              "height": 0,
              "vcodec": "none",
              "acodec": "mp4a.40.2",
              "abr": 128,
              "filesize": 2097152,
              "tbr": 128
            }
          ]
        }
    """.trimIndent()

    private fun parse(): VideoInfo =
        ObjectMapper().readValue(json, VideoInfo::class.java)

    @Test
    fun `maps real metadata fields`() {
        val info = VideoInfoMapper.toMediaInfo(parse(), fallbackUrl = "https://fallback.example")
        assertEquals("Sample Video", info.title)
        assertEquals(125, info.durationSeconds)
        assertEquals("https://cdn.example.com/thumb.jpg", info.thumbnailUrl)
        assertEquals("Example Uploader", info.uploader)
        assertEquals("ExampleSite", info.extractor)
        assertEquals("https://example.com/watch?v=abc123", info.webpageUrl)
    }

    @Test
    fun `storyboard filtered, best option first, video sorted by height, audio last`() {
        val info = VideoInfoMapper.toMediaInfo(parse(), fallbackUrl = "u")
        val ids = info.formats.map { it.id }
        assertFalse(ids.contains("sb0")) // mhtml storyboard is not media
        assertEquals(4, info.formats.size) // best + 18 + 137 + 140
        assertEquals(VideoInfoMapper.BEST_ID, ids.first())
        assertEquals(listOf("137", "18", "140"), ids.drop(1))
        assertEquals("bv*+ba/b", VideoInfoMapper.BEST_SELECTOR)
        assertTrue(info.formats.first().label.contains(VideoInfoMapper.BEST_SELECTOR))
    }

    @Test
    fun `format flags and labels reflect real fields`() {
        val formats = VideoInfoMapper.toMediaInfo(parse(), fallbackUrl = "u").formats
        val video1080 = formats.first { it.id == "137" }
        assertFalse(video1080.isAudioOnly)
        assertEquals(1080, video1080.height)
        assertEquals(52428800L, video1080.filesizeBytes) // from filesize_approx
        assertTrue(video1080.label.contains("1080p"))
        assertTrue(video1080.label.contains("30fps"))
        assertTrue(video1080.label.contains("mp4"))

        val combined = formats.first { it.id == "18" }
        assertFalse(combined.isAudioOnly)
        assertEquals(10485760L, combined.filesizeBytes) // from filesize

        val audio = formats.first { it.id == "140" }
        assertTrue(audio.isAudioOnly)
        assertTrue(audio.label.contains("audio"))
        assertTrue(audio.label.contains("128kbps"))
        assertTrue(audio.label.contains("m4a"))
    }

    @Test
    fun `missing optional fields degrade honestly instead of fabricating`() {
        val minimal = ObjectMapper().readValue(
            """{"id":"x","formats":[]}""",
            VideoInfo::class.java,
        )
        val info = VideoInfoMapper.toMediaInfo(minimal, fallbackUrl = "https://a.b/c")
        assertEquals("Untitled", info.title)
        assertEquals(0, info.durationSeconds)
        assertNull(info.thumbnailUrl)
        assertNull(info.uploader)
        assertEquals("https://a.b/c", info.webpageUrl)
        assertTrue(info.formats.isEmpty())
    }

    @Test
    fun `formats without a usable id or codecs are dropped`() {
        val withJunk = ObjectMapper().readValue(
            """
            {"id":"j","title":"t","formats":[
              {"ext":"mp4"},
              {"format_id":"img","ext":"png","vcodec":null,"acodec":null}
            ]}
            """.trimIndent(),
            VideoInfo::class.java,
        ).let { VideoInfoMapper.toMediaInfo(it, "u") }
        assertTrue(withJunk.formats.isEmpty())
        assertNotNull(withJunk)
    }

    @Test
    fun `direct file format with unknown codecs is kept as video`() {
        // Ground truth captured from yt-dlp 2026.10.26 --dump-json on a direct
        // public MP4 (2026-12-02): ext=mp4 with empty width/height/vcodec/
        // acodec. Regression for the emulator run that reported
        // "no downloadable formats" for such a link.
        val direct = ObjectMapper().readValue(
            """
            {"id":"d","title":"clip","duration":0,"formats":[
              {"format_id":"mp4","ext":"mp4",
               "url":"https://example.com/clip.mp4"}
            ]}
            """.trimIndent(),
            VideoInfo::class.java,
        ).let { VideoInfoMapper.toMediaInfo(it, "u") }
        assertEquals(2, direct.formats.size) // best + the mp4 format
        val video = direct.formats.first { it.id == "mp4" }
        assertFalse(video.isAudioOnly)
        assertEquals("mp4", video.ext)
        assertEquals(0, direct.durationSeconds) // unknown stays 0, never faked
        // Image/subtitle entries still excluded even with an id present.
        val junk = ObjectMapper().readValue(
            """
            {"id":"j","formats":[
              {"format_id":"png1","ext":"png"},
              {"format_id":"sb","ext":"mhtml"}
            ]}
            """.trimIndent(),
            VideoInfo::class.java,
        ).let { VideoInfoMapper.toMediaInfo(it, "u") }
        assertTrue(junk.formats.isEmpty())
    }
}
