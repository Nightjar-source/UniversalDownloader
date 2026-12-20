package com.karrar.downloadmanager.platform.adapters

import okhttp3.HttpUrl

/** One media URL found in a public Threads post. */
data class ThreadsMedia(
    val url: String,
    val mimeType: String,
    val width: Int? = null,
    val height: Int? = null,
)

data class ThreadsPost(
    val title: String?,
    val thumbnailUrl: String?,
    val videos: List<ThreadsMedia>,
    val images: List<ThreadsMedia>,
) {
    val isEmpty: Boolean get() = videos.isEmpty() && images.isEmpty()
}

/**
 * Thin, unit-testable view over [MetaMediaParser]: Threads and Instagram share
 * the same server-rendered payload, so the parsing rules live in one place.
 */
object ThreadsParser {
    fun parse(html: String): ThreadsPost {
        val post = MetaMediaParser.parse(html)
        return ThreadsPost(
            title = post.title,
            thumbnailUrl = post.thumbnailUrl,
            videos = post.items.filter { it.isVideo }.map {
                ThreadsMedia(url = it.url, mimeType = "video/mp4", width = it.width, height = it.height)
            },
            images = post.items.filterNot { it.isVideo }.map {
                ThreadsMedia(url = it.url, mimeType = mimeFor(it.url), width = it.width, height = it.height)
            },
        )
    }

    private fun mimeFor(url: String): String {
        val extension = url.substringBefore('?').substringAfterLast('.', "").lowercase()
        return when (extension) {
            "png" -> "image/png"
            "webp" -> "image/webp"
            "avif" -> "image/avif"
            "gif" -> "image/gif"
            else -> "image/jpeg"
        }
    }
}

/**
 * Threads adapter. Share links (`threads.com/share/<code>`) redirect to the
 * real post, which is then read through [MetaMediaParser] — one request, the
 * real ordered media list, no Python engine boot.
 */
class ThreadsAdapter : MetaHtmlAdapter(
    platformId = "threads",
    displayName = "Threads",
    canonicalDomains = setOf("threads.net", "threads.com"),
    limitation = "Public, account-free Threads posts only; private, login-gated or " +
        "JavaScript-only posts expose no file.",
) {

    override fun canonicalPage(url: HttpUrl): String = url.toString()
}
