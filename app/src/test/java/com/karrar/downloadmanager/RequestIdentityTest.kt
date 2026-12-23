package com.karrar.downloadmanager

import com.karrar.downloadmanager.core.network.RequestIdentities
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The identity table is the first, cheapest step past a site that rejects an
 * unknown client. It must never leak an app agent into the visible browser.
 */
class RequestIdentityTest {

    @Test
    fun `known platforms get their own app identity`() {
        assertTrue(RequestIdentities.forHost("www.youtube.com").userAgent.contains("youtube"))
        assertTrue(RequestIdentities.forHost("www.instagram.com").userAgent.contains("Instagram"))
        assertTrue(RequestIdentities.forHost("www.tiktok.com").userAgent.contains("musically"))
    }

    @Test
    fun `chinese platforms get a chinese locale`() {
        val bilibili = RequestIdentities.forHost("www.bilibili.com")
        assertEquals("zh-CN,zh;q=0.9,en;q=0.8", bilibili.acceptLanguage)
        assertTrue(RequestIdentities.forHost("www.xiaohongshu.com").userAgent.contains("xhs"))
    }

    @Test
    fun `host matching ignores case and port`() {
        assertTrue(
            RequestIdentities.forHost("WWW.BILIBILI.COM:443").userAgent
                .contains("Chrome")
        )
    }

    @Test
    fun `an unknown host still gets a modern browser`() {
        val identity = RequestIdentities.forHost("weird.example")
        assertTrue(identity.userAgent.startsWith("Mozilla/5.0"))
    }

    @Test
    fun `chrome identities expose matching client hints and app agents do not`() {
        val browser = RequestIdentities.browserForHost("www.example.com")
        val hints = RequestIdentities.clientHints(browser.userAgent)
        assertEquals("?1", hints["Sec-CH-UA-Mobile"])
        assertEquals("\"Android\"", hints["Sec-CH-UA-Platform"])
        assertTrue(hints["Sec-CH-UA"]!!.contains("Google Chrome"))
        assertTrue(RequestIdentities.clientHints("facebookexternalhit/1.1").isEmpty())
        assertTrue(RequestIdentities.clientHints(RequestIdentities.forHost("www.instagram.com").userAgent).isEmpty())
    }

    @Test
    fun `the visible browser never pretends to be an app`() {
        val browser = RequestIdentities.browserForHost("www.instagram.com")
        assertTrue(browser.userAgent.startsWith("Mozilla/5.0"))
        assertFalse(browser.userAgent.contains("Instagram"))
        // The locale still follows the destination.
        assertEquals("en-US,en;q=0.9", browser.acceptLanguage)
    }
}
