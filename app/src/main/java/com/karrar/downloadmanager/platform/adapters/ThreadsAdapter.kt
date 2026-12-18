package com.karrar.downloadmanager.platform.adapters

import com.karrar.downloadmanager.core.model.AppError
import com.karrar.downloadmanager.core.model.MediaFormat
import com.karrar.downloadmanager.core.model.MediaInfo
import com.karrar.downloadmanager.core.model.Outcome
import com.karrar.downloadmanager.core.model.PlatformCapabilities
import com.karrar.downloadmanager.core.model.SupportStatus
import com.karrar.downloadmanager.core.security.EngineErrorText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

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
 * Reads a public Threads post without login or JavaScript:
 *
 *  - `threads.com/share/<code>` share links are followed to the real post URL;
 *  - `video_versions` / `image_versions2` entries are read from the embedded
 *    JSON (they are escaped as `https:\/\/...` in the HTML);
 *  - Open Graph `og:video` / `og:image` tags are used as a fallback.
 *
 * A login-walled or JS-only post simply exposes nothing, and the adapter then
 * reports honestly instead of inventing a format. Pure function, unit tested.
 */
object ThreadsParser {
    private val META_TAG = Regex("""<meta\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val ATTR = Regex(
        """([A-Za-z_:][-A-Za-z0-9_:.]*)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'>]+))"""
    )
    private val TITLE_TAG = Regex("""<title[^>]*>(.*?)</title>""", setOf(
        RegexOption.IGNORE_CASE,
        RegexOption.DOT_MATCHES_ALL,
    ))
    private val ABSOLUTE_URL = Regex("""https?://[^"'\s\\<>]+""", RegexOption.IGNORE_CASE)

