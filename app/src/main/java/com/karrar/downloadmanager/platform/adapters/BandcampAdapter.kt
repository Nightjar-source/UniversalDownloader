package com.karrar.downloadmanager.platform.adapters

import com.karrar.downloadmanager.core.model.AppError
import com.karrar.downloadmanager.core.model.MediaFormat
import com.karrar.downloadmanager.core.model.MediaInfo
import com.karrar.downloadmanager.core.model.MediaText
import com.karrar.downloadmanager.core.model.Outcome
import com.karrar.downloadmanager.core.model.PlatformCapabilities
import com.karrar.downloadmanager.core.model.SupportStatus
import com.karrar.downloadmanager.core.network.RequestIdentities
import com.karrar.downloadmanager.core.security.EngineErrorText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Public Bandcamp track/album metadata reader.
 *
 * Every track page embeds its playable stream map in the `data-tralbum`
 * attribute (`trackinfo[].file`). That map is the page's own public stream
 * URL (usually `mp3-128`), not a fabricated quality: only entries the page
 * literally exposes are returned. Purchased/lossless files that require the
 * buyer's account are never present in the public HTML and are never invented.
 */
object BandcampParser {
    private val TRALBUM_ATTR = Regex(
        """data-tralbum\s*=\s*(?:"([^"]*)"|'([^']*)')""",
        RegexOption.IGNORE_CASE,
    )
    private val OG_IMAGE = Regex(
        """<meta[^>]+(?:property|name)\s*=\s*["']og:image["'][^>]+content\s*=\s*["']([^"']+)["']""",
        RegexOption.IGNORE_CASE,
    )
    private val OG_TITLE = Regex(
        """<meta[^>]+(?:property|name)\s*=\s*["']og:title["'][^>]+content\s*=\s*["']([^"']+)["']""",
        RegexOption.IGNORE_CASE,
    )

    private data class StreamKind(
        val container: String,
        val mimeType: String,
        val bitrateKbps: Int?,
        val label: String,
    )

    private val STREAM_KINDS = mapOf(
        "mp3-128" to StreamKind("mp3", "audio/mpeg", 128, "MP3 · 128 kbps"),
        "mp3-320" to StreamKind("mp3", "audio/mpeg", 320, "MP3 · 320 kbps"),
        "mp3-v0" to StreamKind("mp3", "audio/mpeg", null, "MP3 · V0"),
        "aac-hi" to StreamKind("m4a", "audio/mp4", null, "M4A · AAC"),
        "flac" to StreamKind("flac", "audio/flac", null, "FLAC · Lossless"),
        "wav" to StreamKind("wav", "audio/wav", null, "WAV · Lossless"),
    )

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parse(html: String, pageUrl: String, userAgent: String? = null): MediaInfo? {
        val match = TRALBUM_ATTR.find(html) ?: return null
        val rawJson = match.groupValues[1].ifBlank { match.groupValues[2] }
        val decoded = MediaText.decode(rawJson)
        val root = runCatching { json.parseToJsonElement(decoded).jsonObject }.getOrNull() ?: return null
        val trackInfo = root["trackinfo"] as? JsonArray ?: return null
        val tracks = trackInfo.mapNotNull { it as? JsonObject }
        if (tracks.isEmpty()) return null

        val multiple = tracks.size > 1
        val formats = ArrayList<MediaFormat>()
        val baseHeaders = buildMap {
            put("Referer", pageUrl)
            if (!userAgent.isNullOrBlank()) put("User-Agent", userAgent)
        }

        tracks.forEachIndexed { index, track ->
            val trackId = track["id"].primitiveText()?.takeIf { it.isNotBlank() } ?: index.toString()
            val trackTitle = MediaText.title(track["title"].primitiveText(), "")
            val link = track["title_link"].primitiveText()?.let { resolveUrl(pageUrl, it) } ?: pageUrl
            val files = track["file"] as? JsonObject ?: return@forEachIndexed
            files.entries.forEach { (key, value) ->
                val url = value.primitiveText()?.let { resolveMediaUrl(it) } ?: return@forEach
                val kind = STREAM_KINDS[key.lowercase()] ?: return@forEach
                val display = if (multiple && trackTitle.isNotBlank()) {
                    "$trackTitle · ${kind.label}"
                } else {
                    kind.label
                }
                formats += MediaFormat(
                    id = "bandcamp-$trackId-$key",
                    label = display,
                    mimeType = kind.mimeType,
                    directUrl = url,
                    audioOnly = true,
                    bitrateKbps = kind.bitrateKbps,
                    container = kind.container,
                    hasVideo = false,
                    hasAudio = true,
                    headers = baseHeaders,
                    itemKey = "bandcamp-$trackId",
                    sourceUrl = link,
                )
            }
        }
        if (formats.isEmpty()) return null

        val current = root["current"] as? JsonObject
        val pageTitle = current?.get("title").primitiveText()
            ?: OG_TITLE.find(html)?.groupValues?.getOrNull(1)?.let { MediaText.decode(it) }
            ?: tracks.firstOrNull()?.get("title").primitiveText()
            ?: "Bandcamp"
        val uploader = root["artist"].primitiveText()
            ?: root["band_name"].primitiveText()
        val durationSec = if (tracks.size == 1) tracks.firstOrNull()?.get("duration")?.primitiveDouble() else null
        val thumbnail = OG_IMAGE.find(html)?.groupValues?.getOrNull(1)?.let { MediaText.decode(it) }
        val artist = uploader?.takeIf { it.isNotBlank() }?.let { MediaText.decode(it) }

        return MediaInfo(
            platformId = "bandcamp",
            title = MediaText.title(pageTitle, "Bandcamp"),
            sourceUrl = pageUrl,
            thumbnailUrl = thumbnail,
            durationMs = durationSec?.takeIf { it > 0 }?.let { (it * 1000).toLong() },
            formats = formats,
            status = SupportStatus.EXPERIMENTAL,
            limitation = "Public Bandcamp page streams only; no account, purchase or DRM handling.",
            uploader = artist,
            extractor = "bandcamp-page",
        )
    }

