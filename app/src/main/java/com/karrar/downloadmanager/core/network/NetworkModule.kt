package com.karrar.downloadmanager.core.network

import com.karrar.downloadmanager.core.security.SafeDns
import okhttp3.Dispatcher
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.Proxy
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

object NetworkModule {
    /**
     * Public CDNs commonly reject requests that send no User-Agent at all.
     * A single browser-like UA is attached only when the caller did not set one.
     */
    val USER_AGENT = RequestIdentities.CHROME_ANDROID

    /**
     * Answers that mean "this route was refused", not "the file is missing".
     * Everything on this list moves the request to the next route; a 200/206/404
     * is returned to the caller immediately.
     */
    private val BLOCKED_CODES = setOf(403, 406, 407, 429, 451, 502, 503, 520, 521, 522, 523, 524)

    /** How many free proxies one request may probe before the app gives up. */
    private const val MAX_PROXY_HOPS = 5

    /** Total time the ladder may spend on IP proxies, so analysis never freezes. */
    private const val PROXY_BUDGET_MS = 45_000L

    /** Backup CORS relays come before IP proxies but get their own small budget. */
    private const val CORS_BUDGET_MS = 24_000L
    private const val MAX_CORS_RELAYS = 6

    /**
     * One client per proxy endpoint, built lazily and reused. A free proxy that
     * accepts the connection but never answers is bounded by the read timeout,
     * so the ladder can never hang forever.
     */
    private val proxyClients = ConcurrentHashMap<String, OkHttpClient>()

