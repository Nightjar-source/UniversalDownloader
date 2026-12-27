package com.karrar.downloadmanager

import com.karrar.downloadmanager.platform.adapters.FacebookAdapter
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Test

/** Canonical Facebook page requests: tracking stripped, destination intact. */
class FacebookAdapterTest {

    private val adapter = FacebookAdapter()

    @Test
    fun `watch link keeps its path and drops tracking`() {
        val url = "https://www.facebook.com/watch/?v=123456&t=track".toHttpUrl()
        assertEquals("https://www.facebook.com/watch/?v=123456", adapter.canonicalPage(url))
    }

    @Test
    fun `fb watch short link is followed as is`() {
        val url = "https://fb.watch/abcdef123/?fbclid=x".toHttpUrl()
        assertEquals("https://fb.watch/abcdef123/", adapter.canonicalPage(url))
    }

    @Test
    fun `reel keeps its path without the fragment`() {
        val url = "https://www.facebook.com/reel/98765#fragment".toHttpUrl()
        assertEquals("https://www.facebook.com/reel/98765", adapter.canonicalPage(url))
    }
}