    private fun JsonElement?.primitiveText(): String? = when (this) {
        is JsonPrimitive -> contentOrNull ?: booleanOrNull?.toString() ?: doubleOrNull?.toString()
        else -> null
    }

    private fun JsonElement?.primitiveDouble(): Double? = when (this) {
        is JsonPrimitive -> doubleOrNull ?: contentOrNull?.toDoubleOrNull()
        else -> null
    }

    private fun resolveMediaUrl(raw: String): String? {
        val value = MediaText.decode(raw).trim()
        return when {
            value.startsWith("https://") || value.startsWith("http://") -> value
            value.startsWith("//") -> "https:$value"
            else -> null
        }
    }

    private fun resolveUrl(base: String, raw: String): String = when {
        raw.startsWith("http://") || raw.startsWith("https://") -> raw
        raw.startsWith("/") -> runCatching {
            val parsed = base.toHttpUrl()
            parsed.newBuilder().encodedPath(raw).build().toString()
        }.getOrDefault(base)
        else -> base
    }
}

private typealias JsonElement = kotlinx.serialization.json.JsonElement

class BandcampAdapter : PlatformAdapter {
    override val platformId = "bandcamp"
    override val displayName = "Bandcamp"
    override val canonicalDomains: Set<String> = setOf("bandcamp.com")
    override val shortDomains: Set<String> = setOf("bandcamp.com")

    override fun canHandle(url: HttpUrl): Boolean {
        val host = url.host.lowercase()
        return host == "bandcamp.com" || host.endsWith(".bandcamp.com")
    }

    override fun capabilities() = PlatformCapabilities(
        platformId = platformId,
        displayName = displayName,
        status = SupportStatus.EXPERIMENTAL,
        supportsMetadata = true,
        supportsDirectDownload = true,
        extractionCapable = true,
        downloadCapable = true,
        limitation = "Reads public Bandcamp page streams; purchased files require the buyer's account.",
        evidence = "Parses Bandcamp's public data-tralbum track stream map.",
        canonicalDomains = canonicalDomains,
        shortDomains = shortDomains,
    )

    override suspend fun resolve(url: HttpUrl, client: OkHttpClient): Outcome<MediaInfo> =
        withContext(Dispatchers.IO) {
            try {
                val identity = RequestIdentities.forHost(url.host)
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", identity.userAgent)
                    .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", identity.acceptLanguage)
                    .apply {
                        identity.extraHeaders.forEach { (name, value) -> header(name, value) }
                    }
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@withContext Outcome.Failure(AppError.Http(response.code))
                    }
                    val body = response.body
                        ?: return@withContext Outcome.Failure(AppError.Engine("empty Bandcamp page"))
                    val html = body.string().take(MAX_HTML_CHARS)
                    val info = BandcampParser.parse(html, url.toString(), identity.userAgent)
                    if (info == null) {
                        Outcome.Failure(
                            AppError.Engine("no public audio was exposed by this Bandcamp page")
                        )
                    } else {
                        Outcome.Success(info)
                    }
                }
            } catch (t: Throwable) {
                Outcome.Failure(
                    AppError.Engine(EngineErrorText.sanitize(t, "Bandcamp extraction failed"))
                )
            }
        }

    private companion object {
        const val MAX_HTML_CHARS = 3 * 1024 * 1024
    }
}
