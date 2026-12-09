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
        .addInterceptor { chain ->
            val request = if (chain.request().header("User-Agent") == null) {
                chain.request().newBuilder().header("User-Agent", USER_AGENT).build()
            } else {
                chain.request()
            }
            chain.proceed(request)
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
