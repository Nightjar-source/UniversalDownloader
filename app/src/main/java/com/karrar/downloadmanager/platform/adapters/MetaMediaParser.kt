package com.karrar.downloadmanager.platform.adapters

/** One real media entry found on an Instagram or Threads post. */
data class MetaMediaItem(
    val isVideo: Boolean,
    val url: String,
    val width: Int? = null,
    val height: Int? = null,
    /** This item's own preview: the image itself, or a video's first frame. */
    val thumbnailUrl: String? = null,
)

data class MetaPost(
    val title: String?,
    val thumbnailUrl: String?,
    val items: List<MetaMediaItem>,
    /** True when items came from last-resort URL scanning rather than structured post JSON. */
    val fromFallbackScan: Boolean = false,
) {
    val isEmpty: Boolean get() = items.isEmpty()
}

/**
 * Reads the media a public Instagram or Threads post actually exposes.
 *
 * Both products ship the same server-rendered payload shape, so one parser
 * serves both:
 *
 *  - `carousel_media` is the authoritative, ordered media list of a post
 *    (a mixed image/video carousel is fully enumerated);
 *  - `video_versions[type=101]` is the progressive MP4 (video + audio);
 *  - `image_versions2.candidates[0]` is the largest real image variant;
 *  - `original_width` / `original_height` are the true pixel dimensions, so no
 *    quality tier is ever invented;
 *  - `og:title` / `og:image` give the caption title and poster.
 *
 * Pages without that structured payload (plain share pages, login walls) fall
 * back to a filtered URL scan so a real CDN file is still found, while profile
 * pictures, sprites and UI assets are rejected.
 *
 * Pure function: no network, no Android types, unit tested.
 */
object MetaMediaParser {

    private val META_TAG = Regex("""<meta\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val ATTR = Regex(
        """([A-Za-z_:][-A-Za-z0-9_:.]*)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'>]+))"""
    )
    private val TITLE_TAG = Regex(
        """<title[^>]*>(.*?)</title>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val ABSOLUTE_URL = Regex("""https?://[^"'\s\\<>]+""", RegexOption.IGNORE_CASE)
    private val NUMERIC_ENTITY = Regex("""&#(x?[0-9A-Fa-f]+);""")

    private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "avif", "gif")
    private val VIDEO_EXTENSIONS = setOf("mp4", "m4v", "mov", "webm")
    private const val MAX_CANDIDATES = 60
    private const val MAIN_POST_WINDOW_CHARS = 80_000

