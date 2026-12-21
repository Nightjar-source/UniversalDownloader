package com.karrar.downloadmanager

import com.karrar.downloadmanager.core.network.CorsRelay
import com.karrar.downloadmanager.core.network.CorsRelays
import com.karrar.downloadmanager.core.model.mayRequireLogin
import com.karrar.downloadmanager.core.network.DownloadFailures
import com.karrar.downloadmanager.core.network.ProxyCountries
import com.karrar.downloadmanager.core.network.ProxyDirectory
import com.karrar.downloadmanager.core.network.ProxyEndpoint
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetSocketAddress

/**
 * The proxy pool is a fallback ladder, not a route of its own. These tests pin
 * the promises that make it safe: helper proxies are on by default, they are
 * only offered while the switch is on, and the pool is consulted in order after
 * the direct attempt failed — never instead of it.
 */
class ProxyLayerTest {

    @Before
    fun reset() {
        ProxyDirectory.configure(enabled = true, country = null)
        ProxyDirectory.clear()
        CorsRelays.clearFailed()
    }

    @After
    fun tearDown() {
        ProxyDirectory.configure(enabled = true, country = null)
        ProxyDirectory.clear()
        CorsRelays.clearFailed()
    }

    @Test
    fun `helper proxies are enabled out of the box`() {
        assertTrue(ProxyDirectory.isEnabled)
    }

    @Test
    fun `disabling clears the pool and stops offering routes`() {
        ProxyDirectory.replace(listOf(ProxyEndpoint("1.2.3.4", 8080, socks = false)))

        assertTrue(ProxyDirectory.configure(enabled = false, country = null))

        assertEquals(0, ProxyDirectory.size)
        assertTrue(ProxyDirectory.ordered(3).isEmpty())
    }

    @Test
    fun `ordered returns proxies only while the switch is on`() {
        ProxyDirectory.replace(listOf(ProxyEndpoint("1.2.3.4", 8080, socks = false)))
        assertEquals(1, ProxyDirectory.ordered(6).size)

        ProxyDirectory.configure(enabled = false, country = null)
        ProxyDirectory.replace(listOf(ProxyEndpoint("1.2.3.4", 8080, socks = false)))
        assertTrue(ProxyDirectory.ordered(6).isEmpty())
    }

    @Test
    fun `ordered walks the pool instead of repeating one hop`() {
        ProxyDirectory.replace(
            listOf(
                ProxyEndpoint("1.1.1.1", 8080, socks = false),
                ProxyEndpoint("2.2.2.2", 8080, socks = false),
                ProxyEndpoint("3.3.3.3", 8080, socks = false),
            )
        )

        assertEquals(3, ProxyDirectory.ordered(3).size)

        val first = ProxyDirectory.ordered(1).single()
        val second = ProxyDirectory.ordered(1).single()
        assertTrue(first.key != second.key)
    }

    @Test
    fun `socks entries keep their type`() {
        ProxyDirectory.replace(listOf(ProxyEndpoint("5.6.7.8", 1080, socks = true)))

        val endpoint = ProxyDirectory.ordered(1).single()

        assertTrue(endpoint.socks)
        assertEquals("socks5://5.6.7.8:1080", endpoint.key)
        assertEquals(java.net.Proxy.Type.SOCKS, endpoint.toJavaProxy().type())
    }

    @Test
    fun `a failed proxy is dropped instead of retried forever`() {
        ProxyDirectory.replace(
            listOf(
                ProxyEndpoint("1.2.3.4", 8080, socks = false),
                ProxyEndpoint("9.9.9.9", 3128, socks = false),
            )
        )

        ProxyDirectory.markFailed(InetSocketAddress.createUnresolved("1.2.3.4", 8080))

        assertEquals(1, ProxyDirectory.size)
        assertTrue(ProxyDirectory.ordered(5).none { it.host == "1.2.3.4" })
    }

    @Test
    fun `country codes are normalized and a change clears the old list`() {
        ProxyDirectory.configure(enabled = true, country = "de")
        ProxyDirectory.replace(listOf(ProxyEndpoint("1.2.3.4", 8080, socks = false)))

        assertEquals("DE", ProxyDirectory.currentCountry)
        // Same country again must not wipe a list that is already loaded.
        assertFalse(ProxyDirectory.configure(enabled = true, country = "DE"))
        assertEquals(1, ProxyDirectory.size)

        assertTrue(ProxyDirectory.configure(enabled = true, country = "iq"))
        assertEquals(0, ProxyDirectory.size)
        assertEquals("IQ", ProxyDirectory.currentCountry)
    }