    private fun proxyClient(endpoint: ProxyEndpoint): OkHttpClient {
        if (proxyClients.size > 64) proxyClients.clear()
        return proxyClients.getOrPut(endpoint.key) {
            OkHttpClient.Builder()
                .dns(SafeDns)
                .proxy(endpoint.toJavaProxy())
                .connectTimeout(6, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()
        }
    }

    /**
     * Client for the backup CORS relays. It stays direct: the relay already
     * performs the fetch server-side, and a short per-call timeout keeps a dead
     * relay from eating the budget of the IP-proxy rung that follows.
     */
    private val corsClient: OkHttpClient = OkHttpClient.Builder()
        .dns(SafeDns)
        .proxy(Proxy.NO_PROXY)
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    /** The destination's expected identity, plus language. Never a credential. */
    private fun decorate(request: Request): Request {
        val identity = RequestIdentities.forHost(request.url.host)
        val builder = request.newBuilder()
        // A caller that pinned a specific agent keeps it; a bare or generic
        // one is replaced by the identity the destination actually expects.
        val incoming = request.header("User-Agent")
        val effectiveAgent = if (incoming.isNullOrBlank() || incoming == USER_AGENT) {
            builder.header("User-Agent", identity.userAgent)
            identity.userAgent
        } else {
            incoming
        }
        if (request.header("Accept-Language") == null) {
            builder.header("Accept-Language", identity.acceptLanguage)
        }
        RequestIdentities.clientHints(effectiveAgent).forEach { (name, value) ->
            if (request.header(name) == null) builder.header(name, value)
        }
        identity.extraHeaders.forEach { (name, value) ->
            if (request.header(name) == null) builder.header(name, value)
        }
        return builder.build()
    }

    /**
     * The second rung: the same request dressed as a real page navigation.
     * Some sites refuse an app/API identity with 403 while serving the identical
     * URL to a browser, so this is tried before spending time on proxies.
     */
    private fun browserVariant(request: Request): Request {
        val origin = request.url.scheme + "://" + request.url.host
        val builder = request.newBuilder()
            .header("User-Agent", RequestIdentities.mobileBrowser.userAgent)
            .header("Accept-Language", RequestIdentities.mobileBrowser.acceptLanguage)
            .header(
                "Accept",
                "text/html,application/xhtml+xml,application/xml;q=0.9," +
                    "image/avif,image/webp,image/apng,*/*;q=0.8",
            )
            .header("Sec-Fetch-Mode", "navigate")
            .header("Sec-Fetch-Dest", "document")
            .header("Sec-Fetch-Site", "none")
            .header("Upgrade-Insecure-Requests", "1")
        if (request.header("Referer") == null) builder.header("Referer", "$origin/")
        RequestIdentities.clientHints(RequestIdentities.mobileBrowser.userAgent).forEach {
            (name, value) ->
            if (request.header(name) == null) builder.header(name, value)
        }
        return builder.build()
    }

    /**
     * Direct first, then the browser identity, then the backup CORS relays, then
     * the free IP proxies one after another. Nothing is retried over a route
     * that just answered normally, and the ladder ends by returning the last
     * real answer (or the direct error), so a caller always sees a truthful
     * status. A dead relay or proxy only costs latency, never a download.
     */
    private class RouteEscalator : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val request = decorate(chain.request())
            if (!ProxyDirectory.isEnabled) return chain.proceed(request)

            var lastBlocked: Response? = null
            var directError: IOException? = null

            val direct = try {
                chain.proceed(request)
            } catch (e: IOException) {
                directError = e
                null
            }
            if (direct != null && direct.code !in BLOCKED_CODES) return direct
            lastBlocked = direct

            val browser = browserVariant(request)
            val browserTry = try {
                chain.proceed(browser)
            } catch (_: IOException) {
                null
            }
            if (browserTry != null) {
                if (browserTry.code !in BLOCKED_CODES) {
                    lastBlocked?.close()
                    return browserTry
                }
                lastBlocked?.close()
                lastBlocked = browserTry
            }

            // Third rung: fixed allow-listed CORS relays fetch the URL for us.
            // They are tried one by one, with their own budget so a slow relay
            // cannot consume the time reserved for the IP-proxy rung.
            val relayDeadline = System.currentTimeMillis() + CORS_BUDGET_MS
            for (relay in CorsRelays.ordered(MAX_CORS_RELAYS)) {
                if (System.currentTimeMillis() >= relayDeadline) break
                val wrapped = relay.wrap(request.url.toString())
                val relayed = try {
                    corsClient.newCall(
                        Request.Builder()
                            .url(wrapped)
                            .header("User-Agent", USER_AGENT)
                            .header("Accept", "*/*")
                            .build()
                    ).execute()
                } catch (_: IOException) {
                    null
                }
                if (relayed != null) {
                    if (relayed.code !in BLOCKED_CODES) {
                        lastBlocked?.close()
                        return relayed
                    }
                    lastBlocked?.close()
                    lastBlocked = relayed
                }
                CorsRelays.markFailed(relay.key)
            }

            val deadline = System.currentTimeMillis() + PROXY_BUDGET_MS
            for (endpoint in ProxyDirectory.ordered(MAX_PROXY_HOPS)) {
                if (System.currentTimeMillis() >= deadline) break
                val hop = try {
                    proxyClient(endpoint).newCall(browser).execute()
                } catch (_: IOException) {
                    null
                }
                if (hop != null) {
                    if (hop.code !in BLOCKED_CODES) {
                        lastBlocked?.close()
                        return hop
                    }
                    lastBlocked?.close()
                    lastBlocked = hop
                }
                // A proxy that refused or timed out is dropped for the session.
                ProxyDirectory.markFailed(endpoint.socketAddress())
            }

            lastBlocked?.let { return it }
            throw directError ?: IOException("every route was refused")
        }
    }

    /** Single client: direct first, free proxies only as a fallback ladder. */
    fun client(): OkHttpClient = OkHttpClient.Builder()
        .dns(SafeDns)
        // The ladder owns proxy selection; the base call itself is direct so
        // the first attempt never pays a proxy penalty.
        .proxy(Proxy.NO_PROXY)
        .addInterceptor(RouteEscalator())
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
