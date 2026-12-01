package com.universaldownloader.core.network

import com.universaldownloader.core.security.SafeDns
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

object NetworkModule {
    /** Single client: all hops, including redirects, use [SafeDns]. No request logging. */
    fun client(): OkHttpClient = OkHttpClient.Builder()
        .dns(SafeDns)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .build()
}
