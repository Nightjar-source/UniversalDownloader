package com.karrar.downloadmanager.core.download

import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File

/**
 * Proves whether a downloaded file really carries an audio track.
 *
 * The player bug ("video plays without sound") was caused by a video-only DASH
 * stream being declared complete. Reading the track list after the merge is the
 * only honest check: the container extension says nothing about the streams
 * inside it.
 */
object AudioTrackProbe {

    /** `true` = a real audio track exists, `false` = proven absent, `null` = unreadable file. */
    fun hasAudioTrack(path: String?): Boolean? {
        if (path.isNullOrBlank()) return null
        if (!File(path).isFile) return null
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(path)
            var found = false
            for (index in 0 until extractor.trackCount) {
                val mime = runCatching {
                    extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)
                }.getOrNull().orEmpty()
                if (mime.startsWith("audio/", ignoreCase = true)) {
                    found = true
                    break
                }
            }
            found
        } catch (_: Throwable) {
            // Not a media file, unsupported container, or a transient read error:
            // never turn "cannot inspect" into a false failure.
            null
        } finally {
            runCatching { extractor.release() }
        }
    }

    /** Duration the container reports, or null when it cannot be read. */
    fun durationMs(path: String?): Long? {
        if (path.isNullOrBlank()) return null
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(path)
            var longest = 0L
            for (index in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(index)
                val duration = runCatching {
                    format.getLong(MediaFormat.KEY_DURATION)
                }.getOrDefault(0L)
                if (duration > longest) longest = duration
            }
            if (longest > 0L) longest / 1_000L else null
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { extractor.release() }
        }
    }
}
