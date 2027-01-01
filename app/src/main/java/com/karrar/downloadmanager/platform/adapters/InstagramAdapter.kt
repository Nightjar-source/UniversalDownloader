package com.karrar.downloadmanager.platform.adapters

import okhttp3.HttpUrl

/**
 * Instagram posts, reels, carousels, highlights and stories.
 *
 * The public payload exposes the complete, ordered media list, so a mixed
 * carousel returns every image and video with its real pixel size — never a
 * profile picture and never an invented quality tier. Supports both standard
 * (`/p/<code>/`, `/reel/<code>/`) and username-prefixed (`/<user>/reel/<code>/`)
 * links as well as `/stories/highlights/<id>/` and `/stories/<user>/<id>/`.
 * Active 24h stories and private accounts require a logged-in browser session
 * (handled dynamically via CookieManager fallback in [MetaHtmlAdapter]).
 */
class InstagramAdapter : MetaHtmlAdapter(
    platformId = "instagram",
    displayName = "Instagram",
    canonicalDomains = setOf("instagram.com", "instagr.am"),
    limitation = "Public posts, reels, carousels and highlights. Active stories, private accounts and " +
        "age-gated posts require a logged-in session in the app browser.",
) {

    override fun canonicalPage(url: HttpUrl): String {
        val segments = url.pathSegments.filter { it.isNotBlank() }
        val kind = segments.firstOrNull()?.lowercase()
        val secondKind = segments.getOrNull(1)?.lowercase()
        return when {
            kind in POST_KINDS && segments.size >= 2 -> {
                // `/reels/audio/<id>` is the audio page, not a reel.
                if (kind == "reels" && segments[1].equals("audio", ignoreCase = true)) {
                    url.newBuilder().query(null).fragment(null).build().toString()
                } else {
                    "https://www.instagram.com/$kind/${segments[1]}/"
                }
            }
            // Username-prefixed post/reel URLs, e.g. `/natgeo/reel/ABC123/`.
            kind != null && kind !in RESERVED_PREFIXES && secondKind in POST_KINDS && segments.size >= 3 -> {
                val normalized = if (secondKind == "reels") "reel" else secondKind
                "https://www.instagram.com/$normalized/${segments[2]}/"
            }
            kind == "stories" && secondKind == "highlights" && segments.size >= 3 ->
                "https://www.instagram.com/stories/highlights/${segments[2]}/"
            kind == "stories" && segments.size >= 3 ->
                "https://www.instagram.com/stories/${segments[1]}/${segments[2]}/"
            // Base64 highlight share links (`/s/...`) carry `story_media_id` which identifies the exact item.
            kind == "s" && segments.size >= 2 -> {
                val builder = url.newBuilder().query(null).fragment(null)
                url.queryParameter("story_media_id")?.takeIf { it.isNotBlank() }?.let {
                    builder.addQueryParameter("story_media_id", it)
                }
                builder.build().toString()
            }
            // Share links (`/share/reel/...`, `/share/p/...`) and anything unexpected follow as-is.
            else -> url.newBuilder().query(null).fragment(null).build().toString()
        }
    }

    private companion object {
        val POST_KINDS = setOf("p", "reel", "reels", "tv")
        val RESERVED_PREFIXES = setOf("stories", "explore", "share", "accounts", "direct")
    }
}
