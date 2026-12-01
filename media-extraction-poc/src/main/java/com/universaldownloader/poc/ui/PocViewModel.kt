package com.universaldownloader.poc.ui

import android.app.Application
import android.graphics.BitmapFactory
import android.os.Environment
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.universaldownloader.poc.engine.DirectHttpPocEngine
import com.universaldownloader.poc.engine.EngineRouter
import com.universaldownloader.poc.engine.PocAnalyzeResult
import com.universaldownloader.poc.engine.PocDownloadResult
import com.universaldownloader.poc.engine.PocMediaInfo
import com.universaldownloader.poc.engine.PocProgress
import com.universaldownloader.poc.engine.YtDlpPocEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * PoC state machine. Real states only: every phase transition is driven by an
 * engine result — there is no simulated success path anywhere in this class.
 * The thumbnail is decoded from bytes actually fetched from the reported
 * thumbnail URL; a failure just leaves it null.
 */
class PocViewModel(app: Application) : AndroidViewModel(app) {

    enum class Phase { INITIALIZING, IDLE, ANALYZING, READY, DOWNLOADING, DONE }

    data class PocUiState(
        val phase: Phase = Phase.INITIALIZING,
        /** User-editable URL field. */
        val urlInput: String = "",
        /** True when the yt-dlp runtime finished extracting successfully. */
        val ytDlpReady: Boolean = false,
        /** Honest message when yt-dlp could not initialize (fallback still works). */
        val engineInitError: String? = null,
        val info: PocMediaInfo? = null,
        val selectedFormatId: String? = null,
        val thumbnail: android.graphics.Bitmap? = null,
        val thumbnailLoading: Boolean = false,
        /** Non-null while downloading; percent null = indeterminate. */
        val progress: PocProgress? = null,
        val downloadedFile: File? = null,
        val error: String? = null,
    ) {
        val busy: Boolean
            get() = phase == Phase.INITIALIZING || phase == Phase.ANALYZING ||
                phase == Phase.DOWNLOADING
    }

    private val _state = MutableStateFlow(PocUiState())
    val state: StateFlow<PocUiState> = _state.asStateFlow()

    private val httpEngine = DirectHttpPocEngine(
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    )
    private val ytEngine = YtDlpPocEngine(app)

    private val thumbnailClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    val destinationDir: File = File(
        app.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: app.filesDir,
        "poc",
    )

    init {
        viewModelScope.launch {
            val result = ytEngine.initialize()
            _state.update {
                it.copy(
                    phase = Phase.IDLE,
                    ytDlpReady = result.isSuccess,
                    engineInitError = result.exceptionOrNull()?.message
                        ?.take(300)
                        ?: if (result.isFailure) "yt-dlp failed to initialize" else null,
                )
            }
        }
    }

    fun onUrlChange(value: String) {
        _state.update { it.copy(urlInput = value, error = null) }
    }

    fun analyze() {
        val current = _state.value
        if (current.busy) return
        val url = current.urlInput.trim()
        if (EngineRouter.refusalReason(url, ytEngine.isAvailable) != null) {
            _state.update {
                it.copy(
                    error = EngineRouter.refusalReason(url, ytEngine.isAvailable)
                        ?: "unsupported link",
                )
            }
            return
        }
        _state.update {
            it.copy(
                phase = Phase.ANALYZING,
                error = null,
                info = null,
                selectedFormatId = null,
                thumbnail = null,
                thumbnailLoading = false,
                downloadedFile = null,
                progress = null,
            )
        }
        viewModelScope.launch {
            val target = EngineRouter.route(url, ytEngine.isAvailable)
            val engine = when (target) {
                EngineRouter.Target.YT_DLP -> ytEngine
                EngineRouter.Target.DIRECT -> httpEngine
                EngineRouter.Target.NONE -> {
                    _state.update {
                        it.copy(
                            phase = Phase.IDLE,
                            error = EngineRouter.refusalReason(url, ytEngine.isAvailable)
                                ?: "unsupported link",
                        )
                    }
                    return@launch
                }
            }
            when (val result = engine.analyze(url)) {
                is PocAnalyzeResult.Failure -> _state.update {
                    it.copy(phase = Phase.IDLE, error = result.message)
                }
                is PocAnalyzeResult.Success -> {
                    val defaultFormat = result.info.formats.firstOrNull()?.id
                    _state.update {
                        it.copy(
                            phase = Phase.READY,
                            info = result.info,
                            selectedFormatId = defaultFormat,
                            error = null,
                        )
                    }
                    loadThumbnail(result.info.thumbnailUrl)
                }
            }
        }
    }

