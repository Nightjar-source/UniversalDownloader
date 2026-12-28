package com.karrar.downloadmanager.platform.adapters

import okhttp3.HttpUrl

/**
 * Facebook public videos, reels and photos.
 *
 * Public Facebook watch/reel/photo pages ship the same Open Graph payload
 * family as Instagram and Threads, so the shared Meta parser reads them in a
 * single request — no Python engine boot. `fb.watch` share links are followed
 * server-side to the canonical page. Login-gated and private videos expose no
 * public file and are reported honestly instead of inventing a quality tier.
 */
class FacebookAdapter : MetaHtmlAdapter(
    platformId = "facebook",
    displayName = "Facebook",
    canonicalDomains = setOf("facebook.com", "fb.com", "fb.watch"),
    limitation = "Public videos, reels and photos only; login-gated or private " +
        "content exposes no public file.",
) {
    public override fun canonicalPage(url: HttpUrl): String {
        // Watch links identify the video in `?v=`, so keep that parameter and
        // drop only tracking noise (fbclid, t, ...). Path-based reel/photo and
        // fb.watch links need no query at all.
        val videoId = url.queryParameter("v")
        val builder = url.newBuilder().query(null).fragment(null)
        if (!videoId.isNullOrBlank()) builder.addQueryParameter("v", videoId)
        return builder.build().toString()
    }
}
