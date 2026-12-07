package com.karrar.downloadmanager

import com.karrar.downloadmanager.core.security.EngineErrorText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineErrorTextTest {

    @Test
    fun `strips ANSI colour codes`() {
        val text = EngineErrorText.sanitize(
            RuntimeException("\u001B[0;31mERROR:\u001B[0m unable to extract player response")
        )
        assertEquals("ERROR: unable to extract player response", text)
    }

    @Test
    fun `removes full urls with signed parameters`() {
        val text = EngineErrorText.sanitize(
            RuntimeException("failed on https://cdn.example.com/v.mp4?token=SECRET&sig=abc")
        )
        assertFalse(text.contains("SECRET"))
        assertFalse(text.contains("cdn.example.com"))
        assertTrue(text.contains("<url>"))
    }

    @Test
    fun `keeps only the first non-blank line`() {
        val text = EngineErrorText.sanitize(
            RuntimeException("\n\n  first line  \nsecond line")
        )
        assertEquals("first line", text)
    }

    @Test
    fun `caps very long output`() {
        val text = EngineErrorText.sanitize(RuntimeException("x".repeat(500)))
        assertTrue(text.length <= 400)
        assertTrue(text.endsWith("…"))
    }

    @Test
    fun `uses fallback for missing or blank messages`() {
        assertEquals("fallback", EngineErrorText.sanitize(null, "fallback"))
        assertEquals("fallback", EngineErrorText.sanitize(RuntimeException("   \n "), "fallback"))
        assertEquals("", EngineErrorText.sanitize(null))
    }

    @Test
    fun `names the type of a bare obfuscated class token`() {
        val text = EngineErrorText.sanitize(NoClassDefFoundError("no0"))
        assertEquals("NoClassDefFoundError: no0", text)
    }

    @Test
    fun `appends the underlying cause of a wrapped failure`() {
        val text = EngineErrorText.sanitize(
            RuntimeException("failed to initialize", NoClassDefFoundError("moo"))
        )
        assertTrue(text.contains("failed to initialize"))
        assertTrue(text.contains("NoClassDefFoundError: moo"))
    }
}
