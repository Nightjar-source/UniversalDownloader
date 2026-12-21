package com.karrar.downloadmanager.core.network

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.InetSocketAddress

/** One public proxy endpoint, exactly as it is written in the free lists. */
data class ProxyEndpoint(
    val host: String,
    val port: Int,
    val socks: Boolean,
) {
    val key: String get() = (if (socks) "socks5://" else "http://") + host + ":" + port

    fun toJavaProxy(): java.net.Proxy = java.net.Proxy(
        if (socks) java.net.Proxy.Type.SOCKS else java.net.Proxy.Type.HTTP,
        InetSocketAddress.createUnresolved(host, port),
    )

    fun socketAddress(): InetSocketAddress =
        InetSocketAddress.createUnresolved(host, port)
}

/**
 * The live free-proxy list.
 *
 * Proxies are **helpers**, never a requirement: every request starts on the
 * direct route and only a refused/blocked answer moves it down the ladder
 * (`direct → browser identity → free proxy 1 → proxy 2 → …`). A dead proxy can
 * therefore cost latency, never a download.
 *
 * The switch is **on by default**. Turning it off in Settings aborts a pending
 * list fetch, forgets every endpoint and deletes the on-disk cache, so the app
 * goes back to plain direct connections with nothing left behind.
 */
object ProxyDirectory {

    @Volatile
    private var enabled: Boolean = true

    @Volatile
    private var country: String? = null

    @Volatile
    private var generation: Int = 0

    private val proxies = java.util.concurrent.CopyOnWriteArrayList<ProxyEndpoint>()

    /** Rotates through the pool so the same first entry is not always probed. */
    private val cursor = java.util.concurrent.atomic.AtomicInteger(0)

    /** True while the helper proxy ladder may be used. */
    val isEnabled: Boolean get() = enabled
    val currentCountry: String? get() = country
    val size: Int get() = proxies.size
    val listGeneration: Int get() = generation

    /** True when the settings changed in a way that needs a fresh list. */
    fun configure(enabled: Boolean, country: String?): Boolean {
        val normalized = country?.trim()?.uppercase()?.takeIf { it.length == 2 }
        val changed = this.enabled != enabled || this.country != normalized
        if (changed) {
            this.enabled = enabled
            this.country = normalized
            if (!enabled || changed) {
                proxies.clear()
                generation++
            }
        }
        return changed
    }

    fun replace(list: List<ProxyEndpoint>) {
        val seen = HashSet<String>(list.size)
        val clean = list.filter { it.host.isNotBlank() && it.port in 1..65535 }
            .filter { seen.add(it.key) }
        proxies.clear()
        proxies.addAll(clean)
        generation++
    }

    fun clear() {
        if (proxies.isNotEmpty()) {
            proxies.clear()
            generation++
        }
    }

    /**
     * Up to [max] endpoints in the order they should be tried. The starting
     * point rotates on every call, so a long list is covered across requests
     * instead of always spending the timeout budget on the same first hop.
     */
    fun ordered(max: Int): List<ProxyEndpoint> {
        val snapshot = proxies
        if (!isEnabled || snapshot.isEmpty() || max <= 0) return emptyList()
        val size = snapshot.size
        val start = Math.floorMod(cursor.getAndIncrement(), size)
        return (0 until minOf(max, size)).map { snapshot[(start + it) % size] }
    }

    /** A random few endpoints for one route, never more than [max]. */
    fun pick(max: Int): List<ProxyEndpoint> = ordered(max)

    /** A proxy that failed to answer is removed, so it is not retried forever. */
    fun markFailed(address: InetSocketAddress?) {
        val socket = address ?: return
        val host = socket.hostString ?: return
        val removed = proxies.removeAll { it.host == host && it.port == socket.port }
        if (removed) generation++
    }
}

/**
 * An HTTPS relay that fetches the target URL on the app's behalf. The target is
 * appended URL-encoded to a fixed prefix, so no user input can turn this into an
 * open proxy: the relay host is allow-listed here and never comes from a URL.
 */
data class CorsRelay(val key: String, val prefix: String) {
    fun wrap(target: String): String =
        prefix + java.net.URLEncoder.encode(target, "UTF-8")
}

/**
 * Backup relays for the cases an IP:port proxy cannot help with — for example a
 * site that blocks the proxy's country or a CDN that refuses CONNECT requests.
 * These are a *later* rung, not a new default route: direct → browser identity →
 * these relays → free IP proxies. A relay that fails is dropped for the session.
 */
