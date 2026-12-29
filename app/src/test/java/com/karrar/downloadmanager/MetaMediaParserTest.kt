package com.karrar.downloadmanager

import com.karrar.downloadmanager.platform.adapters.MetaMediaParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MetaMediaParserTest {

    @Test
    fun `instagram embed contextJSON exposes video url and dimensions`() {
        val html = """
            <html><head><title>Instagram</title></head>
            <body><script>
            requireLazy(["PolarisEmbedSimple"], function(m) {
              m.init([], [{"isRichEmbed":true,"contextJSON":"{\"context\":{\"type\":\"GraphVideo\",\"shortcode\":\"ABC123\",\"copyright_blocked\":false},\"gql_data\":{\"shortcode_media\":{\"__typename\":\"GraphVideo\",\"id\":\"1\",\"shortcode\":\"ABC123\",\"is_video\":true,\"display_url\":\"https:\/\/scontent.cdninstagram.com\/v\/t51.82787-15\/poster.jpg?stp=dst-jpg\",\"dimensions\":{\"height\":1280,\"width\":720},\"video_url\":\"https:\/\/instagram.fnjf5-2.fna.fbcdn.net\/o1\/v\/t2\/f2\/m86\/AQPvideo.mp4?_nc_cat=1&efg=abc\",\"owner\":{\"username\":\"nasajohnson\"},\"edge_media_to_caption\":{\"edges\":[{\"node\":{\"text\":\"Hello world\"}}]}}}"}]);
            });
            </script></body></html>
        """.trimIndent()

        val post = MetaMediaParser.parse(html)

        assertEquals(1, post.items.size)
        val item = post.items.single()
        assertTrue(item.isVideo)
        assertTrue(item.url.contains("AQPvideo.mp4"))
        assertEquals(720, item.width)
        assertEquals(1280, item.height)
        assertTrue(item.thumbnailUrl!!.contains("poster.jpg"))
        assertEquals("Hello world", post.title)
    }

    @Test
    fun `instagram embed contextJSON exposes sidecar items`() {
        val html = """
            <html><body><script>
            x({"contextJSON":"{\"gql_data\":{\"shortcode_media\":{\"__typename\":\"GraphSidecar\",\"is_video\":false,\"display_url\":\"https:\/\/scontent.cdninstagram.com\/v\/t51.82787-15\/cover.jpg\",\"dimensions\":{\"height\":1350,\"width\":1080},\"edge_sidecar_to_children\":{\"edges\":[{\"node\":{\"__typename\":\"GraphImage\",\"is_video\":false,\"display_url\":\"https:\/\/scontent.cdninstagram.com\/v\/t51.82787-15\/a.jpg\",\"dimensions\":{\"height\":1350,\"width\":1080}}},{\"node\":{\"__typename\":\"GraphVideo\",\"is_video\":true,\"display_url\":\"https:\/\/scontent.cdninstagram.com\/v\/t51.82787-15\/bposter.jpg\",\"video_url\":\"https:\/\/instagram.fnjf5-2.fna.fbcdn.net\/o1\/v\/t2\/f2\/m86\/b.mp4?_nc_cat=1\",\"dimensions\":{\"height\":1920,\"width\":1080}}}]},\"owner\":{\"username\":\"nasa\"},\"edge_media_to_caption\":{\"edges\":[{\"node\":{\"text\":\"Carousel caption\"}}]}}}"});
            </script></body></html>
        """.trimIndent()

        val post = MetaMediaParser.parse(html)

        assertEquals(2, post.items.size)
        assertTrue(post.items[0].url.endsWith("a.jpg"))
        assertTrue(post.items[1].isVideo)
        assertTrue(post.items[1].url.contains("b.mp4"))
        assertEquals("Carousel caption", post.title)
    }

    @Test
    fun `facebook hd and sd src are parsed`() {
        val html = """
            <html><head>
            <meta property="og:title" content="FB Video" />
            <meta property="og:image" content="https://scontent.xx.fbcdn.net/v/t15.jpg" />
            </head><body>
            <script>{"hd_src":"https:\/\/video.fnjf5-3.fna.fbcdn.net\/o1\/v\/t2\/f2\/m412\/hd.mp4?_nc_cat=101","sd_src":"https:\/\/video.fnjf5-2.fna.fbcdn.net\/o1\/v\/t2\/f2\/m412\/sd.mp4?_nc_cat=111"}</script>
            </body></html>
        """.trimIndent()

        val post = MetaMediaParser.parse(html)

        assertTrue(post.items.isNotEmpty())
        assertTrue(post.items.first().isVideo)
        assertTrue(post.items.first().url.contains("hd.mp4"))
        assertTrue(post.items.any { it.url.contains("sd.mp4") })
        assertEquals("FB Video", post.title)
    }
}