    fun parse(html: String): MetaPost {
        val decoded = decode(html)
        var title = metaContent(decoded, "og:title")?.let(::decodeEntities)
            ?: metaContent(decoded, "twitter:title")?.let(::decodeEntities)
            ?: TITLE_TAG.find(decoded)?.groupValues?.getOrNull(1)?.let(::decodeEntities)
        val ogImage = metaContent(decoded, "og:image")?.let(::cleanUrl)
            ?: metaContent(decoded, "twitter:image")?.let(::cleanUrl)
        if (title.isNullOrBlank() || title == "Instagram" || title == "Facebook") {
            title = extractContextCaptionOrOwner(html) ?: title
        }

        val found = LinkedHashMap<String, MetaMediaItem>()

        // 0) Instagram embed payload: contextJSON contains GraphQL shortcode_media
        // with the real video_url/display_url. This is the most reliable public
        // source for Instagram posts/reels when the normal page is login/JS-gated.
        parseInstagramContextJson(html, found)

        // 1) Structured carousel: the exact, ordered list of post media.
        val carousel = findArray(decoded, "carousel_media")?.first
        if (carousel != null) {
            splitObjects(carousel).forEach { node ->
                val video = bestVideo(node)
                val originalWidth = intField(node, "original_width")
                val originalHeight = intField(node, "original_height")
                if (video.url != null) {
                    found.putIfAbsent(
                        video.url,
                        MetaMediaItem(
                            isVideo = true,
                            url = video.url,
                            width = video.width ?: originalWidth,
                            height = video.height ?: originalHeight,
                            thumbnailUrl = bestImageUrl(node),
                        ),
                    )
                } else {
                    bestImageUrl(node)?.let { imageUrl ->
                        found.putIfAbsent(
                            imageUrl,
                            MetaMediaItem(
                                isVideo = false,
                                url = imageUrl,
                                width = originalWidth,
                                height = originalHeight,
                                thumbnailUrl = imageUrl,
                            ),
                        )
                    }
                }
            }
        }

        // 2) Single video or single image post. The main media object is the
        // first one in the payload, so the search is anchored on its real
        // dimensions; that keeps a related post's video from being picked.
        // Meta emits `original_height` before `original_width`, so the anchor
        // is whichever comes first, never just the width key.
        if (found.isEmpty()) {
            val anchor = listOf(
                decoded.indexOf("\"original_width\""),
                decoded.indexOf("\"original_height\""),
            ).filter { it >= 0 }.minOrNull()
                ?: listOf(
                    decoded.indexOf("\"video_versions\":["),
                    decoded.indexOf("\"image_versions2\":{"),
                ).filter { it >= 0 }.minOrNull()
            val start = anchor ?: 0
            // The main post's media object comes first in the document. The
            // window stops before the next post's media payload so a related
            // suggestion's video can never be mistaken for this post's file.
            val firstImage = decoded.indexOf("\"image_versions2\":{", start)
            val firstVideo = decoded.indexOf("\"video_versions\":[", start)
            var end = minOf(decoded.length, start + MAIN_POST_WINDOW_CHARS)
            if (firstImage >= 0) {
                decoded.indexOf("\"image_versions2\":{", firstImage + 1)
                    .takeIf { it >= 0 }?.let { end = minOf(end, it) }
            }
            if (firstVideo >= 0) {
                decoded.indexOf("\"video_versions\":[", firstVideo + 1)
                    .takeIf { it >= 0 }?.let { end = minOf(end, it) }
            }
            val window = decoded.substring(start, end.coerceAtLeast(start))
            val video = bestVideo(window)
            val originalWidth = intField(window, "original_width")
            val originalHeight = intField(window, "original_height")
            if (video.url != null) {
                found[video.url] = MetaMediaItem(
                    isVideo = true,
                    url = video.url,
                    width = video.width ?: originalWidth,
                    height = video.height ?: originalHeight,
                    thumbnailUrl = bestImageUrl(window),
                )
            } else {
                val imageIndex = window.indexOf("\"image_versions2\":{")
                if (imageIndex >= 0) {
                    val candidates = findArray(window, "candidates", imageIndex)?.first
                    val imageUrl = candidates?.let { stringField(it, "url") }
                    if (imageUrl != null) {
                        found[imageUrl] = MetaMediaItem(
                            isVideo = false,
                            url = imageUrl,
                            width = originalWidth,
                            height = originalHeight,
                            thumbnailUrl = imageUrl,
                        )
                    }
                }
            }
        }

        // 3) Facebook public video fields (hd_src/sd_src/playable_url).
        if (found.isEmpty() || found.values.none { it.isVideo }) {
            scanFacebookVideoFields(decoded, found)
        }

        val cleanTitle = title
            ?.let { rawTitle ->
                if (rawTitle.contains("\\u") || rawTitle.contains("\\n") || rawTitle.contains("\\r")) {
                    decodeJsJsonString(rawTitle).replace(Regex("[\\r\\n]+"), " ")
                } else rawTitle
            }
            ?.let(::decodeEntities)
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            ?.takeIf { it.isNotBlank() && it != "Instagram" && it != "Facebook" }

        val isLoginGatedStory = cleanTitle != null &&
            cleanTitle.contains("watch this story", ignoreCase = true) &&
            cleanTitle.contains("before it disappears", ignoreCase = true)

        // 4) Last resort: filtered URL scan of the page (NEVER for login-gated story placeholders,
        //    whose only og:image is the author's profile picture).
        var usedFallbackScan = false
        if (found.isEmpty() && !isLoginGatedStory) {
            usedFallbackScan = true
            scanUrls(decoded, found)
        }

        return MetaPost(
            title = cleanTitle,
            thumbnailUrl = if (isLoginGatedStory) null else (ogImage ?: found.values.firstOrNull()?.thumbnailUrl ?: found.keys.firstOrNull()),
            items = found.values.toList(),
            fromFallbackScan = usedFallbackScan,
        )
    }

