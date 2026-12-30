package com.karrar.downloadmanager.feature.browser

import androidx.lifecycle.ViewModel
import com.karrar.downloadmanager.R
import com.karrar.downloadmanager.core.download.DownloadManager
import com.karrar.downloadmanager.core.download.LinkAnalyzer
import com.karrar.downloadmanager.core.history.BrowserHistoryRepository
import com.karrar.downloadmanager.core.model.AppError
import com.karrar.downloadmanager.core.model.FormatClassifier
import com.karrar.downloadmanager.core.model.MediaFormat
import com.karrar.downloadmanager.core.model.MediaInfo
import com.karrar.downloadmanager.core.model.Outcome
import com.karrar.downloadmanager.core.security.EngineErrorText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * Detects the media behind the page the user is currently reading.
 *
 * Detection runs once per finished page URL (debounced by the WebView already
 * de-duplicating reloads), and only reports media when the extractor produced
 * real playable formats. Nothing is queued until the user picks a format.
 */
class BrowserViewModel(
    private val analyzer: LinkAnalyzer,
    private val manager: DownloadManager,
    private val scope: CoroutineScope,
    private val historyRepository: BrowserHistoryRepository,
) : ViewModel() {

    private val _media = MutableStateFlow<MediaInfo?>(null)
    val media: StateFlow<MediaInfo?> = _media.asStateFlow()

    private val _detecting = MutableStateFlow(false)
    val detecting: StateFlow<Boolean> = _detecting.asStateFlow()

    private val _error = MutableStateFlow<AppError?>(null)
    val error: StateFlow<AppError?> = _error.asStateFlow()

    private val _sheetOpen = MutableStateFlow(false)
    val sheetOpen: StateFlow<Boolean> = _sheetOpen.asStateFlow()

    /** String resource id of a transient confirmation message. */
    private val _notice = MutableStateFlow<Int?>(null)
    val notice: StateFlow<Int?> = _notice.asStateFlow()

    private var lastUrl: String? = null
    private var job: Job? = null
    private var spaJob: Job? = null
    /** Guards state writes so a cancelled detection can never overwrite a newer page. */
    private var generation: Long = 0L

    /**
     * Media the WebView itself requested for the current page. The page's own
     * player already carries the signed direct URL, which is the only way to
     * reach sites whose public API refuses unsigned clients (Douyin).
     */
    private var sniffed: MediaInfo? = null
    private var sniffedAt: Long = 0L
    private val sniffedUrls = LinkedHashSet<String>()

    /** Set when the user taps download: open the picker as soon as media lands. */
    private var openWhenReady = false

    /** Browser user-agent for CDN parity. */
    @Volatile
    var browserUserAgent: String? = null

    /** Permanent link history; only the user deletes entries. */
    val historyEntries = historyRepository.history

    fun removeHistoryEntry(url: String) = scope.launch { historyRepository.remove(url) }

    fun onPageFinished(url: String, title: String? = null) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return
        // Record every finished page once. Repeat calls for the same URL only
        // refresh ordering; nothing is ever expired or removed automatically.
        scope.launch { historyRepository.record(url, title.orEmpty()) }
        if (url == lastUrl) return
        lastUrl = url
        job?.cancel()
        val token = ++generation
        job = scope.launch {
            _detecting.value = true
            _error.value = null
            // A new page starts clean: formats from the previous video
            // (YouTube Shorts swipes, SPA navigations) must never survive
            // into this one or block its result from publishing.
            _media.value = null
            // Keep an already-sniffed direct link visible while the extractor
            // runs; a failed extraction must not remove a real media URL. A
            // login/warning interstitial or an SPA URL tweak (query, /i/status
            // vs /user/status) still belongs to the same page.
            val sniffedHere = synchronized(this@BrowserViewModel) {
                val current = sniffed ?: return@synchronized null
                val keep = sameSniffTarget(current.sourceUrl, url) ||
                    ((isInterstitial(url) || isInterstitial(current.sourceUrl)) &&
                        System.currentTimeMillis() - sniffedAt < INTERSTITIAL_GRACE_MS)
                if (!keep) {
                    sniffed = null
                    sniffedUrls.clear()
                    null
                } else {
                    current
                }
            }
            _media.value = sniffedHere
            _sheetOpen.value = false
            try {
                coroutineScope {
                    // Both passes start together and the first one to finish is
                    // published immediately:
                    //   1. the dependency-free public HTML reader: no Python
                    //      boot, usually a few hundred milliseconds;
                    //   2. the full engine chain: the richest format list.
                    // A slow engine never delays the fast result, and a slow
                    // page never delays the engine either.
                    val fast = async {
                        detect { analyzer.analyzeWith(FAST_ADAPTER_ID, url) }
                    }
                    val full = async {
                        detect { analyzer.analyze(url) }
                    }

                    val first = select<Detection> {
                        fast.onAwait { Detection(isFast = true, outcome = it) }
                        full.onAwait { Detection(isFast = false, outcome = it) }
                    }
                    val firstInfo = (first.outcome as? Outcome.Success)?.value
                    val firstGrouped = firstInfo?.let { FormatClassifier.group(it.formats) }
                    // Meta family (Instagram/Threads/Facebook): one complete,
                    // progressive, direct MP4 set is the final honest result.
                    // The slower pass only brings DASH renditions whose signed
                    // CDN URLs frequently die with HTTP 416, so it is cancelled
                    // instead of being allowed to replace working formats.
                    if (firstInfo != null && firstGrouped != null &&
                        isMetaFamilyUrl(url) && isCompleteDirectMp4Set(firstGrouped)
                    ) {
                        (if (first.isFast) full else fast).cancel()
                        _media.value = firstInfo
                        if (openWhenReady) {
                            _sheetOpen.value = true
                            openWhenReady = false
                        }
                        return@coroutineScope
                    }
                    // Images only from the fast page reader: hold them until the
                    // engine answers, so an Instagram post opens on its video and
                    // not on the poster photos it briefly reports first.
                    val imageOnlyFast = first.isFast && firstGrouped != null &&
                        firstGrouped.videos.isEmpty() && firstGrouped.audios.isEmpty() &&
                        firstGrouped.images.isNotEmpty()
                    if (!imageOnlyFast) {
                        publish(first.outcome)
                    }
                    if (openWhenReady && _media.value != null) {
                        _sheetOpen.value = true
                        openWhenReady = false
                    }

                    val second = if (first.isFast) full.await() else fast.await()
                    publish(second)
                    if (_media.value == null && imageOnlyFast) {
                        publish(first.outcome)
                    }
                    if (openWhenReady && _media.value != null) {
                        _sheetOpen.value = true
                        openWhenReady = false
                    }

                    // Only report an error when neither pass produced media. A
                    // late failure never removes a result already on screen.
                    if (_media.value == null) {
                        val fullOutcome = if (first.isFast) second else first.outcome
                        val fastOutcome = if (first.isFast) first.outcome else second
                        val failure = listOfNotNull(fullOutcome, fastOutcome)
                            .filterIsInstance<Outcome.Failure>()
                            .firstOrNull()
                        if (failure != null) _error.value = failure.error
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _error.value = AppError.Engine(
                    EngineErrorText.sanitize(t, "browser detection failed")
                )
            } finally {
                if (token == generation) {
                    _detecting.value = false
                    // A failed forced detection must not leave the button armed.
                    if (openWhenReady && _media.value == null) openWhenReady = false
                }
            }
        }
    }

    /**
     * Drops everything tied to the old page the instant the WebView leaves it.
     * Keeping the previous video visible until the next extraction finishes is
     * what put the old video under the new page's download button.
     */
    @Synchronized
    private fun clearIfDifferentPage(url: String): Boolean {
        val currentSource = sniffed?.sourceUrl ?: _media.value?.sourceUrl ?: lastUrl
        val keep = currentSource != null && (
            sameSniffTarget(currentSource, url) ||
                ((isInterstitial(url) || isInterstitial(currentSource)) &&
                    System.currentTimeMillis() - sniffedAt < INTERSTITIAL_GRACE_MS)
            )
        if (keep) return false
        sniffed = null
        sniffedUrls.clear()
        sniffedAt = 0L
        _media.value = null
        _sheetOpen.value = false
        _error.value = null
        return true
    }

    /**
     * The WebView started loading a different page: sniffed media from the old
     * page is irrelevant and must not leak into the new one.
     */
    fun onPageStarted(url: String) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return
        val cleared = synchronized(this) { clearIfDifferentPage(url) }
        job?.cancel()
        spaJob?.cancel()
        generation++
        lastUrl = null
        _detecting.value = true
        _error.value = null
        if (!cleared) _sheetOpen.value = false
    }

    /**
     * Called from `shouldInterceptRequest` for every resource the page loads.
     * Only whole media files pass the sniffer; fragments and images return
     * null and are always left to the WebView.
     */
    @Synchronized
    fun onMediaRequest(
        rawUrl: String,
        mimeType: String?,
        pageUrl: String,
        pageTitle: String?,
        userAgent: String,
    ) {
        val info = BrowserMediaSniffer.sniff(
            rawUrl = rawUrl,
            mimeType = mimeType,
            pageUrl = pageUrl,
            pageTitle = pageTitle,
            userAgent = userAgent,
        ) ?: return
        val format = info.formats.firstOrNull() ?: return
        if (!sniffedUrls.add(format.directUrl)) return

        val base = sniffed?.takeIf { sameSniffTarget(it.sourceUrl, info.sourceUrl) }
        val merged = info.copy(
            title = base?.title?.takeIf { it.isNotBlank() } ?: info.title,
            formats = (base?.formats.orEmpty() + format).distinctBy { it.directUrl },
        )
        sniffed = merged
        sniffedAt = System.currentTimeMillis()
        // Instant result: the browser shows the direct download as soon as the
        // page requests it, without waiting for a slow (or blocked) extractor.
        // A page switch replaces the old media immediately; only a richer
        // platform extraction of the same page outranks the sniffed list.
        val current = _media.value
        val sameTarget = current != null && sameSniffTarget(current.sourceUrl, info.sourceUrl)
        val currentIsSniff = current?.platformId == BrowserMediaSniffer.PLATFORM_ID
        if (current == null || !sameTarget || currentIsSniff) {
            _media.value = merged
            _error.value = null
        }
    }

    /**
     * SPA sites (YouTube, Instagram, X, …) change the visible video through
     * `history.pushState` without a page load. The WebView reports the new URL
     * and detection re-runs after a short debounce, so the picker always
     * reflects the video currently on screen.
     */
    fun onSpaUrlChanged(url: String) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return
        // Clear the previous video synchronously, before the debounce, so the
        // floating button and sheet can never offer the old video's links.
        val cleared = synchronized(this) { clearIfDifferentPage(url) }
        job?.cancel()
        spaJob?.cancel()
        generation++
        if (cleared) {
            _detecting.value = true
            _error.value = null
        }
        spaJob = scope.launch {
            delay(SPA_DEBOUNCE_MS)
            if (url == lastUrl) return@launch
            lastUrl = null
            onPageFinished(url)
            if (url != lastUrl && job?.isActive != true) _detecting.value = false
        }
    }

    /** Download button with no detected media yet: detect this exact page now. */
    fun detectNow(url: String) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return
        openWhenReady = true
        lastUrl = null
        onPageFinished(url)
    }

    /** Never lets a failure escape an async pass; cancellation still cancels. */
    private suspend fun detect(
        block: suspend () -> Outcome<MediaInfo>,
    ): Outcome<MediaInfo> = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        Outcome.Failure(
            AppError.Engine(EngineErrorText.sanitize(t, "browser detection failed"))
        )
    }

    /**
     * Publishes a detection result, keeping the richer list: the engine result
     * replaces the fast page result only when it carries at least as many
     * playable formats. Empty or failed results never overwrite anything.
     */
    private fun publish(outcome: Outcome<MediaInfo>?) {
        if (outcome !is Outcome.Success) return
        val sanitizedFormats = FormatClassifier.filterPlayableMetaFormats(
            outcome.value.sourceUrl.ifBlank { lastUrl },
            outcome.value.formats,
        )
        val sanitizedInfo = if (sanitizedFormats.size != outcome.value.formats.size) {
            outcome.value.copy(formats = sanitizedFormats)
        } else outcome.value
        val grouped = FormatClassifier.group(sanitizedInfo.formats)
        if (grouped.isEmpty) return
        val current = _media.value
        val currentGrouped = current?.let { FormatClassifier.group(it.formats) }
        val currentItemCount = currentGrouped?.mediaItemCount ?: -1
        val currentCount = currentGrouped?.mediaCount ?: -1
        // A real platform extractor (Instagram, Threads, the engine) knows the
        // post's own media list. The generic page reader only sees whatever URLs
        // sit in the HTML, which includes profile pictures and UI assets, so it
        // must never outrank a platform result just by having more rows.
        val newId = outcome.value.extractor ?: outcome.value.platformId
        val currentId = current?.extractor ?: current?.platformId
        val newSpecific = newId.isNotBlank() && newId != FAST_ADAPTER_ID
        val currentSpecific = currentId != null && currentId.isNotBlank() &&
            currentId != FAST_ADAPTER_ID
        // Video outranks an image-only fast pass even with fewer items: the page
        // reader publishes og:image first, and a count-only comparison kept the
        // poster images while the extracted video waited.
        val newPlayable = grouped.videos.isNotEmpty() || grouped.audios.isNotEmpty()
        val currentPlayable = !currentGrouped?.videos.isNullOrEmpty() || !currentGrouped?.audios.isNullOrEmpty()
        // A complete direct progressive set (every video a plain MP4 carrying
        // both tracks) is the most downloadable list there is. A result without
        // one — yt-dlp's DASH-only 1080p whose CDN links fail with HTTP 416 —
        // must never displace it.
        val newDirectSet = grouped.videos.isNotEmpty() && isCompleteDirectMp4Set(grouped)
        val currentDirectSet = !currentGrouped?.videos.isNullOrEmpty() &&
            isCompleteDirectMp4Set(currentGrouped)
        val better = when {
            current == null -> true
            newDirectSet && !currentDirectSet -> true
            !newDirectSet && currentDirectSet -> false
            newSpecific && !currentSpecific -> true
            !newSpecific && currentSpecific -> false
            newPlayable && !currentPlayable -> true
            !newPlayable && currentPlayable -> false
            grouped.videos.isNotEmpty() && currentGrouped?.videos.isNullOrEmpty() -> true
            grouped.videos.isEmpty() && !currentGrouped?.videos.isNullOrEmpty() -> false
            grouped.mediaItemCount != currentItemCount -> grouped.mediaItemCount > currentItemCount
            else -> grouped.mediaCount >= currentCount
        }
        if (better) {
            _media.value = sanitizedInfo
        }
    }

    fun openSheet() {
        if (_media.value != null) _sheetOpen.value = true
    }

    fun closeSheet() {
        _sheetOpen.value = false
    }

    fun download(format: MediaFormat) {
        val info = _media.value ?: return
        scope.launch {
            try {
                val agent = browserUserAgent?.takeIf { it.isNotBlank() }
                val enriched = if (agent != null &&
                    format.headers.keys.none { it.equals("User-Agent", ignoreCase = true) }
                ) format.copy(headers = format.headers + ("User-Agent" to agent)) else format
                when (val result = manager.enqueue(info, enriched)) {
                    is Outcome.Success -> {
                        _notice.value = R.string.download_added
                        _sheetOpen.value = false
                    }
                    is Outcome.Failure -> _error.value = result.error
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _error.value = AppError.Engine(
                    EngineErrorText.sanitize(t, "could not queue the download")
                )
            }
        }
    }

    fun downloadAll(formats: List<MediaFormat>, confirmationMessage: Int = R.string.download_added) {
        val info = _media.value ?: return
        if (formats.isEmpty()) return
        val agent = browserUserAgent?.takeIf { it.isNotBlank() }
        val enriched = if (agent == null) formats else formats.map { format ->
            if (format.headers.keys.any { it.equals("User-Agent", ignoreCase = true) }) format
            else format.copy(headers = format.headers + ("User-Agent" to agent))
        }
        scope.launch {
            try {
                when (val result = manager.enqueueAll(info, enriched)) {
                    is Outcome.Success -> {
                        _notice.value = confirmationMessage
                        _sheetOpen.value = false
                    }
                    is Outcome.Failure -> _error.value = result.error
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _error.value = AppError.Engine(
                    EngineErrorText.sanitize(t, "could not queue all downloads")
                )
            }
        }
    }

    fun consumeNotice() {
        _notice.value = null
    }

    /**
     * The WebView reported the page's real title (which for SPA sites such as
     * YouTube Shorts changes per video without a page load). The history
     * entry for the current URL is refreshed so it keeps the real name.
     */
    fun recordTitle(url: String, title: String?) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return
        val clean = title?.takeIf { it.isNotBlank() } ?: return
        scope.launch { historyRepository.record(url, clean) }
    }

    /** Instagram, Threads and Facebook pages share Meta's CDN behaviour. */
    internal fun isMetaFamilyUrl(raw: String): Boolean {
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

    /** Every video is a plain progressive MP4 with both audio and video. */
    private fun isCompleteDirectMp4Set(
        grouped: com.karrar.downloadmanager.core.model.GroupedFormats,
    ): Boolean {
        if (grouped.videos.isEmpty()) return false
        return grouped.videos.all { f ->
            val direct = f.directUrl.lowercase()
            (direct.startsWith("https://") || direct.startsWith("http://")) &&
                !direct.contains(".m3u8") && !direct.contains(".mpd") &&
                f.container.equals("mp4", ignoreCase = true) &&
                f.hasVideo && f.hasAudio
        }
    }

    private companion object {
        /** The dependency-free public-page adapter id (`HtmlMediaAdapter`). */
        const val FAST_ADAPTER_ID = "page"
        const val SPA_DEBOUNCE_MS = 450L
        const val INTERSTITIAL_GRACE_MS = 120_000L
    }
}

private val SNIFF_STATUS_ID = Regex("""/status(?:es)?/(\d+)""")

/**
 * Whether two page URLs describe the same media page. Query-only changes,
 * trailing slashes, twitter.com/x.com aliases and the `/i/status/123` versus
 * `/user/status/123` variants keep the sniffed media; an unrelated page drops
 * it so media from one post can never leak into another.
 */
internal fun sameSniffTarget(first: String, second: String): Boolean {
    if (first == second) return true
    val a = runCatching { first.toHttpUrl() }.getOrNull() ?: return false
    val b = runCatching { second.toHttpUrl() }.getOrNull() ?: return false
    if (hostFamily(a.host) != hostFamily(b.host)) return false
    val pathA = a.encodedPath.trimEnd('/').lowercase()
    val pathB = b.encodedPath.trimEnd('/').lowercase()
    // Query-keyed watch pages (YouTube `/watch?v=`, Facebook `/watch/?v=`)
    // share one path for every video; the id lives in the query string.
    val videoA = a.queryParameter("v")
    val videoB = b.queryParameter("v")
    if (!videoA.isNullOrBlank() || !videoB.isNullOrBlank()) {
        return !videoA.isNullOrBlank() && videoA == videoB
    }
    if (pathA == pathB) return true
    val idA = SNIFF_STATUS_ID.find(a.encodedPath)?.groupValues?.getOrNull(1)
    val idB = SNIFF_STATUS_ID.find(b.encodedPath)?.groupValues?.getOrNull(1)
    if (idA != null && idA == idB) return true
    return false
}

/** Login/warning/interstitial pages on the same site keep the previously sniffed page. */
internal fun isInterstitial(url: String): Boolean {
    val path = runCatching {
        url.toHttpUrl().encodedPath.lowercase()
    }.getOrNull() ?: return false
    return path.contains("/i/flow") ||
        path.contains("login") ||
        path.contains("signin") ||
        path.contains("checkpoint") ||
        path.contains("/account") ||
        path.contains("signup") ||
        path.contains("/tos")
}

private fun hostFamily(host: String): String {
    var h = host.lowercase()
    for (prefix in listOf("www.", "mobile.", "m.")) h = h.removePrefix(prefix)
    if (h == "twitter.com") h = "x.com"
    return h
}

/** Which of the two detection passes reported, and what it found. */
private data class Detection(
    val isFast: Boolean,
    val outcome: Outcome<MediaInfo>?,
)
