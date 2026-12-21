package com.karrar.downloadmanager.platform.adapters

import com.karrar.downloadmanager.core.model.AppError
import com.karrar.downloadmanager.core.model.MediaFormat
import com.karrar.downloadmanager.core.model.MediaInfo
import com.karrar.downloadmanager.core.model.Outcome
import com.karrar.downloadmanager.core.model.PlatformCapabilities
import com.karrar.downloadmanager.core.model.SupportStatus
import com.karrar.downloadmanager.core.network.RequestIdentities
import com.karrar.downloadmanager.core.security.EngineErrorText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** One media URL found in a public page's HTML. */
data class PageMedia(
    val url: String,
    val mimeType: String,
    val label: String,
)

data class PageExtract(
    val title: String?,
    val thumbnailUrl: String?,
    val media: List<PageMedia>,
)

/**
 * Extracts media URLs from the public HTML of a page without executing
 * JavaScript and without any account:
 *
 *  - Open Graph / Twitter Card video and audio metadata;
 *  - `<video src>` and `<source src>`;
 *  - JSON-LD `contentUrl`.
 *
 * Anything that is DRM protected, login gated or only reachable through an
 * authenticated session is simply not present in the public HTML, so it is
 * never returned. Pure function, unit tested without an Android runtime.
 */
