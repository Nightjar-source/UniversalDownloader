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
import org.json.JSONArray
import org.json.JSONObject

/** URL helpers for the public Douyin share pages. Pure and unit-testable. */
object DouyinUrls {
    private val VIDEO_ID = Regex("""/(?:video|note)/(\d{6,})""")
    private val MODAL_ID = Regex("""[?&]modal_id=(\d{6,})""")

    fun isDouyin(host: String): Boolean {
        val h = host.lowercase()
        return h == "douyin.com" || h.endsWith(".douyin.com") ||
            h == "iesdouyin.com" || h.endsWith(".iesdouyin.com")
    }

    fun videoId(rawUrl: String): String? =
        VIDEO_ID.find(rawUrl)?.groupValues?.getOrNull(1)
            ?: MODAL_ID.find(rawUrl)?.groupValues?.getOrNull(1)

    fun sharePage(id: String): String = "https://www.iesdouyin.com/share/video/$id/"
}

/**
 * Douyin extractor with a browser-session fallback.
 *
 * Measured behaviour (Dec 2026): the detail endpoint
 * `www.douyin.com/aweme/v1/web/aweme/detail/` answers
 * `403 Blocked by ArgusSecurityPlugin Uifid Not Found` to plain HTTP clients,
 * and yt-dlp reports `Fresh cookies (not necessarily logged in) are needed`.
 * The public share page (`www.iesdouyin.com/share/video/<id>/`) still returns
 * `_ROUTER_DATA`, but its payload no longer carries `videoInfoRes`.
 *
 * So the primary path replays the cookies the in-app browser already holds
 * (any visit to douyin.com is enough — no login) against the detail endpoint,
 * and maps `video.bit_rate[]`/`play_addr` to direct MP4 links. The share-page
 * `_ROUTER_DATA` parser stays as a secondary fallback for older markup.
 */
class DouyinAdapter(
    /**
     * Cookies the in-app browser already holds for douyin.com. Douyin's web
     * detail API refuses unsigned requests (`Blocked by ArgusSecurityPlugin`),
     * but a real browser session — even a logged-out one, as yt-dlp documents —
     * is accepted. Reading the WebView jar replays that session without asking
     * the user to log in or paste cookies.
     */
    private val cookieHeader: () -> String? = { DouyinCookies.fromBrowser() },
) : PlatformAdapter {
    override val platformId = "douyin"
    override val displayName = "Douyin"
    override val canonicalDomains: Set<String> = setOf("douyin.com", "iesdouyin.com")
    override val shortDomains: Set<String> = setOf("v.douyin.com")

    override fun canHandle(url: HttpUrl): Boolean = DouyinUrls.isDouyin(url.host)

    override fun capabilities() = PlatformCapabilities(
        platformId = platformId,
        displayName = displayName,
        status = SupportStatus.EXPERIMENTAL,
        supportsMetadata = true,
        supportsDirectDownload = true,
        extractionCapable = true,
        downloadCapable = true,
        limitation = "Needs one visit to douyin.com in the in-app browser.",
        canonicalDomains = canonicalDomains,
        shortDomains = shortDomains,
    )

    override suspend fun resolve(url: HttpUrl, client: OkHttpClient): Outcome<MediaInfo> =
        withContext(Dispatchers.IO) {
            try {
                val resolved = if (DouyinUrls.videoId(url.toString()) != null) {
                    url.toString()
                } else {
                    followRedirects(url.toString(), client)
                }
                val id = DouyinUrls.videoId(resolved)
                    ?: return@withContext Outcome.Failure(
                        AppError.Engine("this Douyin link does not contain a video id")
                    )

                // Preferred path: the same web detail endpoint yt-dlp uses,
                // signed by the browser session the in-app browser has already
                // established. This exposes `aweme_detail` with the real
                // `bit_rate[]` variants for the direct MP4 links.
                val cookies = cookieHeader()?.trim()?.takeIf { it.isNotEmpty() }
                if (cookies != null) {
                    detailFromApi(id, client, cookies)?.let {
                        return@withContext Outcome.Success(it)
                    }
                }

                // Fallback: older share pages embed the item as `_ROUTER_DATA`.
                val share = DouyinUrls.sharePage(id)
                val request = Request.Builder()
                    .url(share)
                    .header("User-Agent", MOBILE_UA)
                    .header("Referer", "https://www.douyin.com/")
                    .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@withContext Outcome.Failure(AppError.Http(response.code))
                    }
                    val html = response.body?.string()?.take(MAX_HTML_CHARS)
                        ?: return@withContext Outcome.Failure(AppError.Engine("empty share page"))
                    val parsed = DouyinShareParser.parse(html, id)
                    if (parsed != null) return@withContext Outcome.Success(parsed)
                }
                Outcome.Failure(
                    AppError.Engine(
                        "Douyin needs a fresh browser session: open this link once in the in-app browser, then analyze it again"
                    )
                )
            } catch (t: Throwable) {
                Outcome.Failure(
                    AppError.Engine(EngineErrorText.sanitize(t, "Douyin extraction failed"))
                )
            }
        }

    private fun detailFromApi(id: String, client: OkHttpClient, cookies: String): MediaInfo? =
        try {
            val request = Request.Builder()
                .url(
                    "https://www.douyin.com/aweme/v1/web/aweme/detail/" +
                        "?aweme_id=$id&aid=6383&device_platform=webapp&cookie_enabled=true"
                )
                .header("User-Agent", DESKTOP_UA)
                .header("Referer", "https://www.douyin.com/")
                .header("Accept", "application/json, text/plain, */*")
                .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
                .header("Cookie", cookies)
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body?.string()?.take(MAX_JSON_CHARS) ?: return null
                DouyinShareParser.parseDetail(JSONObject(body), id)
            }
        } catch (t: Throwable) {
            null
        }

    private fun followRedirects(raw: String, client: OkHttpClient): String {
        val response = client.newCall(
            Request.Builder().url(raw).header("User-Agent", MOBILE_UA).get().build()
        ).execute()
        return response.use { it.request.url.toString() }
    }

    private companion object {
        const val MAX_HTML_CHARS = 2_000_000
        const val MAX_JSON_CHARS = 2_000_000
        const val MOBILE_UA =
            "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) " +
                "AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 " +
                "Mobile/15E148 Safari/604.1"
        const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    }
}

