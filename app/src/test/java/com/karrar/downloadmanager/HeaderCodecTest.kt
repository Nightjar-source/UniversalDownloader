package com.karrar.downloadmanager

import com.karrar.downloadmanager.core.model.HeaderCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Session credentials can never reach persistence or replay from old data. */
class HeaderCodecTest {

    @Test
    fun `encode strips cookie authorization proxy authorization and set cookie`() {
        val payload = HeaderCodec.encode(
            mapOf(
                "Referer" to "https://example.com/",
                "User-Agent" to "agent",
                "Cookie" to "session=abc",
                "cookie" to "session=abc",
                "Authorization" to "Bearer x",
                "authorization" to "Bearer x",
                "Proxy-Authorization" to "Basic x",
                "Set-Cookie" to "a=b",
            ),
        )
        assertTrue(payload != null)
        assertFalse(payload!!.contains("session=abc"))
        assertFalse(payload.contains("Bearer x"))
        assertFalse(payload.contains("Basic x"))
        assertFalse(payload.contains("a=b"))
        assertTrue(payload.contains("Referer"))
        assertTrue(payload.contains("User-Agent"))
    }

    @Test
    fun `decode strips blocked headers from older persisted rows`() {
        val raw = org.json.JSONObject()
            .put("Referer", "https://example.com/")
            .put("Cookie", "session=abc")
            .put("Authorization", "Bearer x")
            .toString()
        val decoded = HeaderCodec.decode(raw)
        assertEquals(mapOf("Referer" to "https://example.com/"), decoded)
    }

    @Test
    fun `encode returns null when only blocked headers were given`() {
        val payload = HeaderCodec.encode(mapOf("Cookie" to "x=y", "Authorization" to "a"))
        assertEquals(null, payload)
    }
}
