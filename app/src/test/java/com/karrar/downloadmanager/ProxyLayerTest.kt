package com.karrar.downloadmanager

import com.karrar.downloadmanager.core.network.DynamicProxySelector
import com.karrar.downloadmanager.core.network.ProxyCountries
import com.karrar.downloadmanager.core.network.ProxyDirectory
import com.karrar.downloadmanager.core.network.ProxyEndpoint
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URI

/**
 * The selector is the only place a free proxy can enter a request. These tests
 * pin the two promises that make it safe: it is inert while off, and direct is
 * always the final route so a dead proxy can never block a download.
 */
class ProxyLayerTest {

    private val uri = URI("https://example.com/file.mp4")

    @Before
    fun reset() {
        ProxyDirectory.clearAuto()
        ProxyDirectory.configure(enabled = false, country = null)
        ProxyDirectory.clear()
    }

    @After
    fun tearDown() {
        ProxyDirectory.clearAuto()
        ProxyDirectory.configure(enabled = false, country = null)
        ProxyDirectory.clear()
    }

    @Test
    fun `disabled means direct only`() {
        ProxyDirectory.replace(listOf(ProxyEndpoint("1.2.3.4", 8080, socks = false)))

        val routes = DynamicProxySelector().select(uri)

        assertEquals(listOf(Proxy.NO_PROXY), routes)
    }

    @Test
    fun `enabled offers a proxy and still ends with direct`() {
        ProxyDirectory.configure(enabled = true, country = null)
        ProxyDirectory.replace(listOf(ProxyEndpoint("1.2.3.4", 8080, socks = false)))

        val routes = DynamicProxySelector().select(uri)

        assertEquals(2, routes.size)
        assertEquals(Proxy.Type.HTTP, routes.first().type())
        assertEquals(Proxy.NO_PROXY, routes.last())
    }

    @Test
    fun `socks entries keep their type`() {
        ProxyDirectory.configure(enabled = true, country = null)
        ProxyDirectory.replace(listOf(ProxyEndpoint("5.6.7.8", 1080, socks = true)))

        val proxy = DynamicProxySelector().select(uri).first()

        assertEquals(Proxy.Type.SOCKS, proxy.type())
    }

    @Test
    fun `a failed proxy is dropped instead of retried forever`() {
        ProxyDirectory.configure(enabled = true, country = null)
        ProxyDirectory.replace(
            listOf(
                ProxyEndpoint("1.2.3.4", 8080, socks = false),
                ProxyEndpoint("9.9.9.9", 3128, socks = false),
            )
        )

        ProxyDirectory.markFailed(InetSocketAddress.createUnresolved("1.2.3.4", 8080))

        assertEquals(1, ProxyDirectory.size)
        assertTrue(ProxyDirectory.pick(5).none { it.host == "1.2.3.4" })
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
    fun `auto fallback offers a proxy even while the switch is off`() {
        ProxyDirectory.configure(enabled = false, country = null)
        ProxyDirectory.replace(listOf(ProxyEndpoint("1.2.3.4", 8080, socks = false)))
        assertFalse(ProxyDirectory.isEnabled)

        assertTrue("a listed proxy can carry the retry", ProxyDirectory.requestAuto())
        assertTrue(ProxyDirectory.isEnabled)
        val routes = DynamicProxySelector().select(uri)
        assertEquals(2, routes.size)
        assertEquals(Proxy.Type.HTTP, routes.first().type())
        assertEquals(Proxy.NO_PROXY, routes.last())

        // Activating twice must not loop or change the route set.
        assertTrue(ProxyDirectory.requestAuto())
        assertEquals(2, DynamicProxySelector().select(uri).size)
    }

    @Test
    fun `a first block waits for the list and then retries`() {
        ProxyDirectory.configure(enabled = false, country = null)
        val started = System.currentTimeMillis()
        assertFalse("nothing to retry with yet", ProxyDirectory.requestAuto())
        assertTrue(ProxyDirectory.isAuto)
        assertFalse("an empty list never becomes a route", ProxyDirectory.awaitList(150))

        ProxyDirectory.replace(listOf(ProxyEndpoint("1.2.3.4", 8080, socks = false)))
        assertTrue(ProxyDirectory.awaitList(0))
        assertEquals(2, DynamicProxySelector().select(uri).size)
        assertTrue(System.currentTimeMillis() - started < 5_000)
    }

    @Test
    fun `the offered country list is global and localised`() {
        assertTrue(ProxyCountries.codes.contains("IQ"))
        assertTrue(ProxyCountries.codes.size > 40)
        assertTrue(ProxyCountries.label("IQ").isNotBlank())
    }
}