    @Test
    fun `the offered country list is global and localised`() {
        assertTrue(ProxyCountries.codes.contains("IQ"))
        assertTrue(ProxyCountries.codes.size > 40)
        assertTrue(ProxyCountries.label("IQ").isNotBlank())
    }

    @Test
    fun `backup relays keep the requested URLs`() {
        val required = listOf(
            "https://corsproxy.io/?url=",
            "https://api.allorigins.win/raw?url=",
            "https://api.codetabs.com/v1/proxy/?quest=",
            "https://thingproxy.freeboard.io/fetch/",
            "https://cors.eu.org/",
            "https://proxy.cors.sh/",
            "https://cors-anywhere.herokuapp.com/",
            "https://crossorigin.me/",
            "https://yacdn.org/proxy/",
            "https://api.cors.lol/?url=",
            "https://cors-proxy.htmldriven.com/?url=",
            "https://corsproxy.io/?key=f6715296&url=",
            "https://proxy.corsfix.com/?url=",
        )
        val prefixes = CorsRelays.all.map { it.prefix }
        required.forEach { assertTrue(it in prefixes) }
        assertEquals(required.size, CorsRelays.all.size)
    }

    @Test
    fun `a relay encodes the whole target instead of trusting it`() {
        val relay = CorsRelay("test", "https://corsproxy.io/?url=")
        val target = "https://example.com/a?x=1&y=2"

        val wrapped = relay.wrap(target)

        assertTrue(wrapped.startsWith("https://corsproxy.io/?url=https%3A%2F%2Fexample.com"))
        assertTrue(wrapped.contains("%3Fx%3D1%26y%3D2"))
    }

    @Test
    fun `a dead relay is dropped and the rest keep rotating`() {
        val first = CorsRelays.ordered(1).single()
        CorsRelays.markFailed(first.key)

        assertTrue(CorsRelays.ordered(20).none { it.key == first.key })
        assertTrue(CorsRelays.all.size - 1 == CorsRelays.ordered(20).size)

        CorsRelays.clearFailed()
        assertEquals(CorsRelays.all.size, CorsRelays.ordered(20).size)
    }

    @Test
    fun `a failed download publishes one throttled notice`() {
        DownloadFailures.consume()

        DownloadFailures.publish(sourceUrl = "https://site.example/a", loginRequired = false)
        val first = DownloadFailures.inbox.value
        assertNotNull(first)
        assertEquals("https://site.example/a", first?.sourceUrl)
        assertEquals(false, first?.loginRequired)

        // A burst of failures in the same batch must not stack notice bars.
        DownloadFailures.publish(sourceUrl = "https://site.example/b", loginRequired = false)
        assertEquals(first, DownloadFailures.inbox.value)

        DownloadFailures.consume()
        assertNull(DownloadFailures.inbox.value)
    }

    @Test
    fun `a login blocked failure in the same burst upgrades the pending notice`() {
        DownloadFailures.consume()
        DownloadFailures.publish(sourceUrl = "https://site.example/a", loginRequired = false)
        val generic = DownloadFailures.inbox.value
        assertNotNull(generic)

        DownloadFailures.publish(sourceUrl = "https://site.example/b", loginRequired = true)
        val upgraded = DownloadFailures.inbox.value
        assertNotNull(upgraded)
        assertTrue(upgraded!!.id != generic!!.id)
        assertTrue(upgraded.loginRequired)
        assertEquals("https://site.example/b", upgraded.sourceUrl)

        DownloadFailures.consume()
        assertNull(DownloadFailures.inbox.value)
    }

    @Test
    fun `auth and sign in failures are marked as login hints`() {
        assertTrue(com.karrar.downloadmanager.core.model.AppError.Http(401).mayRequireLogin())
        assertTrue(com.karrar.downloadmanager.core.model.AppError.Http(403).mayRequireLogin())
        assertFalse(com.karrar.downloadmanager.core.model.AppError.Http(404).mayRequireLogin())
        assertFalse(com.karrar.downloadmanager.core.model.AppError.Network.mayRequireLogin())
        assertTrue(
            com.karrar.downloadmanager.core.model.AppError.Engine(
                "The server returned a web page instead of the media file. Sign-in, region or bot protection blocked it."
            ).mayRequireLogin()
        )
        assertTrue(
            com.karrar.downloadmanager.core.model.AppError.Engine(
                "أعاد الخادم صفحة ويب بدل ملف الوسائط. منعه تسجيل الدخول أو حماية المنطقة أو البوتات."
            ).mayRequireLogin()
        )
        assertFalse(
            com.karrar.downloadmanager.core.model.AppError.Engine("unsupported url").mayRequireLogin()
        )
    }
}
