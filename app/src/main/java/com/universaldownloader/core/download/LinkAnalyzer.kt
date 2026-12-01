package com.universaldownloader.core.download

import com.universaldownloader.core.model.AppError
import com.universaldownloader.core.model.AppErrorException
import com.universaldownloader.core.model.MediaInfo
import com.universaldownloader.core.model.Outcome
import com.universaldownloader.core.model.SupportStatus
import com.universaldownloader.core.security.UrlGuard
import com.universaldownloader.platform.adapters.AdapterRegistry
import okhttp3.OkHttpClient

/** Validates untrusted input, chooses an adapter and reports honest capability status. */
class LinkAnalyzer(
    private val registry: AdapterRegistry,
    private val client: OkHttpClient,
) {
    suspend fun analyze(raw: String): Outcome<MediaInfo> {
        val url = try {
            UrlGuard.validate(raw)
        } catch (e: AppErrorException) {
            return Outcome.Failure(e.error)
        }

        val adapter = registry.select(url)
        val capabilities = adapter.capabilities()
        if (capabilities.status == SupportStatus.UNAVAILABLE ||
            capabilities.status == SupportStatus.DISABLED
        ) {
            return Outcome.Failure(AppError.PlatformUnavailable)
        }
        return adapter.resolve(url, client)
    }
}
