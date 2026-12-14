package com.karrar.downloadmanager

import com.karrar.downloadmanager.core.storage.SafeFileNames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SafeFileNamesPropertyTest {

    @Test
    fun `sanitize never returns empty and strips illegal characters`() {
        val rng = Random(2024L)
        repeat(1000) {
            val raw = buildString(rng.nextInt(0, 120)) {
                repeat(length) {
                    val c = rng.nextInt(0, 0x80).toChar()
                    append(c)
                }
            }
            val out = SafeFileNames.sanitize(raw)
            assertTrue(out.isNotEmpty())
            assertFalse(out.contains('\\'))
            assertFalse(out.contains('/'))
            assertFalse(out.contains(':'))
            assertFalse(out.contains('*'))
            assertFalse(out.contains('?'))
            assertFalse(out.contains('"'))
            assertFalse(out.contains('<'))
            assertFalse(out.contains('>'))
            assertFalse(out.contains('|'))
        }
    }

    @Test
    fun `sanitize uses fallback for blank or dot-only`() {
        assertEquals("media", SafeFileNames.sanitize("   "))
        assertEquals("media", SafeFileNames.sanitize("...."))
        assertEquals("custom", SafeFileNames.sanitize("", "custom"))
    }

    @Test
    fun `withExtension adds extension when missing and does not duplicate known`() {
        assertEquals("video.mp4", SafeFileNames.withExtension("video", "video/mp4"))
        assertEquals("song.mp3", SafeFileNames.withExtension("song.mp3", "audio/mpeg"))
        assertEquals("pic.jpg", SafeFileNames.withExtension("pic.jpeg", "image/jpeg"))
    }

    @Test
    fun `extensionForMime returns expected defaults`() {
        assertEquals("mp4", SafeFileNames.extensionForMime("video/mp4"))
        assertEquals("mp3", SafeFileNames.extensionForMime("audio/mpeg"))
        assertEquals("bin", SafeFileNames.extensionForMime("application/octet-stream"))
    }

    @Test
    fun `isAllowedMediaMime matches prefixes`() {
        assertTrue(SafeFileNames.isAllowedMediaMime("video/mp4"))
        assertTrue(SafeFileNames.isAllowedMediaMime("audio/ogg"))
        assertTrue(SafeFileNames.isAllowedMediaMime("image/webp"))
        assertFalse(SafeFileNames.isAllowedMediaMime("text/html"))
        assertFalse(SafeFileNames.isAllowedMediaMime("application/json"))
    }
}
