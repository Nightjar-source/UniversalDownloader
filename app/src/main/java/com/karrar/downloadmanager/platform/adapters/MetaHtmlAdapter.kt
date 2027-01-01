package com.karrar.downloadmanager.platform.adapters

import com.karrar.downloadmanager.core.model.AppError
import com.karrar.downloadmanager.core.model.MediaFormat
import com.karrar.downloadmanager.core.model.MediaInfo
import com.karrar.downloadmanager.core.model.Outcome
import com.karrar.downloadmanager.core.model.PlatformCapabilities
import com.karrar.downloadmanager.core.model.SupportStatus
import com.karrar.downloadmanager.core.security.EngineErrorText
import android.webkit.CookieManager
import kotlinx.coroutines.CancellationException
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

/**
 * Shared resolver for Meta products (Instagram, Threads).
 *
 * Why this exists: the bundled yt-dlp engine is accurate but takes tens of
 * seconds (or minutes) on these pages because it has to boot Python, load the
 * extractor and follow several redirects. Instagram and Threads publish the
 * complete media list in the server-rendered HTML, so one fast request returns
 * the real, ordered files — carousel images and videos included — in about a
 * second. yt-dlp stays registered as a later fallback for anything this misses.
 */
abstract class MetaHtmlAdapter(
    override val platformId: String,
    override val displayName: String,
    override val canonicalDomains: Set<String>,
    private val limitation: String,
) : PlatformAdapter {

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
        limitation = limitation,
        evidence = "Public post payload parsed into its real ordered media list " +
            "(carousel items, progressive video, largest image variant).",
        canonicalDomains = canonicalDomains,
    )

    /** Server-rendered page that contains the post payload, without tracking noise. */
    protected abstract fun canonicalPage(url: HttpUrl): String

    override suspend fun resolve(url: HttpUrl, client: OkHttpClient): Outcome<MediaInfo> =
        withContext(Dispatchers.IO) {
            val pageUrl = canonicalPage(url)
            val cookie = runCatching { CookieManager.getInstance().getCookie(pageUrl) }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: runCatching { CookieManager.getInstance().getCookie(url.toString()) }.getOrNull()?.takeIf { it.isNotBlank() }
            // The identity that fetched the page is persisted on every format,
            // so the download request matches the one that verified each URL
            // instead of falling back to a mismatched agent (416/403 cause).
            val firstSeg = url.pathSegments.firstOrNull()?.lowercase()
            val isStory = url.host.lowercase().contains("instagram") &&
                (firstSeg == "stories" || firstSeg == "s")
            val referer = "https://${url.host}/"

            try {
                val primary: Outcome<MediaInfo>
                if (isStory && !cookie.isNullOrBlank()) {
                    // Active stories require a logged-in session; try authenticated first.
                    val authHeaders = mapOf("User-Agent" to BROWSER_USER_AGENT, "Referer" to referer)
                    primary = fetchAndParse(
                        client = client,
                        pageUrl = pageUrl,
                        referer = referer,
                        ua = BROWSER_USER_AGENT,
                        cookie = cookie,
                        identityHeaders = authHeaders,
                    )
                    if (primary is Outcome.Success && primary.value.formats.any { it.hasVideo }) {
                        return@withContext primary
                    }
                } else {
                    // Public posts/reels/carousels: if the page contains structured video/media
                    // return immediately; if it only yielded scraped JPG thumbnails (fromFallbackScan)
                    // keep going so embed/captioned can return the real MP4 video instead of 10+ thumbnails!
                    val crawlerHeaders = mapOf("User-Agent" to CRAWLER_USER_AGENT, "Referer" to referer)
                    primary = fetchAndParse(
                        client = client,
                        pageUrl = pageUrl,
                        referer = referer,
                        ua = CRAWLER_USER_AGENT,
                        cookie = null,
                        identityHeaders = crawlerHeaders,
                    )
                    val primaryHasVideo = primary is Outcome.Success && primary.value.formats.any { it.hasVideo }
                    val primaryStructured = primary is Outcome.Success && !primary.value.limitation.orEmpty().contains("FALLBACK_SCAN")
                    if (primaryHasVideo || (primaryStructured && !isStory)) return@withContext primary
                }

                // Fallback 1: Instagram/Threads/Facebook embeds expose contextJSON (shortcode_media)
                // with the real MP4 video URL even when the normal page only exposes JPG thumbnails.
                val fallbackUrls = embedFallbackUrls(url, pageUrl)
                var bestFallback: Outcome.Success<MediaInfo>? = null
                for (fallback in fallbackUrls) {
                    val fallbackHeaders = mapOf("User-Agent" to CRAWLER_USER_AGENT, "Referer" to referer)
                    val result = fetchAndParse(
                        client = client,
                        pageUrl = fallback,
                        referer = referer,
                        ua = CRAWLER_USER_AGENT,
                        cookie = null,
                        identityHeaders = fallbackHeaders,
                    )
                    if (result is Outcome.Success) {
                        if (result.value.formats.any { it.hasVideo }) return@withContext result
                        if (bestFallback == null) bestFallback = result
                    }
                }
                if (bestFallback != null) return@withContext bestFallback
                if (primary is Outcome.Success) return@withContext primary

                // Fallback 1b: For shared story/highlight links carrying query parameters
                // (e.g. story_media_id / igsh), try the exact raw shared URL once.
                val rawSharedUrl = url.newBuilder().fragment(null).build().toString()
                if (isStory && rawSharedUrl != pageUrl) {
                    val rawHeaders = mapOf(
                        "User-Agent" to if (!cookie.isNullOrBlank()) BROWSER_USER_AGENT else CRAWLER_USER_AGENT,
                        "Referer" to referer,
                    )
                    val rawResult = fetchAndParse(
                        client = client,
                        pageUrl = rawSharedUrl,
                        referer = referer,
                        ua = rawHeaders.getValue("User-Agent"),
                        cookie = cookie,
                        identityHeaders = rawHeaders,
                    )
                    if (rawResult is Outcome.Success) return@withContext rawResult
                }

                // Fallback 2: If the user is signed in via the in-app browser, retry the
                // canonical page with their live session cookie (never persisted).
                if (!isStory && !cookie.isNullOrBlank()) {
                    val authHeaders = mapOf("User-Agent" to BROWSER_USER_AGENT, "Referer" to referer)
                    val authResult = fetchAndParse(
                        client = client,
                        pageUrl = pageUrl,
                        referer = referer,
                        ua = BROWSER_USER_AGENT,
                        cookie = cookie,
                        identityHeaders = authHeaders,
                    )
                    if (authResult is Outcome.Success) return@withContext authResult
                }

                primary
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Outcome.Failure(
                    AppError.Engine(EngineErrorText.sanitize(t, "$displayName extraction failed"))
                )
            }
        }

    private fun embedFallbackUrls(original: HttpUrl, canonical: String): List<String> {
        val segments = original.pathSegments.filter { it.isNotBlank() }
        val kind = segments.firstOrNull()?.lowercase().orEmpty()
        return when {
            original.host.lowercase().contains("instagram") -> {
                val secondKind = segments.getOrNull(1)?.lowercase().orEmpty()
                val postKinds = setOf("p", "reel", "reels", "tv")
                val pair = when {
                    kind in postKinds && segments.size >= 2 -> kind to segments[1]
                    kind !in setOf("stories", "explore", "share", "accounts", "direct") &&
                        secondKind in postKinds && segments.size >= 3 -> secondKind to segments[2]
                    else -> null
                }
                if (pair != null && !(pair.first == "reels" && pair.second.equals("audio", ignoreCase = true))) {
                    val normalizedKind = if (pair.first == "reels") "reel" else pair.first
                    listOf(
                        "https://www.instagram.com/$normalizedKind/${pair.second}/embed/captioned/",
                        "https://www.instagram.com/$normalizedKind/${pair.second}/embed/",
                    )
                } else emptyList()
            }
            original.host.lowercase().contains("threads") -> {
                val code = segments.getOrNull(2)?.takeIf { segments.getOrNull(1) == "post" }
                    ?: segments.getOrNull(1)?.takeIf { kind == "t" }
                val user = segments.getOrNull(0)?.takeIf { it.startsWith("@") }
                if (code != null && user != null) {
                    listOf("https://www.threads.com/$user/post/$code/embed/")
                } else emptyList()
            }
            original.host.lowercase().contains("facebook") -> {
                val videoId = original.queryParameter("v")
                if (!videoId.isNullOrBlank()) {
                    listOf(
                        "https://www.facebook.com/plugins/video.php?href=${java.net.URLEncoder.encode("https://www.facebook.com/watch/?v=$videoId", "UTF-8")}&show_text=false",
                        "https://www.facebook.com/video/embed?video_id=$videoId",
                    )
                } else emptyList()
            }
            else -> emptyList()
        }.filter { it != canonical }
    }

    private suspend fun fetchAndParse(
        client: OkHttpClient,
        pageUrl: String,
        referer: String,
        ua: String,
        cookie: String?,
        identityHeaders: Map<String, String>,
    ): Outcome<MediaInfo> = withContext(Dispatchers.IO) {
        val request = try {
            val builder = Request.Builder()
                .url(pageUrl)
                .header("User-Agent", ua)
                .header(
                    "Accept",
                    "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
                )
                .header("Accept-Language", "en-US,en;q=0.9,ar;q=0.8")
                .header("Referer", referer)
            if (!cookie.isNullOrBlank()) builder.header("Cookie", cookie)
            builder.build()
        } catch (t: Throwable) {
            return@withContext Outcome.Failure(
                AppError.Engine(EngineErrorText.sanitize(t, "invalid $displayName request"))
            )
        }

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                return@withContext Outcome.Failure(AppError.Http(response.code))
            }
            val body = response.body
                ?: return@withContext Outcome.Failure(AppError.Engine("empty $displayName page"))
            val html = body.string().take(MAX_HTML_CHARS)
            if (isBlockedErrorPage(html)) {
                return@withContext Outcome.Failure(
                    AppError.Engine("$displayName returned a bot-check or login challenge page")
                )
            }
            val post = MetaMediaParser.parse(html)
            if (post.isEmpty) {
                return@withContext Outcome.Failure(
                    AppError.Engine(
                        "this $displayName post requires login or exposes no public media file " +
                            "(private, login-gated or expired)"
                    )
                )
            }

            val finalUrl = response.request.url.toString()
            val formats = post.items.mapIndexed { index, item ->
                if (item.isVideo) {
                    MediaFormat(
                        id = "$platformId-video-$index",
                        label = videoLabel(item.width, item.height),
                        mimeType = "video/mp4",
                        directUrl = item.url,
                        hasVideo = true,
                        // Progressive Meta MP4s carry both tracks.
                        hasAudio = true,
                        container = "mp4",
                        width = item.width,
                        height = item.height,
                        itemKey = item.url,
                        sourceUrl = finalUrl,
                        thumbnailUrl = item.thumbnailUrl ?: item.url,
                        headers = identityHeaders,
                    )
                } else {
                    val extension = extensionOf(item.url)
                    MediaFormat(
                        id = "$platformId-image-$index",
                        label = extension.uppercase(),
                        mimeType = imageMime(extension),
                        directUrl = item.url,
                        hasVideo = false,
                        hasAudio = false,
                        container = extension,
                        width = item.width,
                        height = item.height,
                        itemKey = item.url,
                        sourceUrl = finalUrl,
                        thumbnailUrl = item.thumbnailUrl ?: item.url,
                        headers = identityHeaders,
                    )
                }
            }

            Outcome.Success(
                MediaInfo(
                    platformId = platformId,
                    title = post.title ?: displayName,
                    sourceUrl = finalUrl,
                    thumbnailUrl = post.thumbnailUrl,
                    formats = withRealSizes(client, formats),
                    status = SupportStatus.EXPERIMENTAL,
                    limitation = if (post.fromFallbackScan) "$limitation [FALLBACK_SCAN]" else limitation,
                    extractor = platformId,
                )
            )
        }
    }

    /**
     * Fills the real byte size for the first few items, in parallel and with a
     * hard timeout, so a slow CDN never delays the picker. A missing size stays
     * null instead of being guessed.
     */
    private suspend fun withRealSizes(
        client: OkHttpClient,
        formats: List<MediaFormat>,
    ): List<MediaFormat> = coroutineScope {
        val probed = formats.mapIndexed { index, format ->
            async {
                if (index >= MAX_SIZE_PROBES || format.contentLength != null) {
                    format to false
                } else {
                    val probe = probeSize(client, format.directUrl, format.headers)
                    format.copy(contentLength = probe.length) to probe.dead
                }
            }
        }.awaitAll()
        // A CDN that already answers HTTP 416 to bytes=0-0 has an expired or
        // unusable signed URL (often the 1080p variant). Never offer or recommend
        // it: keep only live progressive links, falling back to all formats only
        // if every single probe failed.
        val alive = probed.filterNot { it.second }.map { it.first }
        alive.ifEmpty { probed.map { it.first } }
    }

    private data class SizeProbe(val length: Long?, val dead: Boolean)

    private suspend fun probeSize(
        client: OkHttpClient,
        url: String,
        headers: Map<String, String>,
    ): SizeProbe =
        withTimeoutOrNull(SIZE_PROBE_TIMEOUT_MS + 150L) {
            withContext(Dispatchers.IO) {
                runCatching {
                    // A range request reports the total size in Content-Range
                    // and works on CDNs that reject HEAD. The per-call timeout
                    // bounds even a stalled socket, so a dead CDN never blocks
                    // the picker.
                    val ua = headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value
                        ?: CRAWLER_USER_AGENT
                    val referer = headers.entries.firstOrNull { it.key.equals("Referer", true) }?.value
                    val request = Request.Builder()
                        .url(url)
                        .header("User-Agent", ua)
                        .header("Range", "bytes=0-0")
                        .apply { if (!referer.isNullOrBlank()) header("Referer", referer) }
                        .build()
                    client.newCall(request).also {
                        it.timeout().timeout(SIZE_PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                    }.execute().use { response ->
                        val length = response.header("Content-Range")
                            ?.substringAfterLast('/')
                            ?.toLongOrNull()
                            ?.takeIf { it > 0L }
                            ?: response.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0L }
                        SizeProbe(length, dead = response.code == 416 && length == null)
                    }
                }.getOrDefault(SizeProbe(null, false))
            }
        } ?: SizeProbe(null, false)

    private fun videoLabel(width: Int?, height: Int?): String {
        val shortest = listOfNotNull(width, height).filter { it > 0 }.minOrNull()
        return if (shortest != null) "${shortest}p" else "MP4"
    }

    private fun extensionOf(url: String): String {
        val path = url.substringBefore('?').substringBefore('#')
        val extension = path.substringAfterLast('.', "").lowercase()
        return extension.ifBlank { "jpg" }
    }

    private fun imageMime(extension: String): String = when (extension) {
        "png" -> "image/png"
        "webp" -> "image/webp"
        "avif" -> "image/avif"
        "gif" -> "image/gif"
        else -> "image/jpeg"
    }

    private fun isBlockedErrorPage(rawHtml: String): Boolean {
        val head = rawHtml.take(600).lowercase()
        if (head.contains("warning: target url returned error") || head.contains("title: just a moment...")) {
            return true
        }
        val title = Regex("<title[^>]*>([\\s\\S]*?)</title>", RegexOption.IGNORE_CASE)
            .find(rawHtml)?.groupValues?.getOrNull(1)?.lowercase().orEmpty()
        val phrases = listOf(
            "attention required! | cloudflare",
            "verify you are human",
            "performing security verification",
            "checking your browser before accessing",
            "just a moment...",
            "ddos protection by cloudflare",
            "you have been blocked",
        )
        if (phrases.any { title.contains(it) }) return true
        val visible = rawHtml
            .replace(Regex("<script[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<style[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<[^>]+>"), " ")
            .trim()
            .lowercase()
        return visible.length < 600 && phrases.any { visible.contains(it) }
    }

    companion object {
        /**
         * Meta serves its link-preview payload (the one with the full media
         * list) to this documented crawler identity. Browser identities get a
         * login wall instead, which is exactly why the old adapter saw nothing.
         */
        const val CRAWLER_USER_AGENT =
            "facebookexternalhit/1.1 (+http://www.facebook.com/externalhit_uatext.php)"
        private const val BROWSER_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36"

        private const val MAX_HTML_CHARS = 3 * 1024 * 1024
        private const val MAX_SIZE_PROBES = 4
        private const val SIZE_PROBE_TIMEOUT_MS = 650L
    }
}