/**
 * Reads the douyin.com cookies the in-app browser already owns.
 *
 * `CookieManager` is backed by a process-wide cookie store and is safe to call
 * off the main thread. Any failure (no WebView data directory yet, a stubbed
 * JVM test) simply means "no session": the adapter then falls back to the
 * public share page instead of crashing.
 */
object DouyinCookies {
    private val HOSTS = listOf(
        "https://www.douyin.com",
        "https://www.iesdouyin.com",
        "https://m.douyin.com",
    )

    fun fromBrowser(): String? = try {
        val manager = android.webkit.CookieManager.getInstance()
        HOSTS.mapNotNull { host ->
            manager.getCookie(host)?.takeIf { it.isNotBlank() }
        }.joinToString("; ").takeIf { it.isNotBlank() }
    } catch (t: Throwable) {
        null
    }
}

/**
 * Parses the `window._ROUTER_DATA` payload of a Douyin share page. Kept as an
 * object so the URL rules stay testable without an Android runtime.
 */
object DouyinShareParser {
    private const val HEADER = "User-Agent"
    private const val UA_VALUE =
        "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) " +
            "AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 " +
            "Mobile/15E148 Safari/604.1"

    fun parse(html: String, id: String): MediaInfo? {
        val root = routerData(html) ?: return null
        val item = findItem(root) ?: return null
        return parseItem(item, id)
    }

    /** Reads the `aweme_detail` object returned by the signed web detail API. */
    fun parseDetail(json: JSONObject, id: String): MediaInfo? {
        val item = json.optJSONObject("aweme_detail") ?: return null
        return parseItem(item, id)
    }