object HtmlMediaParser {
    private val META_TAG = Regex("""<meta\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val MEDIA_TAG = Regex("""<(?:video|source|audio|img)\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val ATTR = Regex(
        """([A-Za-z_:][-A-Za-z0-9_:.]*)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'>]+))"""
    )
    private val TITLE_TAG = Regex("""<title[^>]*>(.*?)</title>""", setOf(
        RegexOption.IGNORE_CASE,
        RegexOption.DOT_MATCHES_ALL,
    ))
    private val JSON_CONTENT_URL = Regex(
        """"contentUrl"\s*:\s*"([^"]+)"""",
        RegexOption.IGNORE_CASE,
    )
    private val CSS_IMAGE = Regex(
        """url\(\s*['"]?(https?://[^'")\s]+)['"]?\s*\)""",
        RegexOption.IGNORE_CASE,
    )

    private val MEDIA_META_KEYS = setOf(
        "og:video",
        "og:video:url",
        "og:video:secure_url",
        "og:audio",
        "og:audio:url",
        "og:audio:secure_url",
        "twitter:player:stream",
    )

    private val SKIPPED_EXTENSIONS = setOf("m3u8", "mpd", "ism", "ts")
    private const val MAX_CANDIDATES = 40
    private const val MAX_URL_LENGTH = 2048

    /** Only a real file extension is accepted, so an embed/player page URL is never a format. */
    private val MIME_BY_EXTENSION = mapOf(
        "mp4" to "video/mp4",
        "m4v" to "video/mp4",
        "webm" to "video/webm",
        "mkv" to "video/x-matroska",
        "mov" to "video/quicktime",
        "mp3" to "audio/mpeg",
        "m4a" to "audio/mp4",
        "ogg" to "audio/ogg",
        "opus" to "audio/ogg",
        "wav" to "audio/wav",
    )

    private val IMAGE_MIME_BY_EXTENSION = mapOf(
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "png" to "image/png",
        "webp" to "image/webp",
        "gif" to "image/gif",
        "avif" to "image/avif",
    )

    private val IMAGE_META_KEYS = setOf(
        "og:image",
        "og:image:url",
        "og:image:secure_url",
        "twitter:image",
        "twitter:image:src",
        "twitter:image:url",
    )

    fun parse(html: String, baseUrl: HttpUrl): PageExtract {
        val found = LinkedHashMap<String, PageMedia>()
        var title: String? = null
        var thumbnail: String? = null

        META_TAG.findAll(html).forEach { tag ->
            val attrs = attributes(tag.value)
            val key = (attrs["property"] ?: attrs["name"])?.lowercase() ?: return@forEach
            val content = attrs["content"] ?: return@forEach
            when {
                key in MEDIA_META_KEYS -> add(found, content, baseUrl)
                key in IMAGE_META_KEYS -> {
                    addImage(found, content, baseUrl)
                    if (thumbnail == null) thumbnail = absolute(content, baseUrl)
                }
                key == "og:title" || key == "twitter:title" -> if (title.isNullOrBlank()) {
                    title = content.text()
                }
            }
        }

        MEDIA_TAG.findAll(html).forEach { tag ->
            val attrs = attributes(tag.value)
            val name = tag.value.drop(1).takeWhile { it.isLetter() }.lowercase()
            when (name) {
                "img" -> imageCandidates(attrs).forEach { addImage(found, it, baseUrl) }
                "video" -> {
                    attrs["src"]?.let { add(found, it, baseUrl) }
                    attrs["poster"]?.let { addImage(found, it, baseUrl) }
                }
                "source" -> {
                    attrs["src"]?.let { add(found, it, baseUrl) }
                    // <picture><source srcset="…avif"> is an image, not a format.
                    attrs["srcset"]?.split(',')?.forEach { candidate ->
                        val url = candidate.trim().substringBefore(' ').trim()
                        if (url.isNotEmpty()) addImage(found, url, baseUrl)
                    }
                }
                "audio" -> attrs["src"]?.let { add(found, it, baseUrl) }
            }
        }

        // Inline CSS backgrounds (common on blogs and galleries).
        CSS_IMAGE.findAll(html).take(MAX_CANDIDATES).forEach { match ->
            addImage(found, match.groupValues[1], baseUrl)
        }

        JSON_CONTENT_URL.findAll(html).forEach { match ->
            add(found, match.groupValues[1], baseUrl)
        }

        if (title.isNullOrBlank()) {
            title = TITLE_TAG.find(html)?.groupValues?.getOrNull(1)?.text()
        }

        embeddedMedia(html, baseUrl, found)

        return PageExtract(
            title = title?.text()?.trim()?.takeIf { it.isNotBlank() },
            thumbnailUrl = thumbnail?.trim()?.takeIf { it.isNotBlank() },
            media = found.values.toList(),
        )
    }

    private fun addImage(target: MutableMap<String, PageMedia>, raw: String, baseUrl: HttpUrl) {
        if (target.size >= MAX_CANDIDATES) return
        val url = absolute(raw, baseUrl) ?: return
        val lower = url.lowercase()
        // Profile pictures and UI icons are not post media.
        if (EMBEDDED_AVATAR_HINTS.any { lower.contains(it) }) return
        val pathExtension = url.substringBefore('?').substringAfterLast('.', "").lowercase()
        val queryFormat = Regex("""[?&]format=([A-Za-z0-9]+)""").find(url)
            ?.groupValues?.getOrNull(1)?.lowercase().orEmpty()
        val format = queryFormat.ifBlank { pathExtension }
        val mime = IMAGE_MIME_BY_EXTENSION[format] ?: return
        target.putIfAbsent(
            url,
            PageMedia(
                url = url,
                mimeType = mime,
                label = format.uppercase().ifEmpty { "IMAGE" },
            ),
        )
    }

    /**
     * Chinese platforms (Weibo, Xiaohongshu, Bilibili, Kuaishou) expose the real
     * post media inside inline JSON instead of <video>/<img> tags. Only the
     * documented public post field names are read, and every candidate still
     * goes through the same URL/extension/avatar filtering as tag extraction.
     */
    private val EMBEDDED_VIDEO_KEY = Regex(
        """"(?:masterUrl|backupUrl|stream_url|mp4_720p_mp4|mp4_hd_url|mp4_sd_url|""" +
            """play_addr|playUrl|video_url|videoUrl)"\s*:\s*"(https?://[^"]+)"""",
        RegexOption.IGNORE_CASE,
    )
    private val EMBEDDED_IMAGE_KEY = Regex(
        """"(?:urlDefault|urlPre|url_default|url_pre|largeUrl|large_url|originalUrl|originUrl|""" +
            """display_url|pic_url|url_large)"\s*:\s*"(https?://[^"]+)"""",
        RegexOption.IGNORE_CASE,
    )
    private val WEIBO_LARGE_IMAGE = Regex(
        """"(?:large|largest|original)"\s*:\s*\{\s*"url"\s*:\s*"(https?://[^"]+)"""",
        RegexOption.IGNORE_CASE,
    )
    private val BILIBILI_VIDEO = Regex(
        """"(https?://[^"]*(?:bilivideo\.com|akamaized\.net|biliapi\.net)[^"]*\.mp4[^"]*)"""",
        RegexOption.IGNORE_CASE,
    )
    // Kuaishou's `photoUrl` is also used for avatar/cover images on some
    // endpoints, so only an explicit .mp4 URL is taken as the post video.
    private val KUAISHOU_VIDEO = Regex(
        """"photoUrl"\s*:\s*"(https?://[^"]+\.mp4[^"]*)"""",
        RegexOption.IGNORE_CASE,
    )
    private val ESCAPED_SLASH = Regex("""\\u002[fF]|\\/""")
    private val EMBEDDED_VIDEO_HOST_HINTS = listOf(
        "sns-video", "bilivideo", "weibocdn", "douyinvod", "xhscdn.com/stream",
        "f.video", "amemv", "kwaicdn",
    )
    private val EMBEDDED_IMAGE_HOST_HINTS = listOf(
        "xhscdn", "sinaimg", "hdslb", "douyinpic", "pstatp", "byteimg",
    )
    private val EMBEDDED_AVATAR_HINTS = listOf(
        "avatar", "profile_pic", "profilepic", "headimg", "emoji", "favicon",
        "/icon/", "icon_",
    )

    private fun embeddedMedia(
        html: String,
        baseUrl: HttpUrl,
        found: MutableMap<String, PageMedia>,
    ) {
        if (found.size >= MAX_CANDIDATES) return
        val normalized = html.replace(ESCAPED_SLASH, "/")
        // Images first so galleries keep their post order ahead of the video.
        EMBEDDED_IMAGE_KEY.findAll(normalized).forEach { match ->
            addEmbedded(found, match.groupValues[1], videoHint = false, baseUrl = baseUrl)
        }
        WEIBO_LARGE_IMAGE.findAll(normalized).forEach { match ->
            addEmbedded(found, match.groupValues[1], videoHint = false, baseUrl = baseUrl)
        }
        EMBEDDED_VIDEO_KEY.findAll(normalized).forEach { match ->
            addEmbedded(found, match.groupValues[1], videoHint = true, baseUrl = baseUrl)
        }
        BILIBILI_VIDEO.findAll(normalized).forEach { match ->
            addEmbedded(found, match.groupValues[1], videoHint = true, baseUrl = baseUrl)
        }
        KUAISHOU_VIDEO.findAll(normalized).forEach { match ->
            addEmbedded(found, match.groupValues[1], videoHint = true, baseUrl = baseUrl)
        }
    }

    private fun addEmbedded(
        target: MutableMap<String, PageMedia>,
        raw: String,
        videoHint: Boolean,
        baseUrl: HttpUrl,
    ) {
        if (target.size >= MAX_CANDIDATES) return
        val decoded = raw.text().trim().removeSurrounding("\"")
        if (decoded.isEmpty() || decoded.length > MAX_URL_LENGTH) return
        if (decoded.startsWith("data:", ignoreCase = true) ||
            decoded.startsWith("blob:", ignoreCase = true)
        ) {
            return
        }
        val url = absolute(decoded, baseUrl) ?: return
        val lower = url.lowercase()
        if (EMBEDDED_AVATAR_HINTS.any { lower.contains(it) }) return
        val path = lower.substringBefore('?')
        val ext = path.substringAfterLast('.', "")
        if (ext in SKIPPED_EXTENSIONS || ext == "m4s") return
        val knownVideo = MIME_BY_EXTENSION[ext]
        val knownImage = IMAGE_MIME_BY_EXTENSION[ext]
        val mime: String
        val label: String
        when {
            knownVideo != null -> {
                mime = knownVideo
                label = ext.uppercase()
            }
            knownImage != null -> {
                mime = knownImage
                label = ext.uppercase()
            }
            videoHint && EMBEDDED_VIDEO_HOST_HINTS.any { lower.contains(it) } -> {
                // Xiaohongshu/Weibo/Kuaishou stream URLs are extensionless CDN paths.
                mime = "video/mp4"
                label = "MP4"
            }
            !videoHint && EMBEDDED_IMAGE_HOST_HINTS.any { lower.contains(it) } -> {
                mime = "image/jpeg"
                label = "JPG"
            }
            else -> return
        }
        target.putIfAbsent(url, PageMedia(url = url, mimeType = mime, label = label))
    }

    /** Lazy-loading galleries keep the real file in `data-*` or `srcset`. */
    private fun imageCandidates(attrs: Map<String, String>): List<String> {
        val out = ArrayList<String>(4)
        for (key in listOf(
            "src", "data-src", "data-original", "data-lazy-src",
            "data-lazy", "data-url", "data-image", "data-full",
        )) {
            attrs[key]?.takeIf { it.isNotBlank() }?.let { out += it }
        }
        for (key in listOf("srcset", "data-srcset")) {
            attrs[key]?.split(',')?.forEach { candidate ->
                val url = candidate.trim().substringBefore(' ').trim()
                if (url.isNotEmpty()) out += url
            }
        }
        return out
    }

    private fun add(target: MutableMap<String, PageMedia>, raw: String, baseUrl: HttpUrl) {
        if (target.size >= MAX_CANDIDATES) return
        val url = absolute(raw, baseUrl) ?: return
        val extension = url.substringBefore('?').substringAfterLast('.', "").lowercase()
        if (extension in SKIPPED_EXTENSIONS) return
        val mime = MIME_BY_EXTENSION[extension] ?: return
        target.putIfAbsent(
            url,
            PageMedia(
                url = url,
                mimeType = mime,
                label = extension.uppercase().ifEmpty { "MEDIA" },
            ),
        )
    }

    private fun attributes(tag: String): Map<String, String> =
        ATTR.findAll(tag).mapNotNull { match ->
            val name = match.groupValues[1].lowercase()
            val value = match.groupValues[2].ifEmpty {
                match.groupValues[3].ifEmpty { match.groupValues[4] }
            }
            if (value.isEmpty()) null else name to value
        }.toMap()

    private fun absolute(raw: String, baseUrl: HttpUrl): String? {
        val decoded = raw.text().trim().removeSurrounding("\"").trim()
        if (decoded.isEmpty() || decoded.length > MAX_URL_LENGTH) return null
        if (decoded.startsWith("data:", ignoreCase = true)) return null
        if (decoded.startsWith("blob:", ignoreCase = true)) return null
        val normalized = when {
            decoded.startsWith("//") -> "https:$decoded"
            decoded.startsWith("http://", ignoreCase = true) ||
                decoded.startsWith("https://", ignoreCase = true) -> decoded
            else -> baseUrl.resolve(decoded)?.toString() ?: return null
        }
        return normalized.takeIf {
            it.startsWith("http://", ignoreCase = true) ||
                it.startsWith("https://", ignoreCase = true)
        }
    }

    private fun String.text(): String = this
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
 * Fallback extractor for public pages whose HTML exposes the media file
 * directly. It runs even when the yt-dlp/Python engine cannot start, which is
 * what keeps the app usable on devices where the bundled native runtime does
 * not load. Status is EXPERIMENTAL: a unit-tested parser is not a per-site
 * permitted live test.
 */
class HtmlMediaAdapter : PlatformAdapter {
    override val platformId = "page"
    override val displayName = "Public page extractor"
    override val canonicalDomains: Set<String> = emptySet()
    override val shortDomains: Set<String> = emptySet()

    override fun canHandle(url: HttpUrl): Boolean =
        url.scheme == "http" || url.scheme == "https"

    override fun capabilities() = PlatformCapabilities(
        platformId = platformId,
        displayName = displayName,
        status = SupportStatus.EXPERIMENTAL,
        supportsMetadata = true,
        supportsDirectDownload = true,
        extractionCapable = true,
        downloadCapable = true,
        limitation = "Reads public HTML metadata only; no login, DRM, paywall or JavaScript rendering.",
        evidence = "Unit-tested parser over captured public HTML shapes; no per-site live test recorded.",
    )

    override suspend fun resolve(url: HttpUrl, client: OkHttpClient): Outcome<MediaInfo> =
        withContext(Dispatchers.IO) {
            val identity = RequestIdentities.forHost(url.host)
            val request = try {
                Request.Builder()
                    .url(url)
                    .header("User-Agent", identity.userAgent)
                    .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", identity.acceptLanguage)
                    .apply {
                        identity.extraHeaders.forEach { (name, value) -> header(name, value) }
                    }
                    .build()
            } catch (t: Throwable) {
                return@withContext Outcome.Failure(
                    AppError.Engine(EngineErrorText.sanitize(t, "invalid page request"))
                )
            }
            try {
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@withContext Outcome.Failure(AppError.Http(response.code))
                    }
                    val body = response.body
                        ?: return@withContext Outcome.Failure(AppError.Engine("empty page body"))
                    val mime = body.contentType()?.toString().orEmpty()
                        .substringBefore(';').trim().lowercase()

                    // Content first: when the link itself is the media, it is a
                    // format whatever its host or extension looks like.
                    if (mime.startsWith("video/") || mime.startsWith("audio/") ||
                        mime.startsWith("image/")
                    ) {
                        return@withContext Outcome.Success(directMedia(url, mime))
                    }
                    if (mime == "application/octet-stream") {
                        val guessed = mimeFromPath(url)
                        if (guessed != null) {
                            return@withContext Outcome.Success(directMedia(url, guessed))
                        }
                    }
                    if (mime.isNotEmpty() && !mime.contains("html") &&
                        !mime.contains("xml") && !mime.contains("text")
                    ) {
                        return@withContext Outcome.Failure(
                            AppError.Engine("page did not return HTML")
                        )
                    }
                    // Only what we parse is capped; no dependency on OkHttp's
                    // peek APIs. `ResponseBody.string()` exists in every version.
                    val html = body.string().take(MAX_HTML_CHARS)
                    val page = HtmlMediaParser.parse(html, url)
                    if (page.media.isEmpty()) {
                        return@withContext Outcome.Failure(
                            AppError.Engine("no public media file was exposed by this page")
                        )
                    }
                    Outcome.Success(
                        MediaInfo(
                            platformId = platformId,
                            title = page.title?.takeIf { it.isNotBlank() }
                                ?: url.host,
                            sourceUrl = url.toString(),
                            thumbnailUrl = page.thumbnailUrl,
                            formats = withRealSizes(
                                client = client,
                                media = page.media,
                            ),
                            status = SupportStatus.EXPERIMENTAL,
                            limitation = "Public page metadata result; not individually verified.",
                        )
                    )
                }
            } catch (t: Throwable) {
                Outcome.Failure(
                    AppError.Engine(EngineErrorText.sanitize(t, "page extraction failed"))
                )
            }
        }

