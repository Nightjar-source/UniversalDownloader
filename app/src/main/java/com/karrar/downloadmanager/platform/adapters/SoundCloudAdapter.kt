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
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/** One public SoundCloud transcoding advertised by the page's hydration data. */
data class SoundCloudTranscoding(
    val url: String,
    val protocol: String,
    val mimeType: String?,
    val quality: String?,
    val snipped: Boolean,
)

data class SoundCloudTrack(
    val id: String,
    val title: String,
    val user: String?,
    val durationMs: Long?,
    val artworkUrl: String?,
    val permalinkUrl: String?,
    val transcodings: List<SoundCloudTranscoding>,
)

/**
 * Extracts the public track metadata embedded in a SoundCloud page
 * (`window.__sc_hydration`). No account is read; tracks whose only streams are
 * Go+/snipped previews simply produce no progressive public stream and fall
 * through to the other extractors.
 */
object SoundCloudParser {
    private val HYDRATION = Regex(
        """window\.__sc_hydration\s*=\s*(\[.*?\]);""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parse(html: String): List<SoundCloudTrack> {
        val raw = HYDRATION.find(html)?.groupValues?.getOrNull(1) ?: return emptyList()
        val array = runCatching { json.parseToJsonElement(raw) as? JsonArray }.getOrNull()
            ?: return emptyList()
        val tracks = ArrayList<SoundCloudTrack>()
        array.forEach { element ->
            val entry = element as? JsonObject ?: return@forEach
            val hydratable = entry["hydratable"].stringOrNull()
            val data = entry["data"] as? JsonObject ?: return@forEach
            when (hydratable) {
                "sound", "track" -> data.toTrack()?.let { tracks += it }
                "playlist" -> {
                    val children = data["tracks"] as? JsonArray ?: return@forEach
                    children.forEach { child ->
                        (child as? JsonObject)?.toTrack()?.let { tracks += it }
                    }
                }
            }
        }
        return tracks.distinctBy { it.id }
    }

    private fun JsonObject.toTrack(): SoundCloudTrack? {
        val id = (this["id"].stringOrNull() ?: this["urn"].stringOrNull()) ?: return null
        val title = MediaText.title(this["title"].stringOrNull(), "")
        if (title.isBlank()) return null
        val media = this["media"] as? JsonObject
        val transcodingArray = media?.get("transcodings") as? JsonArray ?: JsonArray(emptyList())
        val transcodings = transcodingArray.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val url = obj["url"].stringOrNull()?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
                ?: return@mapNotNull null
            val format = obj["format"] as? JsonObject
            SoundCloudTranscoding(
                url = url,
                protocol = format?.get("protocol").stringOrNull().orEmpty().lowercase(),
                mimeType = format?.get("mime_type").stringOrNull(),
                quality = obj["quality"].stringOrNull(),
                snipped = (obj["snipped"] as? JsonPrimitive)?.contentOrNull == "true",
            )
        }
        val user = (this["user"] as? JsonObject)?.get("username").stringOrNull()
        return SoundCloudTrack(
            id = id,
            title = title,
            user = user,
            durationMs = this["duration"]?.jsonPrimitive?.content?.toLongOrNull()
                ?: this["full_duration"]?.jsonPrimitive?.content?.toLongOrNull(),
            artworkUrl = this["artwork_url"].stringOrNull() ?: this["avatar_url"].stringOrNull(),
            permalinkUrl = this["permalink_url"].stringOrNull(),
            transcodings = transcodings,
        )
    }

    private fun JsonElement?.stringOrNull(): String? = when (this) {
        is JsonPrimitive -> contentOrNull
        else -> null
    }
}

class SoundCloudAdapter : PlatformAdapter {
    override val platformId = "soundcloud"
    override val displayName = "SoundCloud"
    override val canonicalDomains: Set<String> = setOf("soundcloud.com")
    override val shortDomains: Set<String> = setOf("snd.sc")

    override fun canHandle(url: HttpUrl): Boolean {
        val host = url.host.lowercase()
        return host == "soundcloud.com" || host.endsWith(".soundcloud.com") ||
            host == "snd.sc" || host.endsWith(".snd.sc")
    }

    override fun capabilities() = PlatformCapabilities(
        platformId = platformId,
        displayName = displayName,
        status = SupportStatus.EXPERIMENTAL,
        supportsMetadata = true,
        supportsDirectDownload = true,
        extractionCapable = true,
        downloadCapable = true,
        limitation = "Public SoundCloud progressive streams only; Go+ / login-only tracks are not downloaded.",
        evidence = "Parses SoundCloud page hydration metadata and resolves its public progressive stream.",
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
                val html = client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@withContext Outcome.Failure(AppError.Http(response.code))
                    }
                    response.body?.string()?.take(MAX_HTML_CHARS)
                        ?: return@withContext Outcome.Failure(
                            AppError.Engine("empty SoundCloud page")
                        )
                }
                val tracks = SoundCloudParser.parse(html)
                if (tracks.isEmpty()) {
                    return@withContext Outcome.Failure(
                        AppError.Engine("SoundCloud page exposed no public audio")
                    )
                }
                val clientId = soundCloudClientId(html, client, identity.userAgent)
                    ?: return@withContext Outcome.Failure(
                        AppError.Engine("SoundCloud stream token was not available")
                    )
                val direct = resolveTracks(tracks, clientId, client, identity.userAgent, url.toString())
                if (direct.isEmpty()) {
                    return@withContext Outcome.Failure(
                        AppError.Engine("no public progressive SoundCloud stream was exposed")
                    )
                }
                val first = tracks.firstOrNull()
                val titlesById = tracks.associate { it.id to it.title }
                val formats = direct.mapIndexed { index, item ->
                    val trackTitle = titlesById[item.trackId]
                    val label = if (tracks.size > 1 && !trackTitle.isNullOrBlank()) {
                        "$trackTitle · ${item.qualityLabel}"
                    } else {
                        item.qualityLabel
                    }
                    MediaFormat(
                        id = "soundcloud-${item.trackId}-$index",
                        label = label,
                        mimeType = item.mimeType,
                        directUrl = item.resolvedUrl,
                        audioOnly = true,
                        bitrateKbps = if (item.qualityLabel == "MP3") 128 else null,
                        container = item.qualityLabel.lowercase()
                            .takeIf { it == "mp3" || it == "m4a" || it == "aac" },
                        hasVideo = false,
                        hasAudio = true,
                        headers = buildMap {
                            put("Referer", url.toString())
                            put("User-Agent", identity.userAgent)
                        },
                        itemKey = "soundcloud-${item.trackId}",
                        sourceUrl = url.toString(),
                    )
                }
                Outcome.Success(
                    MediaInfo(
                        platformId = platformId,
                        title = MediaText.title(first?.title, "SoundCloud"),
                        sourceUrl = url.toString(),
                        thumbnailUrl = first?.artworkUrl,
                        durationMs = first?.durationMs,
                        formats = formats,
                        status = SupportStatus.EXPERIMENTAL,
                        limitation = "Public progressive SoundCloud stream; Go+ / login-only tracks are not downloaded.",
                        uploader = first?.user,
                        extractor = "soundcloud-page",
                    )
                )
            } catch (t: Throwable) {
                Outcome.Failure(
                    AppError.Engine(EngineErrorText.sanitize(t, "SoundCloud extraction failed"))
                )
            }
        }

    /** Resolves each public progressive transcoding to its signed media URL. */
    private fun resolveTracks(
        tracks: List<SoundCloudTrack>,
        clientId: String,
        client: OkHttpClient,
        userAgent: String,
        pageUrl: String,
    ): List<ResolvedStream> {
        val out = ArrayList<ResolvedStream>()
        tracks.forEach { track ->
            val progressive = track.transcodings.filter {
                !it.snipped && it.protocol == "progressive" &&
                    (it.mimeType == null || it.mimeType.startsWith("audio/"))
            }
            progressive.forEach { transcoding ->
                val separator = if (transcoding.url.contains('?')) '&' else '?'
                val resolveUrl = "${transcoding.url}${separator}client_id=$clientId"
                val resolved = runCatching {
                    val req = Request.Builder()
                        .url(resolveUrl)
                        .header("User-Agent", userAgent)
                        .header("Accept", "application/json")
                        .header("Referer", pageUrl)
                        .build()
                    client.newCall(req).execute().use { response ->
                        if (!response.isSuccessful) return@use null
                        val text = response.body?.string().orEmpty()
                        val obj = runCatching {
                            Json.parseToJsonElement(text).jsonObject
                        }.getOrNull() ?: return@use null
                        (obj["url"] as? JsonPrimitive)?.contentOrNull
                            ?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
                    }
                }.getOrNull() ?: return@forEach
                val mime = transcoding.mimeType ?: "audio/mpeg"
                val container = when {
                    mime.contains("mpeg") || mime.contains("mp3") -> "mp3"
                    mime.contains("mp4") || mime.contains("m4a") || mime.contains("aac") -> "m4a"
                    mime.startsWith("audio/") -> mime.substringAfter('/').substringBefore(';')
                    else -> "mp3"
                }
                val label = container.uppercase()
                out += ResolvedStream(
                    trackId = track.id,
                    resolvedUrl = resolved,
                    qualityLabel = label,
                    mimeType = mime,
                )
            }
        }
        return out.distinctBy { it.resolvedUrl }
    }

    private data class ResolvedStream(
        val trackId: String,
        val resolvedUrl: String,
        val qualityLabel: String,
        val mimeType: String,
    )

    private fun soundCloudClientId(
        html: String,
        client: OkHttpClient,
        userAgent: String,
    ): String? {
        val now = System.currentTimeMillis()
        cachedClientId?.takeIf { now - cachedClientIdAt < CLIENT_ID_TTL_MS }?.let { return it }
        findClientId(html)?.let {
            cachedClientId = it
            cachedClientIdAt = now
            return it
        }
        val assets = SCRIPT_ASSET.findAll(html)
            .map { it.value }
            .distinct()
            .take(MAX_ASSETS_TO_SCAN)
            .toList()
        for (asset in assets) {
            val js = runCatching {
                val req = Request.Builder()
                    .url(asset)
                    .header("User-Agent", userAgent)
                    .header("Accept", "*/*")
                    .build()
                client.newCall(req).execute().use { response ->
                    if (!response.isSuccessful) null else response.body?.string()?.take(MAX_ASSET_CHARS)
                }
            }.getOrNull() ?: continue
            findClientId(js)?.let {
                cachedClientId = it
                cachedClientIdAt = now
                return it
            }
        }
        return null
    }

    private fun findClientId(text: String): String? =
        CLIENT_ID.find(text)?.groupValues?.getOrNull(1)
            ?: CLIENT_ID_ALT.find(text)?.groupValues?.getOrNull(1)

    private companion object {
        const val MAX_HTML_CHARS = 4 * 1024 * 1024
        const val MAX_ASSET_CHARS = 6 * 1024 * 1024
        const val MAX_ASSETS_TO_SCAN = 4
        const val CLIENT_ID_TTL_MS = 30 * 60 * 1000L

        val CLIENT_ID = Regex("""client_id\s*[:=]\s*["']([A-Za-z0-9]{32})["']""")
        val CLIENT_ID_ALT = Regex("""client_id=([A-Za-z0-9]{32})""")
        val SCRIPT_ASSET = Regex(
            """(?:https?:)?//a-v2\.sndcdn\.com/assets/[^"'\s<>]+\.js""",
        )

        @Volatile
        private var cachedClientId: String? = null

        @Volatile
        private var cachedClientIdAt: Long = 0L
    }
}
