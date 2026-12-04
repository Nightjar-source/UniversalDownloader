package com.karrar.downloadmanager.core.download

import com.karrar.downloadmanager.core.model.AppError
import com.karrar.downloadmanager.core.model.AppErrorException
import com.karrar.downloadmanager.core.model.MediaInfo
import com.karrar.downloadmanager.core.model.Outcome
import com.karrar.downloadmanager.core.model.SupportStatus
import com.karrar.downloadmanager.core.security.UrlGuard
import com.karrar.downloadmanager.platform.adapters.AdapterRegistry
import kotlinx.coroutines.CancellationException
import okhttp3.OkHttpClient

/**
 * Validates untrusted input and walks the adapter chain best-first. The engine
 * is tried before the dependency-free page extractor, and a failure in one is
 * never fatal: the next capable adapter still gets a chance. Statuses are
 * reported honestly, and catalogue-only entries stay rejected.
 */
class LinkAnalyzer(
    private val registry: AdapterRegistry,
    private val client: OkHttpClient,
) {
    suspend fun analyze(raw: String): Outcome<MediaInfo> {
        val url = try {
            UrlGuard.validate(raw)
        } catch (e: AppErrorException) {
            return Outcome.Failure(e.error)
        } catch (t: Throwable) {
            return Outcome.Failure(AppError.InvalidHost)
        }

        var attempted = false
        var engineError: AppError.Engine? = null
        var otherError: AppError? = null

        for (adapter in registry.candidates(url)) {
            val capabilities = adapter.capabilities()
            if (capabilities.status == SupportStatus.UNAVAILABLE ||
                capabilities.status == SupportStatus.DISABLED
            ) {
                continue
            }
            attempted = true
            val result = try {
                adapter.resolve(url, client)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                // A native Python/FFmpeg failure must never close the app and
                // must never hide the next adapter's chance to succeed.
                Outcome.Failure(
                    AppError.Engine(
                        com.karrar.downloadmanager.core.security.EngineErrorText.sanitize(
                            t,
                            "extractor crashed",
                        )
                    )
                )
            }
            when (result) {
                is Outcome.Success -> return result
                is Outcome.Failure -> when (val error = result.error) {
                    is AppError.Engine -> engineError = engineError ?: error
                    else -> otherError = otherError ?: error
                }
            }
        }

        val error = when {
            !attempted -> AppError.PlatformUnavailable
            engineError != null -> engineError
            otherError != null -> otherError
            else -> AppError.PlatformUnavailable
        }
        return Outcome.Failure(error ?: AppError.PlatformUnavailable)
    }
}
