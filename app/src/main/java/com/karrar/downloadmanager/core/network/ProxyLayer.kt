package com.karrar.downloadmanager.core.network

import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.util.concurrent.CopyOnWriteArrayList

/** One public proxy endpoint, exactly as it is written in the free lists. */
data class ProxyEndpoint(
    val host: String,
    val port: Int,
    val socks: Boolean,
) {
    val key: String get() = (if (socks) "socks5://" else "http://") + host + ":" + port

    fun toJavaProxy(): Proxy = Proxy(
        if (socks) Proxy.Type.SOCKS else Proxy.Type.HTTP,
        InetSocketAddress.createUnresolved(host, port),
    )
}

/**
 * The live proxy list and the user's choice.
 *
 * It is deliberately a singleton read by [DynamicProxySelector]: the OkHttp
 * client is built once, but the list can be replaced at any moment without
 * rebuilding it. Direct is always the last route, so a dead free proxy can
 * slow a request down but can never make it impossible.
 *
 * **Proxies are used only while the user's switch is on.** There is no
 * automatic mode: nothing in this app may flip a request onto a proxy, and
 * nothing may fetch, load or inject a proxy list while [enabled] is false.
 */
object ProxyDirectory {

    @Volatile
    private var enabled: Boolean = false

    @Volatile
    private var country: String? = null

    @Volatile
    private var generation: Int = 0

    private val proxies = CopyOnWriteArrayList<ProxyEndpoint>()

    /** True only when the user asked for proxies in Settings. */
    val isEnabled: Boolean get() = enabled
    val currentCountry: String? get() = country
    val size: Int get() = proxies.size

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

    /** A random few endpoints for one route, never more than [max]. */
    fun pick(max: Int): List<ProxyEndpoint> {
        val snapshot = proxies
        if (!isEnabled || snapshot.isEmpty() || max <= 0) return emptyList()
        if (snapshot.size <= max) return snapshot.toList()
        val start = (Math.random() * snapshot.size).toInt()
        return (0 until max).map { snapshot[(start + it) % snapshot.size] }
    }

    /** A proxy that failed to connect is removed, so it is not retried forever. */
    fun markFailed(address: SocketAddress?) {
        val socket = address as? InetSocketAddress ?: return
        val host = socket.hostString ?: return
        val removed = proxies.removeAll { it.host == host && it.port == socket.port }
        if (removed) generation++
    }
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
 * Hands OkHttp the current proxies and always finishes with a direct route.
 * OkHttp walks the list on connection failures, so dead entries cost a timeout
 * once and are then dropped by [connectFailed].
 */
class DynamicProxySelector : ProxySelector() {

    override fun select(uri: URI): List<Proxy> {
        val picked = ProxyDirectory.pick(1).map { it.toJavaProxy() }
        return if (picked.isEmpty()) listOf(Proxy.NO_PROXY) else picked + Proxy.NO_PROXY
    }

    override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: IOException?) {
        ProxyDirectory.markFailed(sa)
    }
}
