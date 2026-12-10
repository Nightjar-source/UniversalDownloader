package com.karrar.downloadmanager

import com.karrar.downloadmanager.feature.browser.parseSiteColor
import com.karrar.downloadmanager.feature.browser.relativeLuminance
import com.karrar.downloadmanager.feature.browser.resolveSiteChrome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The status bar follows the page, so these tests pin the parts that keep it
 * safe: only our own #rgb/#rrggbb format is trusted, theme-color wins over the
 * painted header, and icon contrast is derived from real luminance.
 */
class SiteChromeTest {

    @Test
    fun `six digit hex keeps its exact colour`() {
        assertEquals(0xFFFF69B4.toInt(), parseSiteColor("#ff69b4"))
        assertEquals(0xFF000000.toInt(), parseSiteColor("#000000"))
        assertEquals(0xFFFFFFFF.toInt(), parseSiteColor("#FFFFFF"))
    }

    @Test
    fun `three digit hex expands like css`() {
        assertEquals(0xFFAABBCC.toInt(), parseSiteColor("#abc"))
        assertEquals(0xFF000000.toInt(), parseSiteColor("#000"))
    }

    @Test
    fun `anything a hostile page could inject is rejected`() {
        assertNull(parseSiteColor(null))
        assertNull(parseSiteColor(""))
        assertNull(parseSiteColor("red"))
        assertNull(parseSiteColor("rgb(255, 0, 0)"))
        assertNull(parseSiteColor("url(javascript:alert(1))"))
        assertNull(parseSiteColor("#ffff"))
        assertNull(parseSiteColor("#gggggg"))
        assertNull(parseSiteColor("#" + "a".repeat(40)))
    }

    @Test
    fun `luminance separates light and dark surfaces`() {
        assertTrue(relativeLuminance(0xFFFFFFFF.toInt()) > 0.5)
        assertFalse(relativeLuminance(0xFF000000.toInt()) > 0.5)
        // Hot pink is mid-tone (~0.35), not "light": the crossover still puts
        // dark icons there because black wins on contrast.
        val pink = relativeLuminance(0xFFFF69B4.toInt())
        assertTrue(pink in 0.2..0.5)
    }

    @Test
    fun `theme-color wins over the painted header`() {
        val chrome = resolveSiteChrome("#ff69b4", "#101010", "light")!!
        assertEquals(0xFFFF69B4.toInt(), chrome.barColor)
        assertTrue(chrome.lightStatusIcons)
    }

    @Test
    fun `painted solid header is used when the page has no theme-color`() {
        val chrome = resolveSiteChrome("", "#121212", "light")!!
        assertEquals(0xFF121212.toInt(), chrome.barColor)
        assertFalse(chrome.lightStatusIcons)
    }

    @Test
    fun `photo header with no solid colour leaves the strip transparent`() {
        val chrome = resolveSiteChrome("", "", "dark")!!
        assertNull(chrome.barColor)
        assertFalse(chrome.lightStatusIcons)

        val light = resolveSiteChrome("", "", "light")!!
        assertNull(light.barColor)
        assertTrue(light.lightStatusIcons)
    }

    @Test
    fun `nothing known keeps the app theme`() {
        assertNull(resolveSiteChrome("", "", ""))
        assertNull(resolveSiteChrome("invalid", "also-invalid", null))
    }
}
