package com.karrar.downloadmanager.feature.browser

import androidx.lifecycle.ViewModel
import com.karrar.downloadmanager.R
import com.karrar.downloadmanager.core.download.DownloadManager
import com.karrar.downloadmanager.core.download.LinkAnalyzer
import com.karrar.downloadmanager.core.model.AppError
import com.karrar.downloadmanager.core.model.FormatClassifier
import com.karrar.downloadmanager.core.model.MediaFormat
import com.karrar.downloadmanager.core.model.MediaInfo
import com.karrar.downloadmanager.core.model.Outcome
import com.karrar.downloadmanager.core.security.EngineErrorText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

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

    fun onPageFinished(url: String) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return
        if (url == lastUrl) return
        lastUrl = url
        job?.cancel()
        job = scope.launch {
            _detecting.value = true
            _error.value = null
            _media.value = null
            _sheetOpen.value = false
            try {
                // 1) Instant pass: public HTML metadata only. No Python/engine
                //    boot, so the download button can appear in a few hundred
                //    milliseconds on pages that expose their media publicly. A
                //    slow page never delays the engine by more than 3 seconds.
                val fast = withTimeoutOrNull(FAST_TIMEOUT_MS) {
                    analyzer.analyzeWith(FAST_ADAPTER_ID, url)
                }
                if (fast is Outcome.Success &&
                    !FormatClassifier.group(fast.value.formats).isEmpty
                ) {
                    _media.value = fast.value
                }

                // 2) Full chain: the engine owns the richer format list. Its
                //    result replaces the fast one only when it is at least as
                //    complete, and a late failure never removes fast media.
                when (val result = analyzer.analyze(url)) {
                    is Outcome.Success -> {
                        val info = result.value
                        if (!FormatClassifier.group(info.formats).isEmpty) {
                            val current = _media.value
                            _media.value = if (current == null ||
                                FormatClassifier.group(info.formats).mediaCount >=
                                FormatClassifier.group(current.formats).mediaCount
                            ) {
                                info
                            } else {
                                current
                            }
                        }
                    }
                    is Outcome.Failure -> if (_media.value == null) {
                        _error.value = result.error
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
            }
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
                when (val result = manager.enqueue(info, format)) {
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
        scope.launch {
            try {
                when (val result = manager.enqueueAll(info, formats)) {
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

        /** Upper bound for the instant pass before the full chain may start. */
        const val FAST_TIMEOUT_MS = 3_000L
    }
}
