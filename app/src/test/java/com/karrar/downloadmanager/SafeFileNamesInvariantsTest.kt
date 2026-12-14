package com.karrar.downloadmanager

import com.karrar.downloadmanager.core.storage.SafeFileNames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SafeFileNamesInvariantsTest {

    @Test
    fun sanitize_removesIllegalCharsAndNeverEmpty() {
        val raw = "a\\b/c:d*e?f\"g<h>i|j"
        val out = SafeFileNames.sanitize(raw)
        assertTrue(out.isNotEmpty())
        assertFalse(out.contains("\\"))
        assertFalse(out.contains("/"))
        assertFalse(out.contains(":"))
        assertFalse(out.contains("*"))
        assertFalse(out.contains("?"))
        assertFalse(out.contains("\""))
        assertFalse(out.contains("<"))
        assertFalse(out.contains(">"))
        assertFalse(out.contains("|"))
    }

    @Test
    fun sanitize_fallbacksForBlankOrDots() {
        assertEquals("media", SafeFileNames.sanitize("   "))
        assertEquals("media", SafeFileNames.sanitize("...."))
        assertEquals("custom", SafeFileNames.sanitize("", "custom"))
    }

    @Test
    fun withExtension_behavesPredictably() {
        assertEquals("video.mp4", SafeFileNames.withExtension("video", "video/mp4"))
        assertEquals("song.mp3", SafeFileNames.withExtension("song.mp3", "audio/mpeg"))
        assertEquals("pic.jpg", SafeFileNames.withExtension("pic.jpeg", "image/jpeg"))
        assertEquals("file.bin", SafeFileNames.withExtension("file", "application/octet-stream"))
    }

    @Test
    fun allowedMimePrefixes() {
        assertTrue(SafeFileNames.isAllowedMediaMime("video/mp4"))
        assertTrue(SafeFileNames.isAllowedMediaMime("audio/ogg"))
        assertTrue(SafeFileNames.isAllowedMediaMime("image/webp"))
        assertFalse(SafeFileNames.isAllowedMediaMime("text/html"))
    }
}