    // -------------------------------------------------------- instagram embed

    /**
     * Instagram embed pages expose `contextJSON":"{...}"` (a JSON string literal)
     * containing GraphQL `shortcode_media`. This is public and includes the real
     * MP4 URL for non-copyright-blocked videos and all image URLs for sidecars.
     */
    private fun parseInstagramContextJson(html: String, found: MutableMap<String, MetaMediaItem>) {
        val raw = extractJsonStringLiteral(html, "\"contextJSON\"") ?: return
        val unescaped = decodeJsJsonString(raw)
        val nodeStart = unescaped.indexOf("\"shortcode_media\"")
        if (nodeStart < 0) return
        // Parse a focused window around shortcode_media to avoid scanning megabytes.
        val windowStart = (nodeStart - 2000).coerceAtLeast(0)
        val window = unescaped.substring(windowStart)
        val mediaObjIndex = window.indexOf("\"shortcode_media\"")
        if (mediaObjIndex < 0) return
        val brace = window.indexOf('{', mediaObjIndex)
        if (brace < 0) return
        val mediaObj = sliceBalanced(window, brace, '{', '}') ?: return

        val typename = stringField(mediaObj, "__typename")
        val isVideo = boolField(mediaObj, "is_video") == true || typename == "GraphVideo" || typename == "XDTGraphVideo"
        val owner = extractOwnerUsername(mediaObj)
        val caption = extractCaption(mediaObj)
        val width = intField(mediaObj, "original_width") ?: dimField(mediaObj, "width")
        val height = intField(mediaObj, "original_height") ?: dimField(mediaObj, "height")
        val displayUrl = stringField(mediaObj, "display_url") ?: stringField(mediaObj, "thumbnail_src")
        val videoUrl = stringField(mediaObj, "video_url")

        // Sidecar (carousel)
        if (typename == "GraphSidecar" || typename == "XDTGraphSidecar") {
            val sidecarIdx = mediaObj.indexOf("\"edge_sidecar_to_children\"")
            val edgesArray = if (sidecarIdx >= 0) findArray(mediaObj, "edges", sidecarIdx)?.first else null
            if (edgesArray != null) {
                splitObjects(edgesArray).forEach { edge ->
                    val node = extractNestedNode(edge) ?: edge
                    val nodeVideo = stringField(node, "video_url")
                    val nodeDisplay = stringField(node, "display_url") ?: bestImageUrl(node)
                    val nodeIsVideo = boolField(node, "is_video") == true || nodeVideo != null
                    val nw = intField(node, "original_width") ?: dimField(node, "width")
                    val nh = intField(node, "original_height") ?: dimField(node, "height")
                    if (nodeIsVideo && nodeVideo != null) {
                        val clean = cleanUrl(nodeVideo) ?: return@forEach
                        if (looksLikePostVideo(clean) || isMetaCdn(clean.lowercase())) {
                            found.putIfAbsent(clean, MetaMediaItem(true, clean, nw, nh, cleanUrl(nodeDisplay ?: "")))
                        }
                    } else if (nodeDisplay != null) {
                        val clean = cleanUrl(nodeDisplay ?: "") ?: return@forEach
                        if (looksLikePostImage(clean) || isMetaCdn(clean.lowercase())) {
                            found.putIfAbsent(clean, MetaMediaItem(false, clean, nw, nh, clean))
                        }
                    }
                }
            }
            // If sidecar parsing yielded nothing, fall through to single-media logic.
            if (found.isNotEmpty()) return
        }

        if (isVideo && videoUrl != null) {
            val cleanVideo = cleanUrl(videoUrl)
            if (cleanVideo != null) {
                found.putIfAbsent(
                    cleanVideo,
                    MetaMediaItem(true, cleanVideo, width, height, cleanUrl(displayUrl ?: "")),
                )
            }
        } else if (!isVideo && displayUrl != null) {
            val cleanImage = cleanUrl(displayUrl ?: "")
            if (cleanImage != null && looksLikePostImage(cleanImage)) {
                found.putIfAbsent(
                    cleanImage,
                    MetaMediaItem(false, cleanImage, width, height, cleanImage),
                )
            }
        } else if (displayUrl != null && found.isEmpty()) {
            // Fallback: treat as image post.
            val cleanImage = cleanUrl(displayUrl ?: "")
            if (cleanImage != null && looksLikePostImage(cleanImage)) {
                found.putIfAbsent(cleanImage, MetaMediaItem(false, cleanImage, width, height, cleanImage))
            }
        }

        // Keep caption/owner out of found map; title resolution happens in parse().
        // (caption is used by title fallback below via context.)
        if (found.isNotEmpty() && caption != null) {
            // no-op: title handled by caller; we only needed media
        }
        if (owner != null) {
            // no-op
        }
    }

