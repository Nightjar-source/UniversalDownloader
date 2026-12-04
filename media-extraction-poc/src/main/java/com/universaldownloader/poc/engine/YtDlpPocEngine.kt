package com.universaldownloader.poc.engine

import android.content.Context
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicReference

/**
 * Real yt-dlp engine for Android (Approach A) built on the upstream
 * `io.github.junkfood02.youtubedl-android:library|ffmpeg:0.18.1`.
 *
 * API surface verified against upstream source on 2026-12-02:
 *  - `YoutubeDL.init(context)` extracts the bundled Python + yt-dlp runtime;
 *  - `YoutubeDL.getInfo(url)` runs `--dump-json` and parses `VideoInfo`;
 *  - `YoutubeDL.execute(request, processId, callback)` runs
 *    `python yt-dlp …` where callback = (percent, etaSeconds, stdoutLine);
 *  - `YoutubeDL.destroyProcessById(id)` kills the running process;
 *  - `FFmpeg.init(context)` unpacks the bundled FFmpeg used for merging.
 *
 * Honest limits: no cookie/session options, no `--cookies-from-browser`, no
 * automatic extractor update in this PoC (the shipped app exposes one explicit,
 * user-confirmed stable-channel update), no DRM/paywall/login/private/anti-bot
 * handling — protected content fails with the engine's own error, surfaced
 * verbatim (truncated).
 */
class YtDlpPocEngine(private val context: Context) : PocExtractionEngine {

    override val engineId: String = "yt-dlp"

    @Volatile
    override var isAvailable: Boolean = false
        private set

    private val activeProcessId = AtomicReference<String?>(null)

    /**
     * One-time runtime extraction (Python zip + yt-dlp + FFmpeg) on a background
     * thread. Returns the failure message when initialization is impossible so
     * the UI can fall back to the direct-HTTP engine honestly.
     */
    suspend fun initialize(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            FFmpeg.getInstance().init(context)
            // Official upstream order: init aria2c too, then pass
            // `--downloader libaria2c.so` in each download request.
            Aria2c.getInstance().init(context)
            YoutubeDL.getInstance().init(context)
            isAvailable = true
        }
    }

    override suspend fun analyze(url: String): PocAnalyzeResult =
        withContext(Dispatchers.IO) {
            if (!isAvailable) {
                return@withContext PocAnalyzeResult.Failure("yt-dlp engine is not initialized")
            }
            try {
                val info = YoutubeDL.getInfo(url)
                val mapped = VideoInfoMapper.toMediaInfo(info, fallbackUrl = url)
                if (mapped.formats.isEmpty()) {
                    PocAnalyzeResult.Failure(
                        "yt-dlp returned no downloadable formats for this link"
                    )
                } else {
                    PocAnalyzeResult.Success(mapped)
                }
            } catch (e: YoutubeDL.CanceledException) {
                PocAnalyzeResult.Failure("analysis cancelled")
            } catch (e: YoutubeDLException) {
                PocAnalyzeResult.Failure(truncate(e.message))
            } catch (e: InterruptedException) {
                PocAnalyzeResult.Failure("analysis interrupted")
            } catch (e: Exception) {
                PocAnalyzeResult.Failure(truncate("${e.javaClass.simpleName}: ${e.message}"))
            }
        }

    override suspend fun download(
        url: String,
        formatSelector: String,
        destinationDir: File,
        onProgress: (PocProgress) -> Unit,
    ): PocDownloadResult = withContext(Dispatchers.IO) {
        if (!isAvailable) {
            return@withContext PocDownloadResult.Failure("yt-dlp engine is not initialized")
        }
        if (!destinationDir.isDirectory && !destinationDir.mkdirs()) {
            return@withContext PocDownloadResult.Failure(
                "cannot create destination directory"
            )
        }
        val processId = "poc-${System.nanoTime()}"
        activeProcessId.set(processId)
        try {
            val template = File(destinationDir, "%(title).80s [%(id)s].%(ext)s").absolutePath
            val request = YoutubeDLRequest(url).apply {
                addOption("-f", formatSelector)
                addOption("-o", template)
                // Single public link only — no playlist expansion.
                addOption("--no-playlist")
                // Keep the file's own timestamps; force line-based progress so
                // the upstream parser's regex (`[download] … ETA m:s`) matches.
                addOption("--no-mtime")
                // aria2c is permitted here: it is only a faster transport for
                // the same public URL. No credentials, cookies or bypass.
                addOption("--downloader", "libaria2c.so")
                addOption("--newline")
                addOption("--progress")
                // after_move marker (same idea as vargHQ's after_move:VDL_DONE).
                addOption("--print", "after_move:filepath")
                if (formatSelector.contains('+')) {
                    addOption("--merge-output-format", "mp4")
                }
            }
            val response = YoutubeDL.execute(
                request,
                processId = processId,
                callback = { percent, etaSeconds, line ->
                    onProgress(PocProgress.fromCallback(percent, etaSeconds, line))
                },
            )
            if (response.exitCode != 0) {
                return@withContext PocDownloadResult.Failure(
                    truncate(response.err.ifBlank { response.out })
                )
            }
            val file = YtDlpOutputParser.extractOutputPath(response.out, destinationDir)
                ?: return@withContext PocDownloadResult.Failure(
                    "download finished but no output file was found in " +
                        destinationDir.name
                )
            PocDownloadResult.Success(file)
        } catch (e: YoutubeDL.CanceledException) {
            PocDownloadResult.Cancelled
        } catch (e: YoutubeDLException) {
            // Cancellation surfaces as a process-destroy error on some paths.
            if (activeProcessId.get() == null) {
                PocDownloadResult.Cancelled
            } else {
                PocDownloadResult.Failure(truncate(e.message))
            }
        } catch (e: InterruptedException) {
            PocDownloadResult.Cancelled
        } catch (e: Exception) {
            if (activeProcessId.get() == null) {
                PocDownloadResult.Cancelled
            } else {
                PocDownloadResult.Failure(truncate("${e.javaClass.simpleName}: ${e.message}"))
            }
        } finally {
            activeProcessId.set(null)
        }
    }

    override fun cancel() {
        activeProcessId.getAndSet(null)?.let { id ->
            runCatching { YoutubeDL.destroyProcessById(id) }
        }
    }

    companion object {
        private const val MAX_MESSAGE = 400

        fun truncate(message: String?): String {
            val text = message?.trim().orEmpty().ifBlank { "unknown engine error" }
            return if (text.length <= MAX_MESSAGE) text
            else text.take(MAX_MESSAGE) + "…"
        }
    }
}
