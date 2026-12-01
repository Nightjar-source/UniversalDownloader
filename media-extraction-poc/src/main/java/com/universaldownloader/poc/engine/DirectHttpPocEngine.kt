package com.universaldownloader.poc.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicReference

/**
 * Real direct-HTTP engine: probes a public media file URL (HEAD, with ranged
 * GET fallback) and streams it to disk with measured byte progress. This is the
 * fallback when the yt-dlp runtime cannot initialize — and the only engine that
 * works in that case, strictly for directly fetchable media files.
 *
 * No fake progress: percent comes from Content-Length when the server provides
 * it, otherwise the bar stays indeterminate while byte counts keep counting.
 */
class DirectHttpPocEngine(private val client: OkHttpClient) : PocExtractionEngine {

    override val engineId: String = "direct-http"
    override val isAvailable: Boolean = true

    private val activeCall = AtomicReference<Call?>(null)

    data class Probe(
        val finalUrl: String,
        val mimeType: String?,
        val contentLength: Long?,
    )

    override suspend fun analyze(url: String): PocAnalyzeResult =
        withContext(Dispatchers.IO) {
            val httpUrl = url.toHttpUrlOrNull()
                ?: return@withContext PocAnalyzeResult.Failure("invalid URL")
            try {
                val probe = probe(httpUrl)
                val mime = probe.mimeType?.substringBefore(';')?.trim()?.lowercase()
                if (mime == null || !isAllowedMediaMime(mime)) {
                    return@withContext PocAnalyzeResult.Failure(
                        "this link is not a directly downloadable media file" +
                            (mime?.let { " (server reported $it)" } ?: "")
                    )
                }
                val name = httpUrl.pathSegments.lastOrNull()
                    ?.substringBefore('?')
                    ?.ifBlank { "media" } ?: "media"
                val format = PocFormat(
                    id = DIRECT_ID,
                    label = "Original" + (probe.contentLength?.let {
                        " · ${VideoInfoMapper.humanSize(it)}"
                    } ?: ""),
                    ext = PocFileNames.extensionFor(mime, probe.finalUrl),
                    width = 0,
                    height = 0,
                    fps = 0,
                    vcodec = null,
                    acodec = null,
                    filesizeBytes = probe.contentLength ?: 0L,
                    tbrKbps = 0,
                    isAudioOnly = mime.startsWith("audio/"),
                    directUrl = probe.finalUrl,
                )
                PocAnalyzeResult.Success(
                    PocMediaInfo(
                        title = name,
                        thumbnailUrl = null,
                        durationSeconds = 0,
                        uploader = null,
                        extractor = "direct link",
                        webpageUrl = url,
                        formats = listOf(format),
                    )
                )
            } catch (e: IOException) {
                PocAnalyzeResult.Failure("network error: ${e.message ?: "unreachable"}")
            } catch (e: Exception) {
                PocAnalyzeResult.Failure(
                    "${e.javaClass.simpleName}: ${e.message ?: "probe failed"}"
                )
            }
        }