    /**
     * Fills real byte sizes for a page's formats with parallel range requests.
     * A CDN that refuses range requests or times out leaves the size unknown
     * instead of guessing one; the picker opens as soon as all probes settle.
     */
    private suspend fun withRealSizes(
        client: OkHttpClient,
        media: List<PageMedia>,
    ): List<MediaFormat> = coroutineScope {
        media.mapIndexed { index, entry ->
            async {
                val size = if (index < MAX_SIZE_PROBES) probeSize(client, entry.url) else null
                MediaFormat(
                    id = "page-$index",
                    label = entry.label,
                    mimeType = entry.mimeType,
                    directUrl = entry.url,
                    audioOnly = entry.mimeType.startsWith("audio/"),
                    container = entry.label.lowercase().ifBlank { null },
                    hasVideo = entry.mimeType.startsWith("video/"),
                    hasAudio = entry.mimeType.startsWith("audio/"),
                    itemKey = "page-$index",
                    contentLength = size,
                    thumbnailUrl = if (entry.mimeType.startsWith("image/")) entry.url else null,
                )
            }
        }.awaitAll()
    }

    private suspend fun probeSize(client: OkHttpClient, url: String): Long? =
        withTimeoutOrNull(SIZE_PROBE_TIMEOUT_MS + 500L) {
            withContext(Dispatchers.IO) {
                runCatching {
                    val request = Request.Builder()
                        .url(url)
                        .header("Range", "bytes=0-0")
                        .build()
                    client.newCall(request).also {
                        it.timeout().timeout(SIZE_PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                    }.execute().use { response ->
                        response.header("Content-Range")
                            ?.substringAfterLast('/')
                            ?.toLongOrNull()
                            ?.takeIf { it > 0L }
                            ?: response.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0L }
                    }
                }.getOrNull()
            }
        }