    private fun extractNestedNode(edge: String): String? {
        val nodeIdx = edge.indexOf("\"node\"")
        if (nodeIdx < 0) return null
        val brace = edge.indexOf('{', nodeIdx)
        if (brace < 0) return null
        return sliceBalanced(edge, brace, '{', '}')
    }

    private fun extractOwnerUsername(mediaObj: String): String? {
        val ownerIdx = mediaObj.indexOf("\"owner\"")
        if (ownerIdx < 0) return null
        val brace = mediaObj.indexOf('{', ownerIdx)
        if (brace < 0) return null
        val owner = sliceBalanced(mediaObj, brace, '{', '}') ?: return null
        return stringField(owner, "username")
    }

    private fun extractCaption(mediaObj: String): String? {
        // edge_media_to_caption.edges[0].node.text
        val capIdx = mediaObj.indexOf("\"edge_media_to_caption\"")
        if (capIdx < 0) return null
        val window = mediaObj.substring(capIdx, minOf(mediaObj.length, capIdx + 8000))
        return stringField(window, "text")
    }

    private fun extractContextCaptionOrOwner(html: String): String? {
        val raw = extractJsonStringLiteral(html, "\"contextJSON\"") ?: return null
        val unescaped = decodeJsJsonString(raw)
        val nodeStart = unescaped.indexOf("\"shortcode_media\"")
        if (nodeStart < 0) return null
        val brace = unescaped.indexOf('{', nodeStart)
        if (brace < 0) return null
        val mediaObj = sliceBalanced(unescaped, brace, '{', '}') ?: return null
        val caption = extractCaption(mediaObj)?.trim()?.takeIf { it.isNotBlank() }
        if (!caption.isNullOrBlank()) {
            return caption.lineSequence().firstOrNull()?.trim()?.take(120)
        }
        val owner = extractOwnerUsername(mediaObj)?.trim()?.takeIf { it.isNotBlank() }
        return owner?.let { "@$it" }
    }

    private fun dimField(text: String, key: String): Int? {
        val dimsIdx = text.indexOf("\"dimensions\"")
        if (dimsIdx < 0) return null
        val brace = text.indexOf('{', dimsIdx)
        if (brace < 0) return null
        val dims = sliceBalanced(text, brace, '{', '}') ?: return null
        return intField(dims, key)
    }

    private fun boolField(text: String, key: String): Boolean? {
        val token = "\"$key\":"
        val index = text.indexOf(token)
        if (index < 0) return null
        val tail = text.substring(index + token.length, minOf(text.length, index + token.length + 20)).trimStart()
        return when {
            tail.startsWith("true") -> true
            tail.startsWith("false") -> false
            else -> null
        }
    }

