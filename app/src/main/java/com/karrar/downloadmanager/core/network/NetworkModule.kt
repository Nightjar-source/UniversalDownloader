package com.karrar.downloadmanager.core.network

import com.karrar.downloadmanager.core.security.SafeDns
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

object NetworkModule {
    /**
     * Public CDNs commonly reject requests that send no User-Agent at all.
     * A single browser-like UA is attached only when the caller did not set one.
     */
    const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"

    /** Responses that mean "this route is blocked", not "this file is missing". */
    private val BLOCKED_CODES = setOf(403, 406, 429)

    /** How long one request waits for the first free-proxy list to arrive. */
    private const val AUTO_WAIT_MS = 2_500L

    /** Single client: all hops, including redirects, use [SafeDns]. No request logging. */
    fun client(): OkHttpClient = OkHttpClient.Builder()
        .dns(SafeDns)
        // The selector offers one live proxy and always ends with a direct
        // route. Direct is enabled by the user setting or automatically after a
        // block, so the fallback exists without the user having to find it.
        .proxySelector(DynamicProxySelector())
        .addInterceptor { chain ->
            val request = chain.request()
            val identity = RequestIdentities.forHost(request.url.host)
            val builder = request.newBuilder()
            // A caller that pinned a specific agent keeps it; a bare or generic
            // one is replaced by the identity the destination actually expects.
            val incoming = request.header("User-Agent")
            if (incoming.isNullOrBlank() || incoming == USER_AGENT) {
                builder.header("User-Agent", identity.userAgent)
            }
            if (request.header("Accept-Language") == null) {
                builder.header("Accept-Language", identity.acceptLanguage)
            }
            identity.extraHeaders.forEach { (name, value) ->
                if (request.header(name) == null) builder.header(name, value)
            }
            val built = builder.build()
            var response = try {
                chain.proceed(built)
            } catch (e: SocketTimeoutException) {
                // A timeout while the direct route is in use is the second
                // blocking signal. Switch to the free-proxy route and retry,
                // waiting briefly for the list when the first fetch is still
                // running so the very first block already recovers.
                if (!ProxyDirectory.requestAuto() && !ProxyDirectory.awaitList(AUTO_WAIT_MS)) throw e
                chain.proceed(built)
            }
            if (response.code in BLOCKED_CODES && !ProxyDirectory.isAuto) {
                // 403/406/429 means the route is refused. The retry is a single
                // hop: after that the selector itself offers a proxy, so later
                // requests neither repeat this block nor loop.
                val retry = ProxyDirectory.requestAuto() || ProxyDirectory.awaitList(AUTO_WAIT_MS)
                if (retry) {
                    response.close()
                    response = chain.proceed(built)
                }
            }
            response
        }
        // Queue several downloads from the same CDN at once instead of the
        // default 5-per-host cap, which throttled "download all" batches.
        .dispatcher(
            Dispatcher().apply {
                maxRequests = 64
                maxRequestsPerHost = 16
            }
        )
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .build()
}
