package com.karrar.downloadmanager

import com.karrar.downloadmanager.core.model.MediaText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaTextInvariantsTest {

    @Test
    fun decode_isStableForPlainText() {
        val inputs = listOf(
            "hello world",
            "مرحبا بالعالم",
            "Вместо тысячи слов",
            "a\nb\tc",
        )
        for (s in inputs) {
            assertEquals(s, MediaText.decode(s))
        }
    }

    @Test
    fun decode_handlesNumericAndNamedEntities() {
        assertEquals("Фото", MediaText.decode("&#x424;&#x43e;&#x442;&#x43e;"))
        assertEquals("A&B", MediaText.decode("A&#38;B"))
        assertEquals("rock & roll", MediaText.decode("rock &amp; roll"))
        assertEquals("it’s fine", MediaText.decode("it&rsquo;s fine"))
        assertEquals("&unknown;", MediaText.decode("&unknown;"))
        assertEquals("&#xZZ;", MediaText.decode("&#xZZ;"))
    }

    @Test
    fun title_fallsBackWhenBlankAfterDecode() {
        assertEquals("fallback", MediaText.title("   ", "fallback"))
        assertEquals("fallback", MediaText.title("\n\t", "fallback"))
        assertEquals("a b", MediaText.title("  a \n\t b  ", "fallback"))
    }

    @Test
    fun decode_neverProducesNullAndIsNonDestructiveForUnknownEntities() {
        val s = "foo&bar;baz"
        val out = MediaText.decode(s)
        assertTrue(out.isNotEmpty())
        assertFalse(out.isEmpty())
    }
}
