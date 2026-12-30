package com.karrar.downloadmanager.core.download

import android.content.Context
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Local media processing with the bundled Smear binary (MIT, alecharmon/smear).
 *
 * Smear speaks an FFmpeg-compatible command line: a command it can run whole
 * runs natively, and anything it cannot handle is handed to the FFmpeg named
 * by `SMEAR_FFMPEG` — here the very engine FFmpeg the app already bundles.
 * That makes it a safe last resort, never a replacement: the yt-dlp engine's
 * own post-processing stays primary, and this step runs only after that
 * conversion failed, so a user who explicitly asked for MP3 still gets one.
 *
 * The binary ships as `libsmear.so` inside the APK because executing files
 * from the app's data directories is blocked on modern Android. Smear's
 * runtime needs the bionic `close_range`/`statx` wrappers, so it only runs on
 * Android 14 (API 34) or newer; on older devices this processor simply
 * reports unavailable and the untouched audio stream is kept.
 */
object SmearProcessor {
    private const val SMEAR_LIB = "libsmear.so"
    private const val FFMPEG_LIB = "libffmpeg.so"
    private const val MIN_API = 34
    private const val CONVERSION_TIMEOUT_MS = 10 * 60_000L

    fun isAvailable(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < MIN_API) return false
        return binary(context)?.isFile == true
    }

    private fun binary(context: Context): File? = runCatching {
        File(context.applicationInfo.nativeLibraryDir, SMEAR_LIB)
    }.getOrNull()

    private fun ffmpegFallback(context: Context): File? = runCatching {
        File(context.applicationInfo.nativeLibraryDir, FFMPEG_LIB).takeIf { it.isFile }
    }.getOrNull()

    /**
     * Converts [input] to MP3 beside it and returns the new file, or null when
     * Smear is unavailable or failed — the caller then keeps the untouched
     * stream instead of failing the download.
     */
    suspend fun toMp3(context: Context, input: File): File? = withContext(Dispatchers.IO) {
        val binary = binary(context)
        if (Build.VERSION.SDK_INT < MIN_API || binary?.isFile != true || !input.isFile) {
            return@withContext null
        }
        val output = File(input.parentFile, input.nameWithoutExtension + ".mp3")
        if (output.exists()) output.delete()
        val process = try {
            ProcessBuilder(
                binary.absolutePath,
                "-nostdin",
                "-y",
                "-i", input.absolutePath,
                "-vn",
                "-c:a", "libmp3lame",
                "-q:a", "0",
                output.absolutePath,
            ).apply {
                redirectErrorStream(true)
                // Smear passes anything it cannot handle to this FFmpeg.
                environment()["SMEAR_FFMPEG"] = ffmpegFallback(context)?.absolutePath.orEmpty()
                // Android has no /tmp; the conversion must use app dirs.
                environment()["TMPDIR"] = context.cacheDir.absolutePath
                environment()["HOME"] = context.cacheDir.absolutePath
            }.start()
        } catch (t: Throwable) {
            return@withContext null
        }

        val deadline = System.currentTimeMillis() + CONVERSION_TIMEOUT_MS
        val drain = ByteArray(4 * 1024)
        try {
            while (System.currentTimeMillis() <= deadline) {
                delay(250)
                // Keep the pipe empty so a chatty conversion can never block.
                runCatching {
                    while (process.inputStream.available() > 0) {
                        process.inputStream.read(drain)
                    }
                }
                when (runCatching { process.exitValue() }.getOrNull()) {
                    0 -> return@withContext output.takeIf { it.isFile && it.length() > 0L }
                    null -> { /* still running */ }
                    else -> return@withContext null
                }
            }
            null
        } finally {
            runCatching { process.destroy() }
        }
    }
}