    override suspend fun download(
        url: String,
        formatSelector: String,
        destinationDir: File,
        onProgress: (PocProgress) -> Unit,
    ): PocDownloadResult = withContext(Dispatchers.IO) {
        if (!destinationDir.isDirectory && !destinationDir.mkdirs()) {
            return@withContext PocDownloadResult.Failure(
                "cannot create destination directory"
            )
        }
        val request = Request.Builder().url(url).get().build()
        val call = client.newCall(request)
        activeCall.set(call)
        var tempFile: File? = null
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext PocDownloadResult.Failure(
                        "server returned HTTP ${response.code}"
                    )
                }
                val body = response.body
                    ?: return@withContext PocDownloadResult.Failure("empty response body")
                val mime = body.contentType()?.toString()?.substringBefore(';')
                val total = body.contentLength().takeIf { it > 0 }
                val baseName = PocFileNames.sanitize(
                    url.substringAfterLast('/').substringBefore('?').ifBlank { "media" },
                    "media",
                )
                val ext = PocFileNames.extensionFor(mime, url)
                val target = uniqueFile(destinationDir, "$baseName.$ext")
                val part = File(target.parentFile, target.name + ".part")
                tempFile = part
                var downloaded = 0L
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                part.outputStream().use { out ->
                    val input = body.byteStream()
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        out.write(buffer, 0, read)
                        downloaded += read
                        val percent = total?.let { d ->
                            (downloaded.toFloat() / d.toFloat() * 100f).coerceIn(0f, 100f)
                        }
                        onProgress(
                            PocProgress(
                                percent = percent,
                                etaSeconds = null,
                                rawLine = "$downloaded${total?.let { "/$it" } ?: ""} bytes",
                            )
                        )
                    }
                }
                if (!part.renameTo(target)) {
                    // renameTo can fail across storages; fall back to copy.
                    part.copyTo(target, overwrite = true)
                    part.delete()
                }
                if (!target.exists() || target.length() <= 0L) {
                    return@withContext PocDownloadResult.Failure("downloaded file is empty")
                }
                PocDownloadResult.Success(target)
            }
        } catch (e: IOException) {
            if (activeCall.get() !== call || call.isCanceled()) {
                PocDownloadResult.Cancelled
            } else {
                PocDownloadResult.Failure("network error: ${e.message ?: "interrupted"}")
            }
        } catch (e: Exception) {
            PocDownloadResult.Failure(
                "${e.javaClass.simpleName}: ${e.message ?: "download failed"}"
            )
        } finally {
            activeCall.set(null)
            tempFile?.let { if (it.exists()) it.delete() }
        }
    }

    override fun cancel() {
        activeCall.getAndSet(null)?.cancel()
    }

    private fun probe(url: HttpUrl): Probe {
        client.newCall(Request.Builder().url(url).head().build()).execute().use { head ->
            if (head.isSuccessful) {
                return Probe(
                    finalUrl = head.request.url.toString(),
                    mimeType = head.body?.contentType()?.toString(),
                    contentLength = head.body?.contentLength()?.takeIf { it >= 0 },
                )
            }
            if (head.code !in PROBE_FALLBACK_CODES) {
                throw IOException("server returned HTTP ${head.code}")
            }
        }
        // Some servers reject HEAD; retry with a 1-byte ranged GET.
        client.newCall(
            Request.Builder().url(url).header("Range", "bytes=0-0").get().build()
        ).execute().use { ranged ->
            if (!ranged.isSuccessful && ranged.code != 206) {
                throw IOException("server returned HTTP ${ranged.code}")
            }
            val total = ranged.header("Content-Range")
                ?.substringAfterLast('/', "")
                ?.toLongOrNull()
                ?: ranged.body?.contentLength()?.takeIf { it > 1 }
            return Probe(
                finalUrl = ranged.request.url.toString(),
                mimeType = ranged.body?.contentType()?.toString(),
                contentLength = total,
            )
        }
    }

    companion object {
        const val DIRECT_ID = "direct"
        private val PROBE_FALLBACK_CODES = setOf(403, 405, 501)

        fun isAllowedMediaMime(mime: String): Boolean {
            val normalized = mime.substringBefore(';').trim().lowercase()
            return normalized.startsWith("video/") ||
                normalized.startsWith("audio/") ||
                normalized in setOf(
                    "image/jpeg", "image/png", "image/webp", "image/gif",
                    "application/ogg", "application/octet-stream",
                )
        }

        private fun uniqueFile(dir: File, name: String): File {
            val base = name.substringBeforeLast('.')
            val ext = name.substringAfterLast('.', "")
            var candidate = File(dir, name)
            var index = 1
            while (candidate.exists()) {
                candidate = File(
                    dir,
                    if (ext.isEmpty()) "$base ($index)" else "$base ($index).$ext"
                )
                index++
            }
            return candidate
        }
    }
}
