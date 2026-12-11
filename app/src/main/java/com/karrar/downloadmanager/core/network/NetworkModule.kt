package com.karrar.downloadmanager.core.network

import com.karrar.downloadmanager.core.security.SafeDns
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.Proxy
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

    /**
     * Responses retried once over the direct route **only while the user
     * enabled proxies**. With proxies off, nothing in this app retries, and
     * no request can ever be routed through one. The retry is a single hop:
     * it can never loop.
     */
    private val BLOCKED_CODES = setOf(403, 406, 429, 502, 503)

    /**
     * One bounded direct fallback per request for when the user's proxy
     * refused, timed out or answered a block page. Shares [SafeDns], never
     * adds headers of its own, and can never pick a proxy.
     */
    private val directRetryClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(SafeDns)
            .proxy(Proxy.NO_PROXY)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    /** A single direct hop for [request]; null when it could not complete. */
    private fun retryDirect(request: Request): Response? = try {
        directRetryClient.newCall(request).execute()
    } catch (_: IOException) {
        null
    }

    /** Single client: all hops, including redirects, use [SafeDns]. No request logging. */
    fun client(): OkHttpClient = OkHttpClient.Builder()
        .dns(SafeDns)
        // The selector offers one live proxy and always ends with a direct
        // route — but only ever returns a proxy when the user switched it on.
        // With the switch off, every request is direct and nothing is fetched.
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
            val received = try {
                chain.proceed(built)
            } catch (e: SocketTimeoutException) {
                // A user-enabled proxy that timed out gets one direct retry;
                // with proxies off the original error stands.
                if (!ProxyDirectory.isEnabled) throw e
                retryDirect(built) ?: throw e
            }
            if (ProxyDirectory.isEnabled && received.code in BLOCKED_CODES) {
                val direct = retryDirect(built)
                if (direct != null) {
                    received.close()
                    direct
                } else {
                    received
                }
            } else {
                received
            }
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
