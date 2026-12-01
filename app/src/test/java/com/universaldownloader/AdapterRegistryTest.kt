package com.universaldownloader

import com.universaldownloader.core.model.SupportStatus
import com.universaldownloader.platform.adapters.AdapterRegistry
import com.universaldownloader.platform.adapters.PlatformCatalog
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdapterRegistryTest {

    private val registry = AdapterRegistry()

    @Test
    fun `selects direct media adapter for video extension`() {
        val adapter = registry.select("https://cdn.example.com/clip.mp4".toHttpUrl())
        assertEquals("direct", adapter.platformId)
        assertTrue(adapter.canHandle("https://cdn.example.com/clip.mp4".toHttpUrl()))
    }

    @Test
    fun `does not claim direct media for html page`() {
        assertFalse(registry.directAdapter.canHandle("https://example.com/watch?v=1".toHttpUrl()))
    }

    @Test
    fun `recognises catalog domains without claiming support`() {
        val adapter = registry.select("https://www.youtube.com/watch?v=abc".toHttpUrl())
        assertEquals("youtube", adapter.platformId)
        assertEquals(SupportStatus.DISABLED, adapter.capabilities().status)
        assertFalse(adapter.capabilities().supportsDirectDownload)
    }

    @Test
    fun `recognises short domains`() {
        assertEquals("youtube", registry.select("https://youtu.be/abc".toHttpUrl()).platformId)
        assertEquals("x", registry.select("https://t.co/abc".toHttpUrl()).platformId)
    }

    @Test
    fun `unknown host falls back to direct adapter`() {
        assertEquals("direct", registry.select("https://unknown.example/a.bin".toHttpUrl()).platformId)
    }

    @Test
    fun `no platform is falsely verified`() {
        PlatformCatalog.definitions.forEach {
            assert(it.status != SupportStatus.VERIFIED) { "${it.id} must not claim VERIFIED without evidence" }
        }
    }

    @Test
    fun `catalog covers all documented platforms`() {
        assertTrue(PlatformCatalog.definitions.size >= 38)
    }
}
