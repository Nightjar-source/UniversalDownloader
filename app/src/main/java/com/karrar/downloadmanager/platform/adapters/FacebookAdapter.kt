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
    override fun canonicalPage(url: HttpUrl): String {
        // Stripping the tracking query keeps the page request cache-friendly
        // without changing the destination; the path (watch/reel/photo id)
        // stays exactly as shared.
        return url.newBuilder().query(null).fragment(null).build().toString()
    }
}
