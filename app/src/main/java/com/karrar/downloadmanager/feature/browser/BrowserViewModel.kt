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

    /**
     * Media the WebView itself requested for the current page. The page's own
     * player already carries the signed direct URL, which is the only way to
     * reach sites whose public API refuses unsigned clients (Douyin).
     */
    private var sniffed: MediaInfo? = null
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
        job = scope.launch {
            _detecting.value = true
            _error.value = null
            // Keep an already-sniffed direct link visible while the extractor
            // runs; a failed extraction must not remove a real media URL.
            val sniffedHere = synchronized(this@BrowserViewModel) {
                sniffed?.takeIf { it.sourceUrl == url }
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
                    // Images only from the fast page reader: hold them until the
                    // engine answers, so an Instagram post opens on its video and
                    // not on the poster photos it briefly reports first.
                    val firstGrouped = (first.outcome as? Outcome.Success)
                        ?.value?.let { FormatClassifier.group(it.formats) }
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
                        val failure = listOfNotNull(first.outcome, second)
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
                _detecting.value = false
                // A failed forced detection must not leave the button armed.
                if (openWhenReady && _media.value == null) openWhenReady = false
            }
        }
    }

    /**
     * The WebView started loading a different page: sniffed media from the old
     * page is irrelevant and must not leak into the new one.
     */
    @Synchronized
    fun onPageStarted(url: String) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return
        if (sniffed?.sourceUrl != null && sniffed?.sourceUrl != url) {
            sniffed = null
            sniffedUrls.clear()
        }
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

        val base = sniffed?.takeIf { it.sourceUrl == info.sourceUrl }
        val merged = info.copy(
            formats = (base?.formats.orEmpty() + format).distinctBy { it.directUrl },
        )
        sniffed = merged
        // Instant result: the browser shows the direct download as soon as the
        // page requests it, without waiting for a slow (or blocked) extractor.
        if (_media.value == null) _media.value = merged
    }

    /**
     * SPA sites (YouTube, Instagram, X, …) change the visible video through
     * `history.pushState` without a page load. The WebView reports the new URL
     * and detection re-runs after a short debounce, so the picker always
     * reflects the video currently on screen.
     */
    fun onSpaUrlChanged(url: String) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return
        spaJob?.cancel()
        spaJob = scope.launch {
            delay(SPA_DEBOUNCE_MS)
            if (url == lastUrl) return@launch
            lastUrl = null
            onPageFinished(url)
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
        val grouped = FormatClassifier.group(outcome.value.formats)
        if (grouped.isEmpty) return
        val current = _media.value
        val currentGrouped = current?.let { FormatClassifier.group(it.formats) }
        val currentCount = currentGrouped?.mediaCount ?: -1
        // Video outranks an image-only fast pass even with fewer items: the page
        // reader publishes og:image first, and a count-only comparison kept the
        // poster images while the extracted video waited.
        val better = when {
            current == null -> true
            grouped.videos.isNotEmpty() && currentGrouped?.videos.isNullOrEmpty() -> true
            grouped.videos.isEmpty() && !currentGrouped?.videos.isNullOrEmpty() -> false
            else -> grouped.mediaCount >= currentCount
        }
        if (better) {
            _media.value = outcome.value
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

    private companion object {
        /** The dependency-free public-page adapter id (`HtmlMediaAdapter`). */
        const val FAST_ADAPTER_ID = "page"
        const val SPA_DEBOUNCE_MS = 450L
    }
}

/** Which of the two detection passes reported, and what it found. */
private data class Detection(
    val isFast: Boolean,
    val outcome: Outcome<MediaInfo>?,
)