    /**
     * Extracts the raw value of a JSON string field (`"key":"..."`) without
     * JSON-decoding it; returns the escaped content.
     */
    private fun extractJsonStringLiteral(text: String, keyToken: String): String? {
        val idx = text.indexOf(keyToken)
        if (idx < 0) return null
        val colon = text.indexOf(':', idx + keyToken.length)
        if (colon < 0) return null
        var i = colon + 1
        while (i < text.length && text[i].isWhitespace()) i++
        if (i >= text.length || text[i] != '"') return null
        i++
        val out = StringBuilder()
        var escaped = false
        while (i < text.length) {
            val c = text[i]
            if (escaped) {
                out.append('\\')
                out.append(c)
                escaped = false
            } else if (c == '\\') {
                escaped = true
            } else if (c == '"') {
                return out.toString()
            } else {
                out.append(c)
            }
            i++
        }
        return null
    }

    /** Decodes a JS/JSON-escaped string content (without surrounding quotes). */
    private fun decodeJsJsonString(raw: String): String {
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c != '\\') {
                sb.append(c)
                i++
                continue
            }
            if (i + 1 >= raw.length) {
                sb.append(c)
                break
            }
            val n = raw[i + 1]
            when (n) {
                '"', '\\', '/' -> {
                    sb.append(n)
                    i += 2
                }
                'u' -> {
                    if (i + 5 < raw.length) {
                        val hex = raw.substring(i + 2, i + 6)
                        val code = hex.toIntOrNull(16)
                        if (code != null) {
                            sb.append(code.toChar())
                            i += 6
                        } else {
                            sb.append(n)
                            i += 2
                        }
                    } else {
                        sb.append(n)
                        i += 2
                    }
                }
                'n' -> { sb.append('\n'); i += 2 }
                'r' -> { sb.append('\r'); i += 2 }
                't' -> { sb.append('\t'); i += 2 }
                'b' -> { sb.append('\b'); i += 2 }
                'f' -> { sb.append('\u000c'); i += 2 }
                else -> {
                    sb.append(n)
                    i += 2
                }
            }
        }
        return sb.toString()
    }

    // --------------------------------------------------------- facebook fields

    private fun scanFacebookVideoFields(decoded: String, found: MutableMap<String, MetaMediaItem>) {
        // Facebook plugin/embed pages expose hd_src/sd_src; some pages expose
        // playable_url_quality_hd/playable_url/browser_native_hd_url.
        val candidates = linkedSetOf<Pair<String, String>>()
        fun add(label: String, value: String?) {
            val clean = cleanUrl(value ?: return) ?: return
            if (clean.contains(".mp4", ignoreCase = true) || clean.contains("video", ignoreCase = true)) {
                candidates += label to clean
            }
        }
        for (key in listOf("hd_src", "browser_native_hd_url", "playable_url_quality_hd", "playable_url")) {
            add(key, stringField(decoded, key))
        }
        add("sd_src", stringField(decoded, "sd_src"))
        add("browser_native_sd_url", stringField(decoded, "browser_native_sd_url"))
        add("playable_url_quality_sd", stringField(decoded, "playable_url_quality_sd"))

        // og:video meta
        metaContent(decoded, "og:video")?.let { add("og:video", it) }
        metaContent(decoded, "og:video:url")?.let { add("og:video:url", it) }
        metaContent(decoded, "og:video:secure_url")?.let { add("og:video:secure_url", it) }

        // Prefer HD over SD.
        val ordered = candidates.sortedBy { (label, _) ->
            when {
                label.contains("hd", ignoreCase = true) -> 0
                label.contains("sd", ignoreCase = true) -> 2
                else -> 1
            }
        }
        ordered.forEach { (_, url) ->
            if (found.containsKey(url)) return@forEach
            val isMeta = isMetaCdn(url.lowercase()) || url.contains("fbcdn.net", ignoreCase = true)
            if (!isMeta && !looksLikePostVideo(url)) return@forEach
            found.putIfAbsent(
                url,
                MetaMediaItem(
                    isVideo = true,
                    url = url,
                    width = null,
                    height = null,
                    thumbnailUrl = metaContent(decoded, "og:image")?.let(::cleanUrl),
                ),
            )
        }
    }

    // ---------------------------------------------------------------- scanning

    private fun scanUrls(decoded: String, found: MutableMap<String, MetaMediaItem>) {
        // Open Graph media first so the primary file keeps its position.
        META_TAG.findAll(decoded).forEach { tag ->
            val attrs = attributes(tag.value)
            val key = (attrs["property"] ?: attrs["name"])?.lowercase() ?: return@forEach
            val content = attrs["content"] ?: return@forEach
            when (key) {
                "og:video", "og:video:url", "og:video:secure_url",
                "twitter:player:stream" -> addScanned(found, content, requireVideo = true)
                "og:image", "og:image:url", "og:image:secure_url",
                "twitter:image", "twitter:image:src" -> addScanned(
                    found,
                    content,
                    requireVideo = false,
                )
            }
        }
        ABSOLUTE_URL.findAll(decoded).forEach { match ->
            if (found.size >= MAX_CANDIDATES) return@forEach
            val raw = match.value.trimEnd(',', ')', ']', '}', ';')
            val extension = extensionOf(raw) ?: return@forEach
            addScanned(
                found,
                raw,
                requireVideo = extension in VIDEO_EXTENSIONS,
            )
        }
    }

    private fun addScanned(
        target: MutableMap<String, MetaMediaItem>,
        raw: String,
        requireVideo: Boolean,
    ) {
        if (target.size >= MAX_CANDIDATES) return
        val url = cleanUrl(raw) ?: return
        val extension = extensionOf(url) ?: return
        val isVideo = extension in VIDEO_EXTENSIONS
        if (requireVideo != isVideo) return
        // Page previews still go through the same post-media filter, so a
        // profile picture or UI asset can never become a download.
        val allowed = if (isVideo) looksLikePostVideo(url) else looksLikePostImage(url)
        if (!allowed) return
        target.putIfAbsent(url, MetaMediaItem(isVideo = isVideo, url = url))
    }

    private fun looksLikePostVideo(url: String): Boolean {
        val u = url.lowercase()
        if (!isMetaCdn(u)) return false
        val blocked = listOf(
            "profile_pic", "avatar", "sprite", "emoji", "static", "rsrc.php",
            "favicon", "icon",
        )
        return blocked.none { u.contains(it) }
    }

    private fun looksLikePostImage(url: String): Boolean {
        val u = url.lowercase()
        if (!isMetaCdn(u)) return false
        val blocked = listOf(
            "profile_pic", "avatar", "sprite", "emoji", "static", "rsrc.php",
            "favicon", "icon", "logo", "badge", "button", "sticker",
            "s150x150", "s320x320", "p150x150", "p320x320",
            // Instagram profile avatars live under the -19 media path.
            "t51.2885-19", "t51.82787-19",
        )
        if (blocked.any { u.contains(it) }) return false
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

    // ------------------------------------------------------------- json helpers

    private class VideoChoice(val url: String?, val width: Int?, val height: Int?)

    private fun bestVideo(text: String): VideoChoice {
        val array = findArray(text, "video_versions")?.first
            ?: return VideoChoice(null, null, null)
        val versions = splitObjects(array)
        if (versions.isEmpty()) return VideoChoice(null, null, null)
        // type 101 is the progressive MP4 that carries both tracks.
        val chosen = versions.firstOrNull { intField(it, "type") == 101 } ?: versions.first()
        return VideoChoice(
            url = stringField(chosen, "url"),
            width = intField(chosen, "width"),
            height = intField(chosen, "height"),
        )
    }

    private fun bestImageUrl(text: String): String? {
        val index = text.indexOf("\"image_versions2\":{")
        if (index >= 0) {
            val candidates = findArray(text, "candidates", index)?.first
            if (candidates != null) {
                stringField(candidates, "url")?.let { return it }
            }
        }
        return stringField(text, "display_uri")
    }

    /** Returns the array body for `"key":[` plus the index just after it. */
    private fun findArray(text: String, key: String, from: Int = 0): Pair<String, Int>? {
        val token = "\"$key\":["
        val index = text.indexOf(token, from)
        if (index < 0) return null
        val start = index + token.length - 1
        val body = sliceBalanced(text, start, '[', ']') ?: return null
        return body to (start + body.length)
    }

    /**
     * Balanced `{...}` / `[...]` slice that is aware of JSON string literals, so
     * braces inside captions can never truncate the payload.
     */
    private fun sliceBalanced(text: String, start: Int, open: Char, close: Char): String? {
        if (start !in text.indices || text[start] != open) return null
        var depth = 0
        var index = start
        var inString = false
        var escaped = false
        while (index < text.length) {
            val c = text[index]
            if (inString) {
                when {
                    escaped -> escaped = false
                    c == '\\' -> escaped = true
                    c == '"' -> inString = false
                }
            } else {
                when (c) {
                    '"' -> inString = true
                    open -> depth++
                    close -> {
                        depth--
                        if (depth == 0) return text.substring(start, index + 1)
                    }
                }
            }
            index++
        }
        return null
    }

    private fun splitObjects(array: String): List<String> {
        val objects = mutableListOf<String>()
        var index = 0
        while (index < array.length) {
            if (array[index] == '{') {
                val obj = sliceBalanced(array, index, '{', '}') ?: break
                objects += obj
                index += obj.length
            } else {
                index++
            }
        }
        return objects
    }

    private fun stringField(text: String, key: String): String? {
        val token = "\"$key\":\""
        var index = text.indexOf(token)
        while (index >= 0) {
            val start = index + token.length
            val end = text.indexOf('"', start)
            if (end > start) return text.substring(start, end)
            index = text.indexOf(token, start)
        }
        return null
    }

    private fun intField(text: String, key: String): Int? {
        val token = "\"$key\":"
        val index = text.indexOf(token)
        if (index < 0) return null
        var cursor = index + token.length
        while (cursor < text.length && text[cursor] == ' ') cursor++
        val start = cursor
        while (cursor < text.length && (text[cursor].isDigit() || text[cursor] == '-')) cursor++
        if (cursor == start) return null
        return text.substring(start, cursor).toIntOrNull()
    }

    // -------------------------------------------------------------- text helpers

    private fun metaContent(text: String, key: String): String? {
        META_TAG.findAll(text).forEach { tag ->
            val attrs = attributes(tag.value)
            val name = (attrs["property"] ?: attrs["name"])?.lowercase()
            if (name == key) {
                val content = attrs["content"]
                if (!content.isNullOrBlank()) return content
            }
        }
        return null
    }

    private fun attributes(tag: String): Map<String, String> =
        ATTR.findAll(tag).mapNotNull { match ->
            val name = match.groupValues[1].lowercase()
            val value = match.groupValues[2].ifEmpty {
                match.groupValues[3].ifEmpty { match.groupValues[4] }
            }
            if (value.isEmpty()) null else name to value
        }.toMap()

    private fun decode(html: String): String {
        var decoded = html.replace("\\/", "/")
        listOf(
            "\\u0026" to "&",
            "\\u003d" to "=",
            "\\u002F" to "/",
            "\\u00253D" to "=",
            "\\u00253d" to "=",
            "\\u0026amp;" to "&",
            "&amp;" to "&",
            "&#x2F;" to "/",
            "&#47;" to "/",
        ).forEach { (from, to) -> decoded = decoded.replace(from, to) }
        return decoded
    }

    private fun decodeEntities(value: String): String {
        if (!value.contains('&')) return value
        var decoded = value
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&#064;", "@")
        decoded = NUMERIC_ENTITY.replace(decoded) { match ->
            val raw = match.groupValues[1]
            val codePoint = if (raw.startsWith("x", ignoreCase = true)) {
                raw.drop(1).toIntOrNull(16)
            } else {
                raw.toIntOrNull()
            }
            val text = codePoint?.let { runCatching { String(Character.toChars(it)) }.getOrNull() }
            text ?: match.value
        }
        return decoded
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
}
