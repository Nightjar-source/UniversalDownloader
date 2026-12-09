package com.karrar.downloadmanager.core.network

import com.karrar.downloadmanager.core.security.SafeDns
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

object NetworkModule {
    /**
     * Public CDNs commonly reject requests that send no User-Agent at all.
     * A single browser-like UA is attached only when the caller did not set one.
     */
    const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"

    /** Single client: all hops, including redirects, use [SafeDns]. No request logging. */
    fun client(): OkHttpClient = OkHttpClient.Builder()
        .dns(SafeDns)
        // Off by default. When the user turns the free-proxy fallback on, the
        // selector offers one live proxy and always ends with a direct route.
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
            chain.proceed(builder.build())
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
