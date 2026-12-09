package com.karrar.downloadmanager

import com.karrar.downloadmanager.core.designsystem.resolutionSummary
import com.karrar.downloadmanager.core.designsystem.resolutionText
import com.karrar.downloadmanager.core.designsystem.resolutionTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ResolutionTierTest {

    @Test
    fun `tier names follow the store wording`() {
        assertEquals("4K", resolutionTier(2160))
        assertEquals("2K", resolutionTier(1440))
        assertEquals("Full HD", resolutionTier(1080))
        assertEquals("HD", resolutionTier(720))
        assertEquals("SD", resolutionTier(480))
        assertEquals("SD", resolutionTier(360))
        assertEquals("SD", resolutionTier(240))
        assertEquals("8K", resolutionTier(4320))
        assertEquals("Full HD", resolutionTier(1920, 1080))
        assertEquals("Full HD", resolutionTier(1080, 1920))
        assertEquals("4K", resolutionTier(3840, 2160))
        assertEquals("HD", resolutionTier(null, 720))
        assertEquals("HD", resolutionTier(1280, null))
    }

    @Test
    fun `unknown sizes have no tier instead of a fake label`() {
        assertNull(resolutionTier(null))
        assertNull(resolutionTier(0))
        assertNull(resolutionTier(-1))
    }

    @Test
    fun `numeric resolution uses the multiplication sign and needs both sides`() {
        assertEquals("1920\u00D71080", resolutionText(1920, 1080))
        assertEquals("3840\u00D72160", resolutionText(3840, 2160))
        assertNull(resolutionText(null, 1080))
        assertNull(resolutionText(1920, null))
        assertNull(resolutionText(0, 0))
    }

    @Test
    fun `summary shows tier then numeric`() {
        assertEquals("Full HD \u00B7 1920\u00D71080", resolutionSummary(1920, 1080))
        assertEquals("4K \u00B7 3840\u00D72160", resolutionSummary(3840, 2160))
        assertNull(resolutionSummary(1920, null))
        assertEquals("HD", resolutionSummary(null, 720))
    }
}
