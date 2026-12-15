package com.karrar.downloadmanager

import com.karrar.downloadmanager.core.designsystem.resolutionSummary
import com.karrar.downloadmanager.core.designsystem.resolutionText
import com.karrar.downloadmanager.core.designsystem.resolutionTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FormattersInvariantsTest {

    @Test
    fun resolutionTier_thresholdsAreStable() {
        assertEquals("8K", resolutionTier(4320))
        assertEquals("4K", resolutionTier(2160))
        assertEquals("2K", resolutionTier(1440))
        assertEquals("Full HD", resolutionTier(1080))
        assertEquals("HD", resolutionTier(720))
        assertEquals("SD", resolutionTier(480))
        assertNull(resolutionTier(null))
        assertNull(resolutionTier(0))
        assertNull(resolutionTier(-10))
    }

    @Test
    fun resolutionTier_usesShortSideWhenBothProvided() {
        assertEquals("Full HD", resolutionTier(1080, 1350))
        assertEquals("4K", resolutionTier(2160, 3840))
    }

    @Test
    fun resolutionText_andSummary() {
        assertEquals("1920×1080", resolutionText(1920, 1080))
        assertNull(resolutionText(null, 1080))
        assertEquals("Full HD · 1920×1080", resolutionSummary(1920, 1080))
        assertEquals("HD · 1280×720", resolutionSummary(1280, 720))
        assertNull(resolutionSummary(1920, null))
    }
}