    private fun parseItem(item: JSONObject, id: String): MediaInfo? {
        val video = item.optJSONObject("video")
        val cover = video?.optJSONObject("cover")?.urlList()?.firstOrNull()
            ?: item.optJSONObject("author")?.optJSONObject("avatar_thumb")
                ?.urlList()?.firstOrNull()

        val headers = mapOf(HEADER to UA_VALUE, "Referer" to "https://www.douyin.com/")
        val formats = LinkedHashMap<String, MediaFormat>()

        fun addVideo(
            playAddr: JSONObject?,
            bitrateKbps: Int?,
        ) {
            if (playAddr == null) return
            val url = playAddr.urlList().firstOrNull {
                it.startsWith("http://") || it.startsWith("https://")
            } ?: return
            if (formats.containsKey(url)) return
            val height = playAddr.optInt("height", 0).takeIf { it > 0 }
            val width = playAddr.optInt("width", 0).takeIf { it > 0 }
            val size = playAddr.optLong("data_size", 0L).takeIf { it > 0L }
            formats[url] = MediaFormat(
                id = url.substringAfter("video_id=", url).take(48),
                label = buildList {
                    // Portrait clips are named by their short side (1080p), never
                    // by the longest edge the playback JSON happens to report.
                    val quality = when {
                        width != null && height != null -> minOf(width, height)
                        height != null -> height
                        else -> null
                    }
                    quality?.let { add("${it}p") }
                    bitrateKbps?.let { add("${it}kbps") }
                    add("mp4")
                }.joinToString(" · "),
                mimeType = "video/mp4",
                width = width,
                height = height,
                contentLength = size,
                directUrl = url,
                bitrateKbps = bitrateKbps,
                container = "mp4",
                hasVideo = true,
                hasAudio = true,
                headers = headers,
            )
        }

        video?.optJSONArray("bit_rate")?.forEachObject { entry ->
            val bitrate = entry.optLong("bit_rate", 0L)
                .takeIf { it > 0L }
                ?.div(1000L)
                ?.toInt()
            addVideo(entry.optJSONObject("play_addr"), bitrate)
        }
        addVideo(video?.optJSONObject("play_addr"), null)

        item.optJSONArray("images")?.forEachObject { image ->
            val url = image.urlList().firstOrNull() ?: return@forEachObject
            if (formats.containsKey(url)) return@forEachObject
            val extension = url.substringBefore('?').substringAfterLast('.', "jpg")
            formats[url] = MediaFormat(
                id = "image-${formats.size}",
                label = extension.uppercase(),
                mimeType = when (extension.lowercase()) {
                    "png" -> "image/png"
                    "webp" -> "image/webp"
                    "gif" -> "image/gif"
                    else -> "image/jpeg"
                },
                directUrl = url,
                container = extension.lowercase(),
                hasVideo = false,
                hasAudio = false,
                headers = headers,
            )
        }

        if (formats.isEmpty()) return null

        val title = item.optString("desc")
            .takeIf { it.isNotBlank() }
            ?: "Douyin $id"
        val durationMs = video?.optLong("duration", 0L)?.takeIf { it > 0L }

        return MediaInfo(
            platformId = "douyin",
            title = title.take(200),
            sourceUrl = DouyinUrls.sharePage(id),
            thumbnailUrl = cover,
            durationMs = durationMs,
            formats = formats.values.toList(),
            status = SupportStatus.EXPERIMENTAL,
            uploader = item.optJSONObject("author")
                ?.optString("nickname")?.takeIf { it.isNotBlank() },
            extractor = "Douyin",
        )
    }

    private fun routerData(html: String): JSONObject? {
        val marker = html.indexOf("window._ROUTER_DATA")
        if (marker >= 0) {
            val brace = html.indexOf('{', marker)
            if (brace >= 0) {
                val end = matchingBrace(html, brace)
                if (end != null) {
                    return runCatching {
                        JSONObject(html.substring(brace, end + 1))
                    }.getOrNull()
                }
            }
        }
        // Older share pages embed URL-encoded RENDER_DATA instead.
        val render = html.indexOf("window.RENDER_DATA")
        if (render >= 0) {
            val value = html.substring(render)
                .substringAfter("=")
                .substringBefore("</script>")
                .trim()
                .removeSuffix(";")
            return runCatching {
                JSONObject(java.net.URLDecoder.decode(value, "UTF-8"))
            }.getOrNull()
        }
        return null
    }

    private fun findItem(root: JSONObject): JSONObject? {
        val loader = root.optJSONObject("loaderData") ?: return null
        val keys = loader.keys()
        while (keys.hasNext()) {
            val page = loader.optJSONObject(keys.next()) ?: continue
            val item = page.optJSONObject("videoInfoRes")
                ?.optJSONArray("item_list")
                ?.optJSONObject(0)
            if (item != null) return item
        }
        return null
    }

    private fun matchingBrace(text: String, open: Int): Int? {
        var depth = 0
        var inString = false
        var escaped = false
        for (index in open until text.length) {
            val char = text[index]
            if (inString) {
                when {
                    escaped -> escaped = false
                    char == '\\' -> escaped = true
                    char == '"' -> inString = false
                }
            } else {
                when (char) {
                    '"' -> inString = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) return index
                    }
                }
            }
        }
        return null
    }

    private fun JSONObject.urlList(): List<String> =
        optJSONArray("url_list")?.toStringList().orEmpty()

    private fun JSONArray.toList(): List<JSONObject> {
        val result = ArrayList<JSONObject>(length())
        for (index in 0 until length()) {
            optJSONObject(index)?.let { result += it }
        }
        return result
    }

    private fun JSONArray.toStringList(): List<String> {
        val result = ArrayList<String>(length())
        for (index in 0 until length()) {
            optString(index).takeIf { it.isNotBlank() }?.let { result += it }
        }
        return result
    }

    private fun JSONArray.forEachObject(block: (JSONObject) -> Unit) {
        for (index in 0 until length()) {
            optJSONObject(index)?.let(block)
        }
    }
}
