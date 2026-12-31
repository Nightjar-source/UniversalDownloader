package com.karrar.downloadmanager.core.download

import com.karrar.downloadmanager.core.model.AppError
import com.karrar.downloadmanager.core.model.FormatClassifier
import com.karrar.downloadmanager.core.model.MediaInfo
import com.karrar.downloadmanager.core.model.Outcome
import com.karrar.downloadmanager.core.security.EngineErrorText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select

/**
 * Smart fast-first detector shared by share-sheet and quality-change flows.
 *
 * It starts two passes together:
 *  1. the dependency-free public page extractor (usually < 1 s);
 *  2. the full adapter/engine chain (richest formats, sometimes seconds).
 *
 * A playable page result is offered immediately; an image-only fast result
 * waits for the full pass so a video post never opens on its poster image.
 * When neither pass has playable media yet, the bounded WebView sniffer runs
 * in parallel instead of waiting for a slow or stuck engine. Results are
 * ranked so a late richer extractor upgrades the info already on screen.
 */
class FastMediaResolver(
    private val analyzer: LinkAnalyzer,
    private val sniff: (suspend (String) -> MediaInfo?)? = null,
) {
    suspend fun resolve(
        url: String,
        onUpdate: (MediaInfo) -> Unit = {},
    ): Outcome<MediaInfo> = coroutineScope {
        var best: MediaInfo? = null
        var pendingImageOnly: MediaInfo? = null
        val outcomes = ArrayList<Outcome<MediaInfo>>(3)

        fun offer(info: MediaInfo?) {
            if (info == null) return
            val cleaned = sanitize(info)
            val grouped = FormatClassifier.group(cleaned.formats)
            if (grouped.isEmpty) return
            val current = best
            if (current == null || isBetter(cleaned, current)) {
                best = cleaned
                onUpdate(cleaned)
            }
        }

        val fast = async { safeDetect { analyzer.analyzeWith(FAST_PAGE_ID, url) } }
        val full = async { safeDetect { analyzer.analyze(url) } }

        val first = select<Detection> {
            fast.onAwait { Detection(isFast = true, outcome = it) }
            full.onAwait { Detection(isFast = false, outcome = it) }
        }
        outcomes += first.outcome

        val rawFirstInfo = (first.outcome as? Outcome.Success)?.value
        val firstInfo = rawFirstInfo?.let { info ->
            val filtered = FormatClassifier.filterPlayableMetaFormats(url, info.formats)
            if (filtered.size != info.formats.size) info.copy(formats = filtered) else info
        }
        val firstGrouped = firstInfo?.let { FormatClassifier.group(it.formats) }
        val imageOnlyFast = first.isFast && firstGrouped != null &&
            firstGrouped.videos.isEmpty() && firstGrouped.audios.isEmpty() &&
            firstGrouped.images.isNotEmpty()
        if (!imageOnlyFast) offer(firstInfo) else pendingImageOnly = firstInfo

        // Meta/Threads posts expose complete, playable, direct MP4s right in the
        // public page. Waiting for the slow yt-dlp pass (15-60 s) both delays
        // the picker and replaces those working MP4s with DASH-only 1080p
        // formats whose CDN URLs frequently fail with HTTP 416.
        if (first.isFast && firstInfo != null && firstGrouped != null &&
            isMetaFamilyUrl(url) && isCompleteDirectMp4Set(firstGrouped)
        ) {
            full.cancel()
            return@coroutineScope Outcome.Success(firstInfo)
        }

        val remaining = if (first.isFast) full else fast
        if (sniff != null && best?.let(::isPlayable) != true) {
            // Race the remaining extractor against the bounded WebView sniffer.
            // Both are independent; if the extractor wins with playable media we
            // ignore the sniff result (the caller's sniffer should be bounded).
            val sniffDeferred = async { safeSniff(url) }
            var remainingDone = false
            var sniffDone = false
            while (!remainingDone || !sniffDone) {
                val step = select<Step> {
                    if (!remainingDone) remaining.onAwait { Step.Main(it) }
                    if (!sniffDone) sniffDeferred.onAwait { Step.Sniff(it) }
                }
                when (step) {
                    is Step.Main -> {
                        remainingDone = true
                        outcomes += step.outcome
                        offer((step.outcome as? Outcome.Success)?.value)
                        if (best?.let(::isPlayable) == true && !sniffDone) {
                            // Playable result is enough; don't wait for sniffer.
                            sniffDeferred.cancel()
                            sniffDone = true
                        }
                    }
                    is Step.Sniff -> {
                        sniffDone = true
                        offer(step.info)
                    }
                }
            }
            // Ensure no leaked child when we broke early.
            if (sniffDeferred.isActive) sniffDeferred.cancel()
            runCatching { sniffDeferred.join() }
        } else {
            val second = remaining.await()
            outcomes += second
            offer((second as? Outcome.Success)?.value)
        }

        val result = best ?: pendingImageOnly?.let(::sanitize)
        if (result != null && result.formats.isNotEmpty()) {
            Outcome.Success(result)
        } else {
            val failures = outcomes
                .filterIsInstance<Outcome.Failure>()
                .map { it.error }
            // Prefer an honest HTTP/login error from the page fetch over the
            // engine's generic "no formats" so the login notice still works.
            val error = failures.firstOrNull { it !is AppError.Engine }
                ?: failures.firstOrNull()
                ?: AppError.PlatformUnavailable
            Outcome.Failure(error)
        }
    }

    private suspend fun safeDetect(
        block: suspend () -> Outcome<MediaInfo>,
    ): Outcome<MediaInfo> = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        Outcome.Failure(
            AppError.Engine(EngineErrorText.sanitize(t, "link analysis failed"))
        )
    }

    private suspend fun safeSniff(url: String): MediaInfo? = try {
        sniff?.invoke(url)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
        null
    }

    private fun isBetter(candidate: MediaInfo, current: MediaInfo): Boolean {
        val newGroup = FormatClassifier.group(candidate.formats)
        val currentGroup = FormatClassifier.group(current.formats)
        if (newGroup.isEmpty) return false
        if (currentGroup.isEmpty) return true

        val newPlayable = newGroup.videos.isNotEmpty() || newGroup.audios.isNotEmpty()
        val currentPlayable = currentGroup.videos.isNotEmpty() || currentGroup.audios.isNotEmpty()
        if (newPlayable != currentPlayable) return newPlayable

        val newId = (candidate.extractor ?: candidate.platformId).takeIf { it.isNotBlank() }
        val currentId = (current.extractor ?: current.platformId).takeIf { it.isNotBlank() }
        val newSpecific = newId != null && newId != FAST_PAGE_ID
        val currentSpecific = currentId != null && currentId != FAST_PAGE_ID
        if (newSpecific != currentSpecific) return newSpecific

        if (newGroup.videos.isNotEmpty() != currentGroup.videos.isNotEmpty()) {
            return newGroup.videos.isNotEmpty()
        }
        if (newGroup.mediaItemCount != currentGroup.mediaItemCount) {
            return newGroup.mediaItemCount > currentGroup.mediaItemCount
        }
        return newGroup.mediaCount >= currentGroup.mediaCount
    }

    private fun isPlayable(info: MediaInfo): Boolean {
        val grouped = FormatClassifier.group(info.formats)
        return grouped.videos.isNotEmpty() || grouped.audios.isNotEmpty()
    }

    /**
     * Drops obvious UI assets (icons/emoji/sprites/logos/banners) that page
     * parsers can surface. Real post media is kept. When playable media exists,
     * junk images are removed so share detection never offers decorative assets.
     */
    private fun sanitize(info: MediaInfo): MediaInfo {
        val formats = info.formats.filterNot { f ->
            val url = (f.directUrl + " " + (f.thumbnailUrl ?: "")).lowercase()
            JUNK_URL_HINTS.any { url.contains(it) }
        }
        val grouped = FormatClassifier.group(formats)
        val cleaned = if (grouped.videos.isNotEmpty() || grouped.audios.isNotEmpty()) {
            formats.filter { it.hasVideo || it.hasAudio || it.mimeType.startsWith("video/") || it.mimeType.startsWith("audio/") }
        } else {
            formats
        }
        return info.copy(formats = cleaned.ifEmpty { formats })
    }

    private companion object {
        const val FAST_PAGE_ID = "page"
        val JUNK_URL_HINTS = listOf(
            "favicon", "emoji", "emoticon", "sprite", "logo", "avatar",
            "badge", "banner", "placeholder", "1x1", "pixel", "spacer",
            "transparent", "sticker", "reaction", "loading", "spinner",
            "preloader", "/icon", "icon_", "_icon", "thumbs-up",
        )
    }

    private fun isCompleteDirectMp4Set(grouped: com.karrar.downloadmanager.core.model.GroupedFormats): Boolean {
        if (grouped.videos.isEmpty()) return false
        return grouped.videos.all { f ->
            val direct = f.directUrl.lowercase()
            (direct.startsWith("https://") || direct.startsWith("http://")) &&
                !direct.contains(".m3u8") && !direct.contains(".mpd") &&
                f.container.equals("mp4", ignoreCase = true) &&
                f.hasVideo && f.hasAudio
        }
    }

    private fun isMetaFamilyUrl(raw: String): Boolean {
        val host = runCatching { java.net.URI(raw).host?.lowercase().orEmpty() }
            .getOrDefault("")
            .removePrefix("www.")
            .removePrefix("m.")
            .removePrefix("l.")
            .removePrefix("mobile.")
        if (host.isBlank()) return false
        return host == "instagram.com" || host.endsWith(".instagram.com") ||
            host == "instagr.am" || host.endsWith(".instagr.am") ||
            host == "threads.net" || host.endsWith(".threads.net") ||
            host == "threads.com" || host.endsWith(".threads.com") ||
            host == "facebook.com" || host.endsWith(".facebook.com") ||
            host == "fb.watch" || host.endsWith(".fb.watch") ||
            host == "fb.com" || host.endsWith(".fb.com")
    }

    private data class Detection(
        val isFast: Boolean,
        val outcome: Outcome<MediaInfo>,
    )

    private sealed interface Step {
        data class Main(val outcome: Outcome<MediaInfo>) : Step
        data class Sniff(val info: MediaInfo?) : Step
    }

}