    private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "avif", "gif")
    private val VIDEO_EXTENSIONS = setOf("mp4", "m4v", "mov", "webm")
    private const val MAX_CANDIDATES = 60

    private fun mimeFor(extension: String): String? = when (extension) {
        "mp4" -> "video/mp4"
        "m4v" -> "video/mp4"
        "mov" -> "video/quicktime"
        "webm" -> "video/webm"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "avif" -> "image/avif"
        "gif" -> "image/gif"
        else -> null
    }

    fun parse(html: String): ThreadsPost {
        // Threads embeds JSON with escaped slashes; unescape once so the URL
        // scan and the meta tags share the same representation.
        val decoded = html.replace("\\/", "/")
            .replace("\\u0026", "&")
            .replace("\\u003d", "=")
            .replace("\\u002F", "/")
        val videos = LinkedHashMap<String, ThreadsMedia>()
        val images = LinkedHashMap<String, ThreadsMedia>()
        var title: String? = null
        var thumbnail: String? = null

        META_TAG.findAll(decoded).forEach { tag ->
            val attrs = attributes(tag.value)
            val key = (attrs["property"] ?: attrs["name"])?.lowercase() ?: return@forEach
            val content = attrs["content"] ?: return@forEach
            when (key) {
                "og:title", "twitter:title" -> if (title.isNullOrBlank()) title = decodeEntities(content)
                "og:video", "og:video:url", "og:video:secure_url",
                "twitter:player:stream" -> addMedia(videos, content, preferVideo = true)
                "og:image", "og:image:url", "og:image:secure_url",
                "twitter:image", "twitter:image:src" -> {
                    val clean = cleanUrl(content)
                    if (thumbnail == null && clean != null) thumbnail = clean
                    // Only keep og:image as a downloadable image when it looks like real
                    // post media; profile/preview assets are common and must not flood the picker.
                    if (clean != null && looksLikePostImage(clean)) {
                        addMedia(images, content, preferVideo = false, fromMeta = true)
                    }
                }
            }
        }

        if (title.isNullOrBlank()) {
            title = TITLE_TAG.find(decoded)?.groupValues?.getOrNull(1)?.let(::decodeEntities)
        }

        // Scan embedded JSON/HTML for real media CDN URLs. This is filtered hard so
        // app icons, profile photos, sprites and UI assets never appear as downloads.
        ABSOLUTE_URL.findAll(decoded).forEach { match ->
            if (videos.size + images.size >= MAX_CANDIDATES) return@forEach
            val raw = match.value.trimEnd(',', ')', ']', '}', ';')
            val extension = extensionOf(raw) ?: return@forEach
            when (extension) {
                in VIDEO_EXTENSIONS -> addMedia(videos, raw, preferVideo = true)
                in IMAGE_EXTENSIONS -> addMedia(images, raw, preferVideo = false)
            }
        }

        if (thumbnail == null) thumbnail = images.keys.firstOrNull()

        return ThreadsPost(
            title = title?.trim()?.takeIf { it.isNotBlank() },
            thumbnailUrl = thumbnail,
            videos = videos.values.toList(),
            images = images.values.toList(),
        )
    }

    private fun addMedia(
        target: MutableMap<String, ThreadsMedia>,
        raw: String,
        preferVideo: Boolean,
        fromMeta: Boolean = false,
    ) {
        if (target.size >= MAX_CANDIDATES) return
        val url = cleanUrl(raw) ?: return
        val extension = extensionOf(url) ?: return
        val mime = mimeFor(extension) ?: return
        val isVideo = extension in VIDEO_EXTENSIONS
        // Keep the two buckets honest even when a page mentions both.
        if (preferVideo != isVideo) return
        val allowed = if (isVideo) looksLikePostVideo(url) else (fromMeta || looksLikePostImage(url))
        if (!allowed) return
        target.putIfAbsent(url, ThreadsMedia(url = url, mimeType = mime))
    }

    private fun looksLikePostVideo(url: String): Boolean {
        val u = url.lowercase()
        if (!isMetaCdn(u)) return false
        val blocked = listOf("profile_pic", "avatar", "sprite", "emoji", "static", "rsrc.php", "favicon", "icon")
        return blocked.none { u.contains(it) }
    }

    private fun looksLikePostImage(url: String): Boolean {
        val u = url.lowercase()
        if (!isMetaCdn(u)) return false
        val blocked = listOf(
            "profile_pic", "avatar", "sprite", "emoji", "static", "rsrc.php",
            "favicon", "icon", "logo", "badge", "button", "sticker",
            "s150x150", "s320x320", "p150x150", "p320x320",
        )
        if (blocked.any { u.contains(it) }) return false
        // Real post photos on Instagram/Threads CDNs are usually under /t51.* media paths
        // or carry explicit media-ish names; exclude tiny UI assets.
        val mediaPath = u.contains("/t51.") || u.contains("/v/t51.") || u.contains("dst-jpg") ||
            u.contains("dst-png") || u.contains("dst-webp") || u.contains("stp=")
        val obviousUi = u.contains("/rsrc") || u.contains("static.cdninstagram.com/rsrc")
        return mediaPath && !obviousUi
    }

    private fun isMetaCdn(url: String): Boolean {
        val host = runCatching { java.net.URI(url).host?.lowercase().orEmpty() }.getOrDefault("")
        return host.contains("fbcdn.net") || host.contains("cdninstagram.com") ||
            host.contains("scontent") || host.contains("instagram.com")
    }

    private fun extensionOf(url: String): String? {
        val path = url.substringBefore('?').substringBefore('#')
        val extension = path.substringAfterLast('.', "").lowercase()
        return extension.takeIf { it in IMAGE_EXTENSIONS || it in VIDEO_EXTENSIONS }
    }

    private fun cleanUrl(raw: String): String? {
        val decoded = decodeEntities(raw).trim().removeSurrounding("\"").trim()
        if (!decoded.startsWith("http://", ignoreCase = true) &&
            !decoded.startsWith("https://", ignoreCase = true)
        ) return null
        return decoded.takeIf { it.length <= 2048 }
    }

    private fun attributes(tag: String): Map<String, String> =
        ATTR.findAll(tag).mapNotNull { match ->
            val name = match.groupValues[1].lowercase()
            val value = match.groupValues[2].ifEmpty {
                match.groupValues[3].ifEmpty { match.groupValues[4] }
            }
            if (value.isEmpty()) null else name to value
        }.toMap()

    private fun decodeEntities(value: String): String = value
        .replace("\\/", "/")
        .replace("&amp;", "&")
        .replace("&#x2F;", "/")
        .replace("&#47;", "/")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
}

/**
 * Threads adapter. It runs before yt-dlp because Meta's share links are not a
 * yt-dlp extractor and used to fail with `ERROR: Unsupported URL`. Status stays
 * EXPERIMENTAL: a unit-tested parser is not a recorded live per-post test.
 */
class ThreadsAdapter : PlatformAdapter {
    override val platformId = "threads"
    override val displayName = "Threads"
    override val canonicalDomains: Set<String> = setOf("threads.net", "threads.com")
    override val shortDomains: Set<String> = emptySet()