    fun selectFormat(formatId: String) {
        _state.update { if (it.phase == Phase.READY) it.copy(selectedFormatId = formatId) else it }
    }

    fun download() {
        val current = _state.value
        val url = current.urlInput.trim()
        if (current.info == null || current.selectedFormatId == null) return
        if (current.phase != Phase.READY) return
        val formatId = current.selectedFormatId
        _state.update {
            it.copy(phase = Phase.DOWNLOADING, progress = null, error = null)
        }
        viewModelScope.launch {
            val engine = when (EngineRouter.route(url, ytEngine.isAvailable)) {
                EngineRouter.Target.YT_DLP -> ytEngine
                EngineRouter.Target.DIRECT -> httpEngine
                EngineRouter.Target.NONE -> {
                    _state.update {
                        it.copy(phase = Phase.READY, error = "unsupported link")
                    }
                    return@launch
                }
            }
            val selector = if (engine === ytEngine && formatId == "best") {
                com.universaldownloader.poc.engine.VideoInfoMapper.BEST_SELECTOR
            } else {
                formatId
            }
            val result = engine.download(
                url = url,
                formatSelector = selector,
                destinationDir = destinationDir,
                onProgress = { p ->
                    _state.update { it.copy(progress = p) }
                },
            )
            when (result) {
                is PocDownloadResult.Success -> _state.update {
                    it.copy(
                        phase = Phase.DONE,
                        progress = null,
                        downloadedFile = result.file,
                        error = null,
                    )
                }
                is PocDownloadResult.Failure -> _state.update {
                    it.copy(phase = Phase.READY, progress = null, error = result.message)
                }
                PocDownloadResult.Cancelled -> _state.update {
                    it.copy(phase = Phase.READY, progress = null, error = "Download cancelled")
                }
            }
        }
    }

    fun cancelDownload() {
        when (EngineRouter.route(_state.value.urlInput.trim(), ytEngine.isAvailable)) {
            EngineRouter.Target.YT_DLP -> ytEngine.cancel()
            EngineRouter.Target.DIRECT -> httpEngine.cancel()
            EngineRouter.Target.NONE -> Unit
        }
    }

    fun reset() {
        _state.update {
            it.copy(
                phase = Phase.IDLE,
                info = null,
                selectedFormatId = null,
                thumbnail = null,
                thumbnailLoading = false,
                progress = null,
                downloadedFile = null,
                error = null,
            )
        }
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    private fun loadThumbnail(url: String?) {
        if (url.isNullOrBlank()) return
        _state.update { it.copy(thumbnailLoading = true) }
        viewModelScope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                runCatching {
                    val response = thumbnailClient
                        .newCall(Request.Builder().url(url).get().build())
                        .execute()
                    response.use { r ->
                        if (!r.isSuccessful) return@runCatching null
                        val bytes = r.body?.bytes() ?: return@runCatching null
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                        val maxDim = 640
                        var sample = 1
                        while (bounds.outWidth / sample > maxDim * 2 ||
                            bounds.outHeight / sample > maxDim * 2
                        ) {
                            sample *= 2
                        }
                        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                    }
                }.getOrNull()
            }
            _state.update {
                it.copy(thumbnail = bitmap, thumbnailLoading = false)
            }
        }
    }
}
