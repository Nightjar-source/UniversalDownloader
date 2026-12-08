package com.karrar.downloadmanager.feature.home

import androidx.lifecycle.ViewModel
import com.karrar.downloadmanager.R
import com.karrar.downloadmanager.core.download.DownloadManager
import com.karrar.downloadmanager.core.download.LinkAnalyzer
import com.karrar.downloadmanager.core.model.AppError
import com.karrar.downloadmanager.core.model.FormatClassifier
import com.karrar.downloadmanager.core.model.MediaFormat
import com.karrar.downloadmanager.core.model.MediaInfo
import com.karrar.downloadmanager.core.model.Outcome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class HomeViewModel(
    private val analyzer: LinkAnalyzer,
    private val manager: DownloadManager,
    private val scope: CoroutineScope,
) : ViewModel() {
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

    fun onInput(value: String) {
        _input.value = value
        _error.value = null
        _media.value = null
        _sheetOpen.value = false
    }

    fun clearInput() {
        _input.value = ""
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
        scope.launch {
            _loading.value = true
            _error.value = null
            _media.value = null
            _sheetOpen.value = false
            try {
                when (val result = analyzer.analyze(value)) {
                    is Outcome.Success -> {
                        _media.value = result.value
                        _sheetOpen.value = !FormatClassifier.group(result.value.formats).isEmpty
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
                when (val result = analyzer.analyze(value)) {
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

    fun consumeNotice() {
        _notice.value = null
    }
}

/** Best immediate choices for shared links, including mixed, image-only, and audio-only pages. */
internal fun preferredDownloadFormats(info: MediaInfo): List<MediaFormat> {
    val grouped = FormatClassifier.group(info.formats)
    val videos = bestVideoPerItem(grouped.videos)
    val audios = grouped.audios.distinctBy { it.directUrl.ifBlank { it.id } }
    val images = grouped.images.distinctBy { it.directUrl.ifBlank { it.id } }
    return videos + audios + images
}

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
