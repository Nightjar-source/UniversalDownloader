package com.karrar.downloadmanager.feature.home

import androidx.lifecycle.ViewModel
import com.karrar.downloadmanager.R
import com.karrar.downloadmanager.core.download.DownloadManager
import com.karrar.downloadmanager.core.download.LinkAnalyzer
import com.karrar.downloadmanager.core.history.BrowserHistoryEntry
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select

class HomeViewModel(
    private val analyzer: LinkAnalyzer,
    private val manager: DownloadManager,
    private val scope: CoroutineScope,
    private val historyRepository: BrowserHistoryRepository,
    private val sniffer: com.karrar.downloadmanager.core.download.WebViewMediaSniffer? = null,
) : ViewModel() {
    /** Permanent user link history; only the user deletes entries. */
    val historyEntries = historyRepository.history

    /** User-requested only. */
    fun removeHistoryEntry(url: String) = scope.launch { historyRepository.remove(url) }
    private val _input = MutableStateFlow("")
    val input: StateFlow<String> = _input.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _media = MutableStateFlow<MediaInfo?>(null)
    val media: StateFlow<MediaInfo?> = _media.asStateFlow()

    private val _error = MutableStateFlow<AppError?>(null)
    val error: StateFlow<AppError?> = _error.asStateFlow()

    /** String resource id of a transient confirmation message. */
    private val _notice = MutableStateFlow<Int?>(null)
    val notice: StateFlow<Int?> = _notice.asStateFlow()

    private val _sheetOpen = MutableStateFlow(false)
    val sheetOpen: StateFlow<Boolean> = _sheetOpen.asStateFlow()

    private var job: Job? = null

    fun onInput(value: String) {
        _input.value = value
        _error.value = null
        _media.value = null
        _sheetOpen.value = false
        // Every link the user pastes, copies via share, or hands to the app is
        // recorded immediately, even if extraction later fails. The richer
        // page title replaces the placeholder once analysis succeeds.
        val candidate = value.trim().let { raw ->
            Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)
                .find(raw)?.value?.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '}', '"', '\'')
        }
        if (!candidate.isNullOrBlank()) {
            scope.launch { historyRepository.record(candidate, "") }
        }
    }

    fun clearInput() {
        _input.value = ""
        _error.value = null
        _media.value = null
        _sheetOpen.value = false
    }

    fun clearResult() {
        _error.value = null
        _media.value = null
        _sheetOpen.value = false
    }

    fun analyze() {
        val value = _input.value.trim()
        if (value.isEmpty()) {
            _error.value = AppError.InvalidHost
            return
        }
        job?.cancel()
        job = scope.launch {
            _loading.value = true
            _error.value = null
            _media.value = null
            _sheetOpen.value = false
            try {
                coroutineScope {
                    // Two passes start together, exactly like the in-app browser:
                    // the dependency-free HTML reader answers in a few hundred
                    // milliseconds, the full engine chain enriches it later.
                    // The picker opens on the fast result instead of making the
                    // user stare at a spinner while Python boots.
                    val fast = async { detect { analyzer.analyzeWith(FAST_ADAPTER_ID, value) } }
                    val full = async { detect { analyzer.analyze(value) } }

                    val first = select<Detection> {
                        fast.onAwait { Detection(isFast = true, outcome = it) }
                        full.onAwait { Detection(isFast = false, outcome = it) }
                    }
                    // A page reader often sees only the post's poster images
                    // before the engine reaches the real video. Opening the
                    // picker on those images and replacing them seconds later was
                    // the "Instagram shows photos first" bug: an image-only fast
                    // pass now waits for the engine, and is used only if the
                    // engine produces nothing at all.
                    val firstGrouped = (first.outcome as? Outcome.Success)
                        ?.value?.let { FormatClassifier.group(it.formats) }
                    val imageOnlyFast = first.isFast && firstGrouped != null &&
                        firstGrouped.videos.isEmpty() && firstGrouped.audios.isEmpty() &&
                        firstGrouped.images.isNotEmpty()
                    if (!imageOnlyFast && publish(first.outcome)) {
                        _sheetOpen.value = true
                        _loading.value = false
                    }

                    // If the first pass has no playable media, race the other
                    // pass against the WebView sniffer: a JS/login-wrapped
                    // page resolves in a few seconds instead of waiting for a
                    // slow or stuck engine. A playable main result cancels the
                    // residual sniff; a sniffed result opens the picker early
                    // while the engine may still enrich it.
                    val remaining = if (first.isFast) full else fast
                    var secondOutcome: Outcome<MediaInfo>? = null
                    val firstPlayable = _media.value?.let { hasPlayableMedia(it) } == true
                    if (!firstPlayable && sniffer != null) {
                        val sniff = async { detectSniff(value) }
                        var mainDone = false
                        var sniffDone = false
                        while (!mainDone || !sniffDone) {
                            val step = select<HomeStep> {
                                if (!mainDone) remaining.onAwait { HomeStep.Main(it) }
                                if (!sniffDone) sniff.onAwait { HomeStep.Sniff(it) }
                            }
                            when (step) {
                                is HomeStep.Main -> {
                                    mainDone = true
                                    secondOutcome = step.outcome
                                    publish(step.outcome)
                                    if (_media.value?.let { hasPlayableMedia(it) } == true) {
                                        if (!_sheetOpen.value) _sheetOpen.value = true
                                        _loading.value = false
                                        if (!sniffDone) {
                                            sniff.cancel()
                                            sniffDone = true
                                        }
                                    }
                                }
                                is HomeStep.Sniff -> {
                                    sniffDone = true
                                    val sniffed = step.info
                                    if (sniffed != null) {
                                        val sniffGrouped = FormatClassifier.group(sniffed.formats)
                                        if (sniffGrouped.videos.isNotEmpty() ||
                                            sniffGrouped.audios.isNotEmpty() ||
                                            _media.value == null
                                        ) {
                                            if (publish(Outcome.Success(sniffed))) {
                                                _error.value = null
                                                if (!_sheetOpen.value) _sheetOpen.value = true
                                                _loading.value = false
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        val second = remaining.await()
                        secondOutcome = second
                        publish(second)
                    }
                    if (_media.value != null && !_sheetOpen.value) {
                        _sheetOpen.value = true
                        _loading.value = false
                    }
                    if (_media.value == null && imageOnlyFast && publish(first.outcome)) {
                        _sheetOpen.value = true
                        _loading.value = false
                    }

                    if (_media.value == null) {
                        val primary = if (first.isFast) secondOutcome else first.outcome
                        val fallback = if (first.isFast) first.outcome else secondOutcome
                        val failure = listOfNotNull(primary, fallback)
                            .filterIsInstance<Outcome.Failure>()
                            .firstOrNull()
                        if (failure != null) _error.value = failure.error
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _error.value = AppError.Engine(
                    EngineErrorText.sanitize(t, "link analysis failed")
                )
            } finally {
                _loading.value = false
            }
            val recorded = _media.value
            if (recorded != null) {
                val source = value.takeIf { it.startsWith("http://") || it.startsWith("https://") }
                    ?: recorded.sourceUrl
                historyRepository.record(source, recorded.title)
            }
        }
    }

    /** Never lets a failure escape a pass; cancellation still cancels. */
    private suspend fun detect(
        block: suspend () -> Outcome<MediaInfo>,
    ): Outcome<MediaInfo> = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        Outcome.Failure(AppError.Engine(EngineErrorText.sanitize(t, "link analysis failed")))
    }

    /** Bounded off-screen WebView sniff; any failure simply means "no result". */
    private suspend fun detectSniff(url: String): MediaInfo? = try {
        sniffer?.sniff(url)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
        null
    }

    /** Publishes the richer result; returns true when media is now available. */
    private fun publish(outcome: Outcome<MediaInfo>?): Boolean {
        if (outcome !is Outcome.Success) return _media.value != null
        val grouped = FormatClassifier.group(outcome.value.formats)
        if (grouped.isEmpty) return _media.value != null
        val current = _media.value
        val currentGrouped = current?.let { FormatClassifier.group(it.formats) }
        val currentItemCount = currentGrouped?.mediaItemCount ?: -1
        val currentCount = currentGrouped?.mediaCount ?: -1
        // A real video always outranks an image-only first pass, even when the
        // image post carries more items: the page reader sees og:image long
        // before the engine reaches the video, and the old count comparison
        // kept the poster images and hid the video.
        val sniffPlayable = grouped.videos.isNotEmpty() || grouped.audios.isNotEmpty()
        val currentPlayable = !currentGrouped?.videos.isNullOrEmpty() || !currentGrouped?.audios.isNullOrEmpty()
        val better = when {
            current == null -> true
            sniffPlayable && !currentPlayable -> true
            !sniffPlayable && currentPlayable -> false
            grouped.videos.isNotEmpty() && currentGrouped?.videos.isNullOrEmpty() -> true
            grouped.videos.isEmpty() && !currentGrouped?.videos.isNullOrEmpty() -> false
            grouped.mediaItemCount != currentItemCount -> grouped.mediaItemCount > currentItemCount
            else -> grouped.mediaCount >= currentCount
        }
        if (better) _media.value = outcome.value
        return _media.value != null
    }

    private fun hasPlayableMedia(info: MediaInfo): Boolean {
        val grouped = FormatClassifier.group(info.formats)
        return grouped.videos.isNotEmpty() || grouped.audios.isNotEmpty()
    }

    /** Shared-link flow: choose a safe best format and start immediately; no sheet required. */
    fun analyzeAndDownloadPreferred() {
        val value = _input.value.trim()
        if (value.isEmpty()) return
        scope.launch {
            _loading.value = true
            _error.value = null
            _media.value = null
            _sheetOpen.value = false
            try {
                val direct = analyzer.analyze(value)
                val directGrouped = (direct as? Outcome.Success)?.value
                    ?.let { FormatClassifier.group(it.formats) }
                val directPlayable = directGrouped != null &&
                    (directGrouped.videos.isNotEmpty() || directGrouped.audios.isNotEmpty())
                val result = if (direct is Outcome.Success && directPlayable) {
                    direct
                } else {
                    val sniffed = detectSniff(value)
                    val sniffGrouped = sniffed?.let { FormatClassifier.group(it.formats) }
                    val sniffPlayable = sniffGrouped != null &&
                        (sniffGrouped.videos.isNotEmpty() || sniffGrouped.audios.isNotEmpty())
                    when {
                        sniffed != null && (sniffPlayable || direct !is Outcome.Success) ->
                            Outcome.Success(sniffed)
                        else -> direct
                    }
                }
                when (result) {
                    is Outcome.Success -> {
                        _media.value = result.value
                        val formats = preferredDownloadFormats(result.value)
                        if (formats.isEmpty()) {
                            _sheetOpen.value = !FormatClassifier.group(result.value.formats).isEmpty
                        } else {
                            downloadAll(formats, confirmationMessage = R.string.share_download_started)
                        }
                    }
                    is Outcome.Failure -> _error.value = result.error
                }
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                _error.value = AppError.Engine(
                    com.karrar.downloadmanager.core.security.EngineErrorText
                        .sanitize(t, "link analysis failed")
                )
            } finally {
                _loading.value = false
            }
        }
    }

    fun showFormats() {
        if (_media.value != null) _sheetOpen.value = true
    }

    fun hideFormats() {
        _sheetOpen.value = false
    }

    fun download(format: MediaFormat, confirmationMessage: Int = R.string.download_added) {
        val info = _media.value ?: return
        scope.launch {
            try {
                when (val result = manager.enqueue(info, format)) {
                    is Outcome.Success -> {
                        _notice.value = confirmationMessage
                        _sheetOpen.value = false
                        _media.value = null
                        _input.value = ""
                    }
                    is Outcome.Failure -> _error.value = result.error
                }
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                _error.value = AppError.Engine(
                    com.karrar.downloadmanager.core.security.EngineErrorText
                        .sanitize(t, "could not queue the download")
                )
            }
        }
    }

    fun downloadAll(formats: List<MediaFormat>, confirmationMessage: Int = R.string.download_added) {
        val info = _media.value ?: return
        if (formats.isEmpty()) return
        scope.launch {
            try {
                when (val result = manager.enqueueAll(info, formats)) {
                    is Outcome.Success -> {
                        _notice.value = confirmationMessage
                        _sheetOpen.value = false
                        _media.value = null
                        _input.value = ""
                    }
                    is Outcome.Failure -> _error.value = result.error
                }
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                _error.value = AppError.Engine(
                    com.karrar.downloadmanager.core.security.EngineErrorText
                        .sanitize(t, "could not queue all downloads")
                )
            }
        }
    }

    fun downloadPlaylist() {
        val info = _media.value ?: return
        if (!info.isPlaylist) return
        scope.launch {
            try {
                when (val result = manager.enqueuePlaylist(info)) {
                    is Outcome.Success -> {
                        _notice.value = R.string.download_added
                        _sheetOpen.value = false
                        _media.value = null
                        _input.value = ""
                    }
                    is Outcome.Failure -> _error.value = result.error
                }
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                _error.value = AppError.Engine(
                    com.karrar.downloadmanager.core.security.EngineErrorText
                        .sanitize(t, "could not queue playlist downloads")
                )
            }
        }
    }

    fun consumeNotice() {
        _notice.value = null
    }

    fun clearError() {
        _error.value = null
    }

    private companion object {
        /** The dependency-free public-page adapter id (`HtmlMediaAdapter`). */
        const val FAST_ADAPTER_ID = "page"
    }
}

/** Which of the two passes reported, and what it found. */
private data class Detection(
    val isFast: Boolean,
    val outcome: Outcome<MediaInfo>,
)

/** Race step between a detection pass and the optional WebView sniffer. */
private sealed interface HomeStep {
    data class Main(val outcome: Outcome<MediaInfo>) : HomeStep
    data class Sniff(val info: MediaInfo?) : HomeStep
}

/** Best immediate choices for shared links, including mixed, image-only, and audio-only pages. */
internal fun preferredDownloadFormats(info: MediaInfo): List<MediaFormat> {
    val grouped = FormatClassifier.group(info.formats)
    val videos = bestVideoPerItem(grouped.videos)
        .sortedWith(
            compareByDescending<MediaFormat> { isDirectHttpFormat(it) }
                .thenByDescending { isCompletePlayableFormat(it) }
                .thenByDescending { FormatClassifier.qualityHeight(it) }
                .thenByDescending { it.bitrateKbps ?: 0 }
        )
    val audios = grouped.audios
        .distinctBy { it.directUrl.ifBlank { it.id } }
        .sortedWith(
            compareByDescending<MediaFormat> { isDirectHttpFormat(it) }
                .thenByDescending { it.bitrateKbps ?: 0 }
                .thenByDescending { it.contentLength ?: 0L }
        )
    val images = grouped.images.distinctBy { it.directUrl.ifBlank { it.id } }
    val ordered = videos + audios + images
    return ordered.ifEmpty { info.formats.filter { it.directUrl.startsWith("http") } }
}

private fun isDirectHttpFormat(format: MediaFormat): Boolean {
    val url = format.directUrl.lowercase()
    if (!(url.startsWith("http://") || url.startsWith("https://"))) return false
    val container = (format.container ?: "").lowercase()
    return !url.contains(".m3u8") && !url.contains(".mpd") && container !in setOf("m3u8", "mpd", "ism", "f4m")
}

private fun isCompletePlayableFormat(format: MediaFormat): Boolean =
    (format.hasVideo && format.hasAudio) || (format.audioOnly && format.hasAudio)

/** Backwards-compatible single choice; mixed callers should use [preferredDownloadFormats]. */
internal fun preferredDownloadFormat(info: MediaInfo): MediaFormat? = preferredDownloadFormats(info).firstOrNull()

private fun bestVideoPerItem(videos: List<MediaFormat>): List<MediaFormat> {
    if (videos.isEmpty()) return emptyList()
    if (videos.all { it.itemKey.isNullOrBlank() }) return listOf(videos.first())
    return videos
        .groupBy { it.itemKey?.takeIf { key -> key.isNotBlank() } ?: it.directUrl.ifBlank { it.id } }
        .values
        .mapNotNull { alternatives -> alternatives.firstOrNull() }
}