    override fun canHandle(url: HttpUrl): Boolean = hostMatches(url)

    override fun capabilities() = PlatformCapabilities(
        platformId = platformId,
        displayName = displayName,
        status = SupportStatus.EXPERIMENTAL,
        supportsMetadata = true,
        supportsDirectDownload = true,
        extractionCapable = true,
        downloadCapable = true,
        limitation = "Public, account-free Threads posts only; private, login-gated or " +
            "JavaScript-only posts expose no file.",
        evidence = "Unit-tested parser over the public post HTML shape; no live per-post test recorded.",
        canonicalDomains = canonicalDomains,
    )

    override suspend fun resolve(url: HttpUrl, client: OkHttpClient): Outcome<MediaInfo> =
        withContext(Dispatchers.IO) {
            // OkHttp follows the share-link redirect by default, which turns
            // threads.com/share/<code> into the real /@user/post/<code> page.
            val request = try {
                Request.Builder()
                    .url(url)
                    .header("User-Agent", USER_AGENT)
                    .header(
                        "Accept",
                        "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
                    )
                    .header("Accept-Language", "en-US,en;q=0.9,ar;q=0.8")
                    .build()
            } catch (t: Throwable) {
                return@withContext Outcome.Failure(
                    AppError.Engine(EngineErrorText.sanitize(t, "invalid Threads request"))
                )
            }

            try {
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@withContext Outcome.Failure(AppError.Http(response.code))
                    }
                    val body = response.body
                        ?: return@withContext Outcome.Failure(AppError.Engine("empty Threads page"))
                    val html = body.string().take(MAX_HTML_CHARS)
                    val post = ThreadsParser.parse(html)
                    if (post.isEmpty) {
                        return@withContext Outcome.Failure(
                            AppError.Engine("this Threads post exposes no public media file")
                        )
                    }

                    val finalUrl = response.request.url
                    val formats = buildList {
                        post.videos.forEachIndexed { index, media ->
                            add(
                                MediaFormat(
                                    id = "threads-video-$index",
                                    label = "MP4",
                                    mimeType = media.mimeType,
                                    directUrl = media.url,
                                    hasVideo = true,
                                    // Threads MP4s are progressive files that carry audio.
                                    hasAudio = true,
                                    container = "mp4",
                                    width = media.width,
                                    height = media.height,
                                    itemKey = media.url,
                                    sourceUrl = finalUrl.toString(),
                                )
                            )
                        }
                        post.images.forEachIndexed { index, media ->
                            add(
                                MediaFormat(
                                    id = "threads-image-$index",
                                    label = extensionLabel(media.url),
                                    mimeType = media.mimeType,
                                    directUrl = media.url,
                                    hasVideo = false,
                                    hasAudio = false,
                                    container = extensionLabel(media.url).lowercase(),
                                    width = media.width,
                                    height = media.height,
                                    itemKey = media.url,
                                    sourceUrl = finalUrl.toString(),
                                )
                            )
                        }
                    }.mapIndexed { index, format ->
                        // Real size from server when available (no guessing).
                        if (index < 8 && format.contentLength == null) {
                            format.copy(contentLength = headContentLength(client, format.directUrl))
                        } else format
                    }

                    Outcome.Success(
                        MediaInfo(
                            platformId = platformId,
                            title = post.title ?: "Threads",
                            sourceUrl = finalUrl.toString(),
                            thumbnailUrl = post.thumbnailUrl,
                            formats = formats,
                            status = SupportStatus.EXPERIMENTAL,
                            limitation = "Public post metadata result; not individually verified.",
                            extractor = "threads",
                        )
                    )
                }
            } catch (t: Throwable) {
                Outcome.Failure(
                    AppError.Engine(EngineErrorText.sanitize(t, "Threads extraction failed"))
                )
            }
        }

    private fun extensionLabel(url: String): String =
        url.substringBefore('?').substringAfterLast('.', "").lowercase()
            .ifBlank { "media" }

    private fun headContentLength(client: OkHttpClient, url: String): Long? {
        return try {
            val req = Request.Builder()
                .url(url)
                .head()
                .header("User-Agent", USER_AGENT)
                .build()
            client.newCall(req).execute().use { resp ->
                resp.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0L }
            }
        } catch (_: Throwable) {
            null
        }
    }

    private companion object {
        const val MAX_HTML_CHARS = 3 * 1024 * 1024
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"
    }
}
