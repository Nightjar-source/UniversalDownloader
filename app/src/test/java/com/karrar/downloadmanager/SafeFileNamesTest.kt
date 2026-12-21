package com.karrar.downloadmanager

import com.karrar.downloadmanager.core.storage.SafeFileNames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SafeFileNamesTest {

    @Test
    fun `removes traversal and separators`() {
        val name = SafeFileNames.sanitize("../../etc/passwd")
        assertFalse(name.contains('/'))
        assertFalse(name.contains('\\'))
        assertFalse(name.contains(".."))
    }

    @Test
    fun `blank title gets fallback`() {
        assertEquals("media", SafeFileNames.sanitize("   "))
        assertEquals("media", SafeFileNames.sanitize("..."))
    }

    @Test
    fun `length is bounded`() {
        assertTrue(SafeFileNames.sanitize("a".repeat(500)).length <= 100)
    }

    @Test
    fun `extension appended from mime`() {
        assertEquals("clip.mp4", SafeFileNames.withExtension("clip", "video/mp4"))
        assertEquals("clip.mp4", SafeFileNames.withExtension("clip.mp4", "video/mp4"))
    }

    @Test
    fun `mime conversion replaces a known media extension instead of stacking`() {
        assertEquals("clip.mp3", SafeFileNames.withExtension("clip.mp4", "audio/mpeg"))
        assertEquals("clip.mp3", SafeFileNames.withExtension("clip.m4a", "audio/mpeg"))
        assertEquals("Mr. Bean.mp3", SafeFileNames.withExtension("Mr. Bean", "audio/mpeg"))
    }

    @Test
    fun `only media mime types are accepted`() {
        assertTrue(SafeFileNames.isAllowedMediaMime("video/mp4"))
        assertTrue(SafeFileNames.isAllowedMediaMime("audio/mpeg"))
        assertFalse(SafeFileNames.isAllowedMediaMime("text/html"))
        assertFalse(SafeFileNames.isAllowedMediaMime("application/octet-stream"))
    }

    @Test
    fun `display name unifies title across downloads library and player`() {
        assertEquals("clip", SafeFileNames.displayName("clip.mp4"))
        assertEquals("clip", SafeFileNames.displayName("clip.mp3"))
        assertEquals("clip", SafeFileNames.displayName("clip.JPG"))
        // A dot in the title is not an extension and must stay intact.
        assertEquals("Mr. Bean", SafeFileNames.displayName("Mr. Bean"))
        assertEquals("v1.2 clip", SafeFileNames.displayName("v1.2 clip.mp4"))
        assertEquals("call.recording", SafeFileNames.displayName("call.recording.mp4"))
        assertEquals("", SafeFileNames.displayName("   "))
    }
}
