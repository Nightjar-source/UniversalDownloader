package com.karrar.downloadmanager.core.network

import android.content.Context
import com.karrar.downloadmanager.core.security.SafeDns
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/** What the settings screen shows about the proxy layer. */
data class ProxyStatus(
    val enabled: Boolean = false,
    val country: String? = null,
    val count: Int = 0,
    val loading: Boolean = false,
    val failed: Boolean = false,
)

/**
 * Keeps [ProxyDirectory] fed from free, public proxy lists — the same sources
 * the plan names — with a small on-disk cache so a restart does not need the
 * network. Paid providers are never touched.
 *
 * The list is only ever a *help* for a site that refuses the direct route:
 * [DynamicProxySelector] always ends with a direct connection.
 */
class ProxyRepository(
    context: Context,
    private val scope: CoroutineScope,
) {
    private val app = context.applicationContext
    private val cacheFile = File(app.filesDir, "proxy-cache.txt")
    private val mutex = Mutex()

    private val _status = MutableStateFlow(ProxyStatus())
    val status: StateFlow<ProxyStatus> = _status.asStateFlow()

    private var job: Job? = null

    // Fetching the list must never go through the proxy it is fetching.
    private val client = OkHttpClient.Builder()
        .dns(SafeDns)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .build()

    init {
        _status.value = ProxyStatus(count = ProxyDirectory.size, enabled = ProxyDirectory.isEnabled)
        // The helper proxies are on by default; `sync()` loads the cached list
        // (or refreshes it) as soon as the stored setting arrives. Switching
        // them off cancels the fetch, clears every route and deletes the cache.
    }

    /** Called whenever the stored setting changes. */
    fun sync(enabled: Boolean, country: String?) {
        val changed = ProxyDirectory.configure(enabled, country)
        if (!enabled) {
            // Switch off: stop any fetch, forget every route, drop the cache.
            // The app returns to plain direct connections with nothing left.
            job?.cancel()
            job = null
            ProxyDirectory.clear()
            runCatching { if (cacheFile.isFile) cacheFile.delete() }
            publish()
            return
        }
        // Reuse a still-valid on-disk list before paying for a refresh.
        if (!changed && ProxyDirectory.size == 0) loadCache()
        if (changed || ProxyDirectory.size == 0) refresh()
        publish()
    }

    fun refresh() {
        if (job?.isActive == true) return
        job = scope.launch {
            mutex.withLock {
                _status.value = _status.value.copy(loading = true, failed = false)
                val country = ProxyDirectory.currentCountry
                val found = withContext(Dispatchers.IO) { fetch(country) }
                if (found.isNotEmpty()) {
                    ProxyDirectory.replace(found)
                    saveCache(found)
                }
                publish(failed = found.isEmpty())
            }
        }
    }

    private fun publish(failed: Boolean = false) {
        _status.value = ProxyStatus(
            enabled = ProxyDirectory.isEnabled,
            country = ProxyDirectory.currentCountry,
            count = ProxyDirectory.size,
            loading = false,
            failed = failed,
        )
    }

    private fun fetch(country: String?): List<ProxyEndpoint> {
        val sources = if (country != null) {
            listOf(
                "https://raw.githubusercontent.com/proxifly/free-proxy-list/main/proxies/countries/$country/data.txt",
            )
        } else {
            listOf(
                "https://raw.githubusercontent.com/proxifly/free-proxy-list/main/proxies/all/data.txt",
                "https://raw.githubusercontent.com/TheSpeedX/PROXY-List/master/http.txt",
                "https://raw.githubusercontent.com/TheSpeedX/PROXY-List/master/socks5.txt",
                "https://raw.githubusercontent.com/monosans/proxy-list/main/proxies/http.txt",
                "https://raw.githubusercontent.com/monosans/proxy-list/main/proxies/socks5.txt",
            )
        }

        val result = ArrayList<ProxyEndpoint>(MAX_PROXIES)
        for (source in sources) {
            val text = download(source) ?: continue
            parse(text, result)
            if (result.size >= MIN_USEFUL) break
        }
        return result.distinctBy { it.key }.take(MAX_PROXIES)
    }

    private fun download(url: String): String? = runCatching {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", RequestIdentities.mobileBrowser.userAgent)
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use null
            val length = response.body?.contentLength() ?: -1L
            if (length > MAX_LIST_BYTES) return@use null
            response.body?.string()
        }
    }.getOrNull()

    private fun parse(text: String, out: MutableList<ProxyEndpoint>) {
        text.lineSequence().take(MAX_LINES).forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEach
            val endpoint = parseLine(line) ?: return@forEach
            if (out.size < MAX_PROXIES) out += endpoint
        }
    }

    private fun parseLine(line: String): ProxyEndpoint? {
        val lower = line.lowercase()
        val socks = lower.startsWith("socks5://") || lower.startsWith("socks4://") ||
            lower.startsWith("socks://")
        val withoutScheme = line.substringAfter("://", line)
        if (withoutScheme.contains('@')) return null // authenticated: unsupported
        val host = withoutScheme.substringBeforeLast(':', "").trim()
        val port = withoutScheme.substringAfterLast(':', "").toIntOrNull() ?: return null
        if (host.isEmpty() || host.length > 255 || port !in 1..65535) return null
        if (host.any { it.isWhitespace() || it == '/' }) return null
        if (isPrivate(host)) return null
        return ProxyEndpoint(host, port, socks)
    }

    private fun isPrivate(host: String): Boolean {
        if (host.equals("localhost", ignoreCase = true)) return true
        val parts = host.split('.')
        if (parts.size != 4 || parts.any { it.toIntOrNull() == null }) return false
        val first = parts[0].toInt()
        val second = parts[1].toInt()
        return first == 0 || first == 10 || first == 127 ||
            (first == 169 && second == 254) ||
            (first == 172 && second in 16..31) ||
            (first == 192 && second == 168) ||
            first >= 224
    }

    private fun saveCache(list: List<ProxyEndpoint>) {
        runCatching {
            val body = buildString {
                append("#ts=").append(System.currentTimeMillis()).append('\n')
                list.forEach { append(it.key).append('\n') }
            }
            cacheFile.writeText(body)
        }
    }

    private fun loadCache() {
        runCatching {
            if (!cacheFile.isFile) return
            if (System.currentTimeMillis() - cacheFile.lastModified() > CACHE_MAX_AGE_MS) return
            val lines = cacheFile.readLines()
            val parsed = lines.drop(1).mapNotNull { parseLine(it.trim()) }
            if (parsed.isNotEmpty()) ProxyDirectory.replace(parsed)
        }
    }

    private companion object {
        const val MAX_PROXIES = 400
        const val MIN_USEFUL = 20
        const val MAX_LINES = 20_000
        const val MAX_LIST_BYTES = 3L * 1024 * 1024
        const val CACHE_MAX_AGE_MS = 12L * 60 * 60 * 1000
    }
}
