package com.karrar.downloadmanager.platform.adapters

import okhttp3.HttpUrl

/**
 * Instagram posts, reels and carousels.
 *
 * The public payload exposes the complete, ordered media list, so a mixed
 * carousel returns every image and video with its real pixel size — never a
 * profile picture and never an invented quality tier. Stories and private
 * accounts need a logged-in session and are reported honestly instead.
 */
class InstagramAdapter : MetaHtmlAdapter(
    platformId = "instagram",
    displayName = "Instagram",
    canonicalDomains = setOf("instagram.com", "instagr.am"),
    limitation = "Public posts, reels and carousels. Stories, private accounts and " +
        "age-gated posts need a login session and expose no public file.",
) {

    override fun canonicalPage(url: HttpUrl): String {
        val segments = url.pathSegments.filter { it.isNotBlank() }
        val kind = segments.firstOrNull()?.lowercase()
        return when {
            kind in POST_KINDS && segments.size >= 2 -> {
                // `/reels/audio/<id>` is the audio page, not a reel.
                if (kind == "reels" && segments[1] == "audio") {
                    url.newBuilder().query(null).fragment(null).build().toString()
                } else {
                    "https://www.instagram.com/$kind/${segments[1]}/"
                }
            }
            kind == "stories" && segments.size >= 3 ->
                "https://www.instagram.com/stories/${segments[1]}/${segments[2]}/"
            // Share links and anything unexpected are followed as-is.
            else -> url.newBuilder().query(null).fragment(null).build().toString()
        }
    }

    private companion object {
        val POST_KINDS = setOf("p", "reel", "reels", "tv")
    }
}
