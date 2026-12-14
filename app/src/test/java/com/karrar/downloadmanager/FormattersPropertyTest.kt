package com.karrar.downloadmanager

import com.karrar.downloadmanager.core.designsystem.resolutionSummary
import com.karrar.downloadmanager.core.designsystem.resolutionText
import com.karrar.downloadmanager.core.designsystem.resolutionTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FormattersPropertyTest {

    @Test
    fun `resolutionTier thresholds are stable`() {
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
    fun `resolutionText formats width x height`() {
        assertEquals("1920×1080", resolutionText(1920, 1080))
        assertNull(resolutionText(null, 1080))
        assertNull(resolutionText(1920, null))
        assertNull(resolutionText(0, 1080))
    }

    @Test
    fun `resolutionSummary combines when both present`() {
        assertEquals("Full HD · 1920×1080", resolutionSummary(1920, 1080))
        assertEquals("HD", resolutionSummary(1280, 720))
    }

    @Test
    fun `resolutionTier uses short side when width and height provided`() {
        // portrait 1080x1350 -> short side 1080 => Full HD
        assertEquals("Full HD", resolutionTier(1080, 1350))
        assertEquals("4K", resolutionTier(2160, 3840))
    }
}
