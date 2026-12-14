package com.karrar.downloadmanager

import com.karrar.downloadmanager.core.model.MediaText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class MediaTextPropertyTest {

    @Test
    fun `decode never throws and is idempotent on plain strings`() {
        val rng = Random(12345L)
        repeat(2000) {
            val len = rng.nextInt(0, 80)
            val s = buildString(len) {
                repeat(len) {
                    val c = rng.nextInt(0x20, 0x7E) // printable ASCII
                    append(c.toChar())
                }
            }
            val d1 = MediaText.decode(s)
            val d2 = MediaText.decode(d1)
            assertEquals(d1, d2)
        }
    }

    @Test
    fun `decode handles numeric decimal entities across ranges`() {
        // Common BMP codepoints
        for (cp in listOf(65, 66, 67, 169, 8364, 0x410, 0x411, 0x5D0)) {
            val enc = "&#$cp;"
            val dec = MediaText.decode(enc)
            assertFalse("should decode $enc", dec == enc || dec.contains("&#"))
        }
    }

    @Test
    fun `decode handles numeric hex entities`() {
        for (cp in listOf(0x41, 0x424, 0x43e, 0x442, 0x5d0, 0x1f600)) {
            val enc = "&#x${cp.toString(16)};"
            val dec = MediaText.decode(enc)
            assertTrue(dec.isNotEmpty())
            assertFalse(dec.contains("&#x", ignoreCase = true))
        }
    }

    @Test
    fun `unknown named entity is preserved`() {
        assertEquals("&notAnEntity;", MediaText.decode("&notAnEntity;"))
        assertEquals("foo&bar;", MediaText.decode("foo&bar;"))
    }

    @Test
    fun `title returns fallback when decoded becomes blank`() {
        val fallbacks = listOf("Untitled", "بدون عنوان", "x")
        val blanks = listOf("", "   ", "\t\n", "\u00A0\u2003")
        for (f in fallbacks) {
            for (b in blanks) {
                assertEquals(f, MediaText.title(b, f))
            }
        }
    }

    @Test
    fun `title collapses whitespace and trims`() {
        val out = MediaText.title("  a   b \n c  ", "fb")
        assertEquals("a b c", out)
    }

    @Test
    fun `decode does not produce lone surrogate issues for valid codepoints`() {
        // Spot check Arabic and Cyrillic samples
        val samples = listOf(
            "&#x627;&#x644;&#x639;&#x631;&#x628;&#x64a;&#x629;" to "العربية",
            "&#x412;&#x43e;&#x441;&#x442;&#x43e;&#x43a;" to "Восток",
        )
        for ((enc, exp) in samples) {
            assertEquals(exp, MediaText.decode(enc))
        }
    }
}
