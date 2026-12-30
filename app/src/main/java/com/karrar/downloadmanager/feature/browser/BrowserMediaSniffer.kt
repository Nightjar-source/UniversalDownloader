package com.karrar.downloadmanager.feature.browser

import com.karrar.downloadmanager.core.model.MediaFormat
import com.karrar.downloadmanager.core.model.MediaInfo
import com.karrar.downloadmanager.core.model.SupportStatus
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Turns a media request the in-app browser actually observed into a direct
 * download, with no extractor involved.
 *
 * This is the honest fallback for sites whose public page hides the media
 * behind a signed/session API (Douyin today): the WebView plays the video, so
 * the player's own `GET` already carries the real MP4 URL. Sniffing that
 * request yields the exact direct link the user asked for, while the normal
 * extractor still runs in parallel and wins whenever it is richer.
 *
 * Pure and synchronous so the WebView interception thread never blocks, and
 * unit-testable without an Android runtime.
 */
object BrowserMediaSniffer {

    /** Platform id used for sniffed results, so the UI can tell them apart. */
    const val PLATFORM_ID = "browser"

    /**
     * Segment/streaming fragments and assets that are never a downloadable item:
     * an item is a whole file, not one HLS/DASH chunk.
     */
    private val REJECT_SUFFIXES = listOf(
        ".ts", ".m4s", ".mpd", ".m3u8", ".vtt", ".srt",
        ".jpg", ".jpeg", ".png", ".webp", ".gif", ".svg", ".ico",
        ".css", ".js", ".json", ".html", ".woff", ".woff2", ".ttf",
    )

    /** Obvious UI/decoration/ad/tracker assets that are not the page's real media. */
    private val JUNK_MEDIA_HINTS = listOf(
        "sprite", "emoji", "emoticon", "sticker", "reaction", "favicon",
        "/icon", "icon_", "_icon", "logo", "avatar", "badge", "banner",
        "placeholder", "loading", "spinner", "preloader", "anim_", "lottie",
        "doubleclick", "googlesyndication", "adservice", "analytics",
        "/ads/", "/pixel", "1x1", "blank.mp4", "spacer.",
    )

    /** Whole-file media extensions mapped to the container and MIME type. */
    private val MEDIA_SUFFIXES: List<Triple<String, String, String>> = listOf(
        Triple(".mp4", "mp4", "video/mp4"),
        Triple(".m4v", "mp4", "video/mp4"),
        Triple(".mov", "mov", "video/quicktime"),
        Triple(".webm", "webm", "video/webm"),
        Triple(".mkv", "mkv", "video/x-matroska"),
        Triple(".flv", "flv", "video/x-flv"),
        Triple(".m4a", "m4a", "audio/mp4"),
        Triple(".mp3", "mp3", "audio/mpeg"),
        Triple(".aac", "aac", "audio/aac"),
        Triple(".ogg", "ogg", "audio/ogg"),
        Triple(".opus", "opus", "audio/ogg"),
        Triple(".wav", "wav", "audio/wav"),
    )

    /**
     * Douyin (and its CDN) serves the playable file from an extension-less
     * endpoint, so the query/path is the only signal.
     */
    private fun isExtensionlessMedia(host: String, path: String, query: String): Boolean {
        val h = host.lowercase()
        if (h.endsWith("douyinvod.com") || h.endsWith("douyincdn.com")) {
            return path.contains("/video/") || query.contains("video_id")
        }
        if (h.endsWith("snssdk.com") || h.endsWith("amemv.com") ||
            h.endsWith("iesdouyin.com") || h.endsWith("douyin.com")
        ) {
            return path.contains("/aweme/v1/play") || query.contains("video_id")
        }
        // Common signed media endpoints with no file extension.
        if (h.contains("googlevideo.com") && path.contains("videoplayback")) return true
        if (path.contains("videoplayback") && (query.contains("mime=video") || query.contains("mime=audio"))) return true
        // Extension-less CDN endpoints that declare their real MIME in the query
        // (Snapchat/TikTok-style media stores) are whole media files, not pages.
        if (query.contains("mime_type=video_mp4") || query.contains("mime_type=video_webm") ||
            query.contains("mime_type=video_quicktime")
        ) return true
        if (h.endsWith("sc-cdn.net") &&
            (query.contains("video") || path.contains("/mp4/"))
        ) return true
        return false
    }

