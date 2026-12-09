package com.karrar.downloadmanager.core.download

import com.karrar.downloadmanager.core.model.AppError
import com.karrar.downloadmanager.core.model.AppErrorException
import com.karrar.downloadmanager.core.model.MediaInfo
import com.karrar.downloadmanager.core.model.Outcome
import com.karrar.downloadmanager.core.model.SupportStatus
import com.karrar.downloadmanager.core.security.UrlGuard
import com.karrar.downloadmanager.platform.adapters.AdapterRegistry
import com.karrar.downloadmanager.platform.adapters.PlatformAdapter
import kotlinx.coroutines.CancellationException
import okhttp3.HttpUrl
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
        val url = when (val validated = validate(raw)) {
            is Outcome.Success -> validated.value
            is Outcome.Failure -> return Outcome.Failure(validated.error)
        }

        var attempted = false
        var engineError: AppError.Engine? = null
        var otherError: AppError? = null

        for (adapter in registry.candidates(url)) {
            if (!isAvailable(adapter)) continue
            attempted = true
            when (val result = resolve(adapter, url)) {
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

    /**
     * Fast path used by the in-app browser: runs one named adapter only, so the
     * public HTML extractor can publish a result in a few hundred milliseconds
     * while the full engine chain is still warming up. Returns the first honest
     * failure when that adapter cannot handle the page.
     */
    suspend fun analyzeWith(adapterId: String, raw: String): Outcome<MediaInfo> {
        val url = when (val validated = validate(raw)) {
            is Outcome.Success -> validated.value
            is Outcome.Failure -> return Outcome.Failure(validated.error)
        }
        val adapter = registry.byId(adapterId)
            ?: return Outcome.Failure(AppError.PlatformUnavailable)
        if (!isAvailable(adapter)) return Outcome.Failure(AppError.PlatformUnavailable)
        return resolve(adapter, url)
    }

    private fun isAvailable(adapter: PlatformAdapter): Boolean {
        val capabilities = adapter.capabilities()
        return capabilities.status != SupportStatus.UNAVAILABLE &&
            capabilities.status != SupportStatus.DISABLED
    }

    private suspend fun resolve(
        adapter: PlatformAdapter,
        url: HttpUrl,
    ): Outcome<MediaInfo> = try {
        adapter.resolve(url, client)
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        // A native Python/FFmpeg failure must never close the app and must never
        // hide the next adapter's chance to succeed.
        Outcome.Failure(
            AppError.Engine(
                com.karrar.downloadmanager.core.security.EngineErrorText.sanitize(
                    t,
                    "extractor crashed",
                )
            )
        )
    }

    private fun validate(raw: String): Outcome<HttpUrl> = try {
        Outcome.Success(UrlGuard.validate(raw))
    } catch (e: AppErrorException) {
        Outcome.Failure(e.error)
    } catch (t: Throwable) {
        Outcome.Failure(AppError.InvalidHost)
    }
}
