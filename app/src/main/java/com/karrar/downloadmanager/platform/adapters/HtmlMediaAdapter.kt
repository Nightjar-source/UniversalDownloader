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
            val isImage = tag.value.startsWith("<img", ignoreCase = true)
            attrs["src"]?.let { raw ->
                if (isImage) addImage(found, raw, baseUrl) else add(found, raw, baseUrl)
            }
        }

        JSON_CONTENT_URL.findAll(html).forEach { match ->
            add(found, match.groupValues[1], baseUrl)
        }

        if (title.isNullOrBlank()) {
            title = TITLE_TAG.find(html)?.groupValues?.getOrNull(1)?.text()
        }

        return PageExtract(
            title = title?.text()?.trim()?.takeIf { it.isNotBlank() },
            thumbnailUrl = thumbnail?.trim()?.takeIf { it.isNotBlank() },
            media = found.values.toList(),
        )
    }

    private fun addImage(target: MutableMap<String, PageMedia>, raw: String, baseUrl: HttpUrl) {
        if (target.size >= MAX_CANDIDATES) return
        val url = absolute(raw, baseUrl) ?: return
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
            val request = try {
                Request.Builder()
                    .url(url)
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", "en-US,en;q=0.9,ar;q=0.8")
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
                    val contentType = body.contentType()?.toString().orEmpty()
                    if (contentType.isNotEmpty() && !contentType.contains("html", true) &&
                        !contentType.contains("xml", true) && !contentType.contains("text", true)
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
                            formats = page.media.mapIndexed { index, media ->
                                MediaFormat(
                                    id = "page-$index",
                                    label = media.label,
                                    mimeType = media.mimeType,
                                    directUrl = media.url,
                                    audioOnly = media.mimeType.startsWith("audio/"),
                                    container = media.label.lowercase().ifBlank { null },
                                    hasVideo = media.mimeType.startsWith("video/"),
                                    hasAudio = media.mimeType.startsWith("audio/"),
                                    itemKey = "page-$index",
                                )
                            },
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

    private companion object {
        const val MAX_HTML_CHARS = 2 * 1024 * 1024
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"
    }
}