    /**
     * @param rawUrl the URL the WebView requested
     * @param mimeType response MIME when known, otherwise null
     * @param pageUrl the page the request came from (used as Referer + source)
     * @param pageTitle visible page title, kept as the media title when present
     * @param userAgent the browser identity that made the request
     */
    fun sniff(
        rawUrl: String,
        mimeType: String?,
        pageUrl: String,
        pageTitle: String?,
        userAgent: String,
    ): MediaInfo? {
        if (!rawUrl.startsWith("http://") && !rawUrl.startsWith("https://")) return null
        if (rawUrl == pageUrl) return null
        val url = rawUrl.toHttpUrlOrNull() ?: return null

        val path = url.encodedPath.lowercase()
        val query = url.encodedQuery.orEmpty().lowercase()
        if (REJECT_SUFFIXES.any { path.endsWith(it) }) return null
        val fullLower = rawUrl.lowercase()
        if (JUNK_MEDIA_HINTS.any { fullLower.contains(it) }) return null
        // Range requests are how players stream one file; the URL is still the
        // whole file, so they are kept, never treated as fragments.

        val suffix = MEDIA_SUFFIXES.firstOrNull { (ext, _, _) -> path.endsWith(ext) }
        val declared = mimeType?.lowercase()?.takeIf { it.startsWith("video/") || it.startsWith("audio/") }

        val container: String
        val mime: String
        when {
            suffix != null -> {
                container = suffix.second
                mime = suffix.third
            }
            declared != null -> {
                // An explicit media MIME is trusted over a missing extension,
                // unless it is the HLS segment type.
                if (declared == "video/mp2t" || declared.contains("mpegurl")) return null
                container = declared.substringAfter('/')
                mime = declared
            }
            isExtensionlessMedia(url.host, path, query) -> {
                val hinted = queryMime(query)
                if (hinted != null) {
                    mime = hinted
                    container = when {
                        hinted.contains("webm") -> "webm"
                        hinted.contains("mp4") && hinted.startsWith("audio/") -> "m4a"
                        hinted.contains("mp4") -> "mp4"
                        hinted.contains("quicktime") -> "mov"
                        else -> hinted.substringAfter('/')
                    }
                } else {
                    container = when {
                        query.contains("mime_type=video_webm") -> "webm"
                        query.contains("mime_type=audio_mp4") -> "m4a"
                        else -> "mp4"
                    }
                    mime = when (container) {
                        "webm" -> "video/webm"
                        "m4a" -> "audio/mp4"
                        else -> "video/mp4"
                    }
                }
            }
            else -> return null
        }

        val title = pageTitle?.trim()?.takeIf { it.isNotEmpty() }
            ?.take(MAX_TITLE)
            ?: url.host

        val audioOnly = !mime.startsWith("video/")
        val format = MediaFormat(
            id = "sniffed-$container",
            label = container.uppercase(),
            mimeType = mime,
            directUrl = rawUrl,
            audioOnly = audioOnly,
            container = container,
            hasVideo = !audioOnly,
            hasAudio = true,
            headers = mapOf(
                "Referer" to pageUrl,
                "User-Agent" to userAgent,
                "Accept" to "*/*",
            ),
            sourceUrl = pageUrl,
            itemKey = pageUrl,
        )

        return MediaInfo(
            platformId = PLATFORM_ID,
            title = title,
            sourceUrl = pageUrl,
            formats = listOf(format),
            status = SupportStatus.EXPERIMENTAL,
            extractor = "browser",
        )
    }

    private fun queryMime(query: String): String? {
        val raw = Regex("""(?:^|[&?])mime=([^&]+)""")
            .find(query)?.groupValues?.getOrNull(1)
            ?: return null
        val decoded = runCatching { java.net.URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
            .lowercase()
            .substringBefore(';')
        return decoded.takeIf { it.startsWith("video/") || it.startsWith("audio/") }
    }

    private const val MAX_TITLE = 120
}