object CorsRelays {
    private val relays = listOf(
        CorsRelay("corsproxy", "https://corsproxy.io/?url="),
        CorsRelay("allorigins", "https://api.allorigins.win/raw?url="),
        CorsRelay("codetabs", "https://api.codetabs.com/v1/proxy/?quest="),
        CorsRelay("thingproxy", "https://thingproxy.freeboard.io/fetch/"),
        CorsRelay("cors-eu", "https://cors.eu.org/"),
        CorsRelay("cors-sh", "https://proxy.cors.sh/"),
        CorsRelay("cors-anywhere", "https://cors-anywhere.herokuapp.com/"),
        CorsRelay("crossorigin", "https://crossorigin.me/"),
        CorsRelay("yacdn", "https://yacdn.org/proxy/"),
        CorsRelay("cors-lol", "https://api.cors.lol/?url="),
        CorsRelay("htmldriven", "https://cors-proxy.htmldriven.com/?url="),
        CorsRelay("corsproxy-key", "https://corsproxy.io/?key=f6715296&url="),
        CorsRelay("corsfix", "https://proxy.corsfix.com/?url="),
    )

    private val failed = java.util.concurrent.CopyOnWriteArrayList<String>()
    private val cursor = java.util.concurrent.atomic.AtomicInteger(0)

    /** All configured relays, useful for settings/tests. */
    val all: List<CorsRelay> get() = relays

    /** Up to [max] still-working relays, starting point rotating per call. */
    fun ordered(max: Int): List<CorsRelay> {
        if (max <= 0) return emptyList()
        val usable = relays.filterNot { it.key in failed }
        if (usable.isEmpty()) return emptyList()
        val start = Math.floorMod(cursor.getAndIncrement(), usable.size)
        return (0 until minOf(max, usable.size)).map { usable[(start + it) % usable.size] }
    }

    /** A relay that refused or timed out is not probed again in this session. */
    fun markFailed(key: String) {
        if (key !in failed) failed.add(key)
    }

    /** For settings changes and tests: forget the dead-relay memory. */
    fun clearFailed() = failed.clear()
}

/**
 * Exit countries offered in Settings. Every code has a per-country free list;
 * the list is broad on purpose, not Iraq-only.
 */
object ProxyCountries {
    val codes: List<String> = listOf(
        "IQ", "SA", "AE", "EG", "TR", "JO", "KW", "QA", "OM", "BH",
        "MA", "DZ", "TN", "LY", "SD", "YE", "PS", "SY", "LB",
        "DE", "NL", "GB", "FR", "ES", "IT", "PL", "SE", "CH",
        "US", "CA", "BR", "MX", "AR",
        "IN", "ID", "PK", "BD", "PH", "VN", "TH",
        "JP", "KR", "CN", "HK", "TW", "SG", "MY",
        "RU", "UA", "KZ", "NG", "KE", "ZA", "AU", "NZ",
    )

    /** Localized country name, so Arabic shows "العراق" without extra strings. */
    fun label(code: String): String = runCatching {
        java.util.Locale.Builder().setRegion(code).build()
            .getDisplayCountry(java.util.Locale.getDefault())
    }.getOrDefault(code)
}

/**
 * One notice channel for a failed download, so the UI can show the app's own
 * rounded notice bar instead of a system toast. Throttled: a batch of failed
 * items must not stack several bars on top of each other.
 */
/** A failed download the UI can turn into an actionable notice. */
data class FailedDownloadNotice(
    val id: Long,
    val sourceUrl: String? = null,
    val loginRequired: Boolean = false,
)

object DownloadFailures {
    private val _inbox = MutableStateFlow<FailedDownloadNotice?>(null)
    val inbox: StateFlow<FailedDownloadNotice?> = _inbox.asStateFlow()

    @Volatile
    private var lastAt = 0L

    // Monotonic notice id: two failures inside the same millisecond still get
    // distinct ids, so the UI never mistakes an upgraded notice for the old one.
    private val nextId = java.util.concurrent.atomic.AtomicLong(0L)

    // Not named `notify`: that clashes with java.lang.Object.notify() at the
    // JVM level (accidental override) and fails compilation.
    fun publish(sourceUrl: String? = null, loginRequired: Boolean = false) {
        val now = System.currentTimeMillis()
        if (now - lastAt < 2_500L) {
            // A login-blocked failure in the same burst is more useful than the
            // generic one; upgrade the pending notice so its action appears.
            val current = _inbox.value
            if (loginRequired && current != null && !current.loginRequired) {
                _inbox.value = FailedDownloadNotice(
                    id = nextId.incrementAndGet(),
                    sourceUrl = sourceUrl ?: current.sourceUrl,
                    loginRequired = true,
                )
            }
            return
        }
        lastAt = now
        _inbox.value = FailedDownloadNotice(nextId.incrementAndGet(), sourceUrl, loginRequired)
    }

    fun consume() {
        _inbox.value = null
        // The next failure after a dismissed notice must be announced at once.
        lastAt = 0L
    }
}
