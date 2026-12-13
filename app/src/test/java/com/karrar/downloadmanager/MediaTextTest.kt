package com.karrar.downloadmanager

import com.karrar.downloadmanager.core.model.MediaText
import org.junit.Assert.assertEquals
import org.junit.Test

class MediaTextTest {

    @Test
    fun `numeric hex entities decode to the original script`() {
        val raw = "&#x424;&#x43e;&#x442;&#x43e;"
        assertEquals("Фото", MediaText.decode(raw))
    }

    @Test
    fun `decimal entities and named entities decode`() {
        assertEquals("A&B", MediaText.decode("A&#38;B"))
        assertEquals("rock & roll", MediaText.decode("rock &amp; roll"))
        assertEquals("it’s fine", MediaText.decode("it&rsquo;s fine"))
    }

    @Test
    fun `plain text is returned untouched`() {
        assertEquals("Вместо тысячи слов", MediaText.decode("Вместо тысячи слов"))
        assertEquals("مرحبا بالعالم", MediaText.decode("مرحبا بالعالم"))
    }

    @Test
    fun `unknown or malformed entities stay literal`() {
        assertEquals("&unknown;", MediaText.decode("&unknown;"))
        assertEquals("&#xZZ;", MediaText.decode("&#xZZ;"))
    }

    @Test
    fun `title collapses whitespace and falls back when blank`() {
        assertEquals("a b", MediaText.title("  a \n\t b  ", "fallback"))
        assertEquals("fallback", MediaText.title(" \u00a0 ", "fallback"))
        assertEquals("fallback", MediaText.title(null, "fallback"))
        assertEquals("Фото", MediaText.title("&#x424;&#x43e;&#x442;&#x43e;", "fallback"))
    }
}
