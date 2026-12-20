package com.karrar.downloadmanager

import com.karrar.downloadmanager.platform.adapters.ThreadsParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThreadsParserTest {

    // Shape of the public post HTML: meta tags for previews plus the escaped
    // JSON media entries that carry the real files.
    private val html = """
        <html><head>
        <meta property="og:title" content="Karrar &amp; friends on Threads" />
        <meta property="og:image" content="https://scontent.cdninstagram.com/v/t51.2885-15/photo_n.jpg?_nc_cat=2" />
        </head><body>
        <script type="application/json">
        {"video_versions":[{"type":101,"width":720,"height":1280,
        "url":"https:\/\/scontent.cdninstagram.com\/v\/t50.2886-16\/clip_n.mp4?_nc_cat=1\u0026oe=ABC"}],
        "image_versions2":{"candidates":[
        {"width":1080,"height":1350,"url":"https:\/\/scontent.cdninstagram.com\/v\/t51.2885-15\/photo_n.jpg?_nc_cat=2"},
        {"width":640,"height":800,"url":"https:\/\/scontent.cdninstagram.com\/v\/t51.2885-15\/photo_small_n.jpg?_nc_cat=2"}]}}
        </script>
        </body></html>
    """.trimIndent()

    @Test
    fun `reads video and image from an escaped json post`() {
        val post = ThreadsParser.parse(html)

        assertEquals("Karrar & friends on Threads", post.title)
        assertEquals(1, post.videos.size)
        assertEquals("video/mp4", post.videos.single().mimeType)
        assertTrue(post.videos.single().url.startsWith("https://scontent.cdninstagram.com/"))
        assertTrue(post.videos.single().url.endsWith(".mp4?_nc_cat=1&oe=ABC"))
        // The image_versions2 of a video post is its poster frame, not a second
        // downloadable file: it is surfaced as the thumbnail only.
        assertEquals(0, post.images.size)
        assertEquals("https://scontent.cdninstagram.com/v/t51.2885-15/photo_n.jpg?_nc_cat=2", post.thumbnailUrl)
    }

    @Test
    fun `carousel returns every real item in order with true sizes`() {
        val carousel = """
            <meta property="og:title" content="Mixed post" />
            <meta property="og:image" content="https://scontent.cdninstagram.com/v/t51.82787-15/poster.jpg" />
            <script type="application/json">
            {"profile_pic_url":"https:\/\/scontent.cdninstagram.com\/v\/t51.2885-19\/s150x150\/avatar.jpg",
             "carousel_media":[
              {"__typename":"XIGPolarisImageMedia","original_width":720,"original_height":856,
               "image_versions2":{"candidates":[{"url":"https:\/\/scontent.cdninstagram.com\/v\/t51.82787-15\/a_n.jpg?stp=dst-jpg_e35"}]}},
              {"__typename":"XIGPolarisVideoMedia","original_width":1280,"original_height":720,
               "video_versions":[{"type":101,"url":"https:\/\/video.fbcdn.net\/v\/t16\/b.mp4?_nc_cat=1"}],
               "image_versions2":{"candidates":[{"url":"https:\/\/scontent.cdninstagram.com\/v\/t51.82787-15\/b_poster.jpg"}]}},
              {"__typename":"XIGPolarisImageMedia","original_width":1080,"original_height":1080,
               "image_versions2":{"candidates":[{"url":"https:\/\/scontent.cdninstagram.com\/v\/t51.82787-15\/c_n.jpg"}]}}
             ]}
            </script>
        """.trimIndent()

        val post = ThreadsParser.parse(carousel)

        assertEquals("Mixed post", post.title)
        assertEquals(1, post.videos.size)
        assertEquals(2, post.images.size)
        assertTrue(post.videos.single().url.contains("b.mp4"))
        assertEquals(1280, post.videos.single().width)
        assertEquals(720, post.videos.single().height)
        assertTrue(post.images[0].url.contains("a_n.jpg"))
        assertEquals(720, post.images[0].width)
        assertEquals(856, post.images[0].height)
        assertTrue(post.images[1].url.contains("c_n.jpg"))
        // Profile avatars never become downloads.
        assertTrue(post.images.none { it.url.contains("avatar") })
        // The poster of the video item is not duplicated as an extra image.
        assertTrue(post.images.none { it.url.contains("b_poster") })
    }

    @Test
    fun `deduplicates the same media url`() {
        val duplicated = """
            <meta property="og:video" content="https://video.fbcdn.net/v/t51.2885-15/a.mp4?_nc_cat=1" />
            <script>{"url":"https:\/\/video.fbcdn.net\/v\/t51.2885-15\/a.mp4?_nc_cat=1"}</script>
        """.trimIndent()

        assertEquals(1, ThreadsParser.parse(duplicated).videos.size)
    }

    @Test
    fun `login wall exposes no media instead of a fake format`() {
        val post = ThreadsParser.parse("<html><body>Log in to see this post</body></html>")
        assertTrue(post.isEmpty)
    }

    @Test
    fun `ignores profile icons and static assets`() {
        val html = """
            <html><body>
            <meta property="og:image" content="https://scontent.cdninstagram.com/v/t51.2885-19/s150x150/profile_pic.jpg" />
            <img src="https://static.cdninstagram.com/rsrc.php/v4/yx/r/icon.png" />
            <img src="https://scontent.cdninstagram.com/v/t51.2885-15/real_post.jpg?_nc_cat=2&stp=dst-jpg_e35" />
            <video src="https://video.fbcdn.net/v/t51.2885-15/real_video.mp4?_nc_cat=1"></video>
            </body></html>
        """.trimIndent()
        val post = ThreadsParser.parse(html)
        assertEquals(1, post.videos.size)
        assertTrue(post.videos.single().url.contains("real_video.mp4"))
        assertTrue(post.images.none { it.url.contains("profile_pic") || it.url.contains("rsrc.php") || it.url.contains("icon.png") })
        assertTrue(post.images.any { it.url.contains("real_post.jpg") })
    }
}
