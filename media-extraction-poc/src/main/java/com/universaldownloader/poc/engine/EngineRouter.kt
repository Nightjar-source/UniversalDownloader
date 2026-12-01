package com.universaldownloader.poc.engine

/**
 * Pure engine-selection logic (unit-testable, no Android imports).
 *
 * Priority: the real yt-dlp engine whenever its runtime is up — it handles both
 * platform links and direct files. Otherwise only a directly fetchable media
 * file may go through plain HTTP. Anything else is refused with an honest
 * message rather than a fake result.
 */
object EngineRouter {

    enum class Target { YT_DLP, DIRECT, NONE }

    fun route(
        url: String,
        ytDlpAvailable: Boolean,
        directUrl: String = url,
    ): Target {
        val validated = PocUrls.validate(url) ?: return Target.NONE
        if (ytDlpAvailable) return Target.YT_DLP
        return if (PocUrls.looksDirect(directUrl)) Target.DIRECT else Target.NONE
    }

    fun refusalReason(url: String, ytDlpAvailable: Boolean): String? {
        if (PocUrls.validate(url) == null) {
            return "Enter a valid public http(s) link"
        }
        if (ytDlpAvailable) return null
        return "The yt-dlp engine is unavailable and this link is not a " +
            "direct media file"
    }
}
