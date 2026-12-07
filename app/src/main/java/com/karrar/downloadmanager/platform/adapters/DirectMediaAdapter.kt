package com.karrar.downloadmanager.platform.adapters

import com.karrar.downloadmanager.core.model.AppError
import com.karrar.downloadmanager.core.model.AppErrorException
import com.karrar.downloadmanager.core.model.MediaFormat
import com.karrar.downloadmanager.core.model.MediaInfo
import com.karrar.downloadmanager.core.model.MediaKind
import com.karrar.downloadmanager.core.model.Outcome
import com.karrar.downloadmanager.core.model.PlatformCapabilities
import com.karrar.downloadmanager.core.model.SupportStatus
import com.karrar.downloadmanager.core.security.UrlGuard
import com.karrar.downloadmanager.core.storage.SafeFileNames
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/** Handles only public, directly fetchable media URLs the user supplies. */
class DirectMediaAdapter : PlatformAdapter {
    override val platformId = "direct"
    override val displayName = "Direct media link"
    override val canonicalDomains: Set<String> = emptySet()
    override val shortDomains: Set<String> = emptySet()

    private val mediaExtensions = setOf(
        "mp4", "webm", "mov", "m4v", "mp3", "m4a", "aac", "ogg", "wav", "opus",
        "jpg", "jpeg", "png", "webp", "gif", "avif"
    )

    override fun canHandle(url: HttpUrl): Boolean {
        val segment = url.pathSegments.lastOrNull() ?: return false
        val name = segment.substringBefore('?').substringAfterLast('/')
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in mediaExtensions
    }

    override fun capabilities() = PlatformCapabilities(
        platformId = platformId,
        displayName = displayName,
        status = SupportStatus.LIMITED,
        lastTested = "2026-12-01",
        evidence = "Unit tests with canned HTTP responses (probe, redirect, mime, errors). No third-party platform claim.",
        supportsMetadata = false,
        supportsDirectDownload = true,
        extractionCapable = true,
        downloadCapable = true,
        authenticationRequired = false,
        limitation = "Only public direct media URLs without DRM, paywall or login barrier. Filename extension is a hint; the server content type is authoritative.",
    )

    override suspend fun resolve(url: HttpUrl, client: OkHttpClient): Outcome<MediaInfo> =
        withContext(Dispatchers.IO) {
            try {
                val probe = probe(url, client)
                if (!probe.mimeType.isNullOrEmpty() &&
                    !SafeFileNames.isAllowedMediaMime(probe.mimeType)
                ) {
                    return@withContext Outcome.Failure(AppError.DirectOnly)
                }
                val mime = probe.mimeType?.takeIf { SafeFileNames.isAllowedMediaMime(it) }
                    ?: guessMime(url)
                if (!SafeFileNames.isAllowedMediaMime(mime)) {
                    return@withContext Outcome.Failure(AppError.DirectOnly)
                }
                val finalUrl = UrlGuard.validate(probe.finalUrl)
                val title = url.pathSegments.lastOrNull()
                    ?.substringBefore('?')
                    ?.ifEmpty { "media" }
                    ?.let { SafeFileNames.sanitize(it, "media") }
                    ?: "media"
                val format = MediaFormat(
                    id = "direct",
                    label = url.pathSegments.lastOrNull()
                        ?.substringBefore('?')
                        ?.substringAfterLast('.', "")
                        ?.uppercase()
                        ?.ifBlank { "MEDIA" } ?: "MEDIA",
                    mimeType = mime,
                    contentLength = probe.contentLength,
                    directUrl = finalUrl.toString(),
                    container = url.pathSegments.lastOrNull()
                        ?.substringBefore('?')
                        ?.substringAfterLast('.', "")
                        ?.lowercase()
                        ?.ifBlank { null },
                    hasVideo = mime.startsWith("video/"),
                    hasAudio = mime.startsWith("audio/"),
                )
                Outcome.Success(
                    MediaInfo(
                        platformId = platformId,
                        title = title,
                        sourceUrl = url.toString(),
                        formats = listOf(format),
                        status = SupportStatus.LIMITED,
                        limitation = capabilities().limitation,
                    )
                )
            } catch (e: AppErrorException) {
                Outcome.Failure(e.error)
            } catch (_: java.net.SocketTimeoutException) {
                Outcome.Failure(AppError.Timeout)
            } catch (_: java.io.IOException) {
                Outcome.Failure(AppError.Network)
            } catch (_: Exception) {
                Outcome.Failure(AppError.Unknown)
            }
        }

    private fun guessMime(url: HttpUrl): String {
        val ext = (url.pathSegments.lastOrNull() ?: "").substringAfterLast('.', "").lowercase()
        return when (ext) {
            "mp4", "m4v" -> "video/mp4"
            "webm" -> "video/webm"
            "mov" -> "video/quicktime"
            "mp3" -> "audio/mpeg"
            "m4a", "aac" -> "audio/mp4"
            "ogg" -> "audio/ogg"
            "wav" -> "audio/wav"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            else -> "application/octet-stream"
        }
    }

    private data class Probe(val mimeType: String?, val contentLength: Long?, val finalUrl: String)

    private fun probe(url: HttpUrl, client: OkHttpClient): Probe {
        val head = client.newCall(Request.Builder().url(url).head().build()).execute()
        head.use { response ->
            if (response.isSuccessful) {
                val redirectTarget = response.request.url
                UrlGuard.validate(redirectTarget.toString())
                return Probe(
                    mimeType = response.body?.contentType()?.toString()?.substringBefore(';'),
                    contentLength = response.body?.contentLength()?.takeIf { it >= 0 },
                    finalUrl = redirectTarget.toString()
                )
            }
            if (response.code in listOf(403, 405, 501)) {
                // fall through to ranged GET below
            } else {
                throw AppErrorException(AppError.Http(response.code))
            }
        }

        val range = client.newCall(
            Request.Builder().url(url).header("Range", "bytes=0-0").get().build()
        ).execute()
        range.use { response ->
            if (response.code != 206 && !response.isSuccessful) {
                throw AppErrorException(AppError.Http(response.code))
            }
            val redirectTarget = response.request.url
            UrlGuard.validate(redirectTarget.toString())
            val total = response.header("Content-Range")
                ?.substringAfterLast('/', "")
                ?.toLongOrNull()
                ?: response.body?.contentLength()?.takeIf { it > 1 }
            return Probe(
                mimeType = response.body?.contentType()?.toString()?.substringBefore(';'),
                contentLength = total,
                finalUrl = redirectTarget.toString()
            )
        }
    }

    companion object {
        fun mediaKind(mime: String): MediaKind = when {
            mime.startsWith("video/") -> MediaKind.VIDEO
            mime.startsWith("audio/") -> MediaKind.AUDIO
            mime.startsWith("image/") -> MediaKind.IMAGE
            else -> MediaKind.OTHER
        }
    }
}