    /**
     * The link itself is the file: it is returned as one format, no page parse.
     * This is what makes an unknown host or an odd query string still work.
     */
    private fun directMedia(url: HttpUrl, mime: String): MediaInfo {
        val subtype = mime.substringAfter('/').substringBefore(';').lowercase()
        val label = subtype.uppercase().ifBlank { "MEDIA" }
        val isVideo = mime.startsWith("video/")
        val isAudio = mime.startsWith("audio/")
        return MediaInfo(
            platformId = platformId,
            title = url.host,
            sourceUrl = url.toString(),
            formats = listOf(
                MediaFormat(
                    id = "direct-0",
                    label = label,
                    mimeType = mime,
                    directUrl = url.toString(),
                    audioOnly = isAudio,
                    container = subtype.ifBlank { null },
                    hasVideo = isVideo,
                    hasAudio = isAudio,
                    itemKey = "direct-0",
                )
            ),
            status = SupportStatus.EXPERIMENTAL,
            limitation = "Direct media link detected by content type.",
        )
    }

    /** Fallback for servers that answer media as application/octet-stream. */
    private fun mimeFromPath(url: HttpUrl): String? {
        val extension = url.encodedPath.substringAfterLast('.', "").lowercase()
        return EXTENSION_MIME[extension]
    }

    private companion object {
        const val MAX_HTML_CHARS = 2 * 1024 * 1024
        private const val MAX_SIZE_PROBES = 24
        private const val SIZE_PROBE_TIMEOUT_MS = 3_500L

        val EXTENSION_MIME = mapOf(
            "mp4" to "video/mp4",
            "m4v" to "video/mp4",
            "webm" to "video/webm",
            "mkv" to "video/x-matroska",
            "mov" to "video/quicktime",
            "m3u8" to "application/vnd.apple.mpegurl",
            "mp3" to "audio/mpeg",
            "m4a" to "audio/mp4",
            "ogg" to "audio/ogg",
            "opus" to "audio/ogg",
            "wav" to "audio/wav",
            "jpg" to "image/jpeg",
            "jpeg" to "image/jpeg",
            "png" to "image/png",
            "webp" to "image/webp",
            "gif" to "image/gif",
            "avif" to "image/avif",
        )
    }
}
