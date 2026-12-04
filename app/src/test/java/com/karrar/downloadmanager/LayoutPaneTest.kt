package com.karrar.downloadmanager

import com.karrar.downloadmanager.core.designsystem.LayoutPane
import com.karrar.downloadmanager.core.designsystem.capsContentWidth
import com.karrar.downloadmanager.core.designsystem.layoutPaneForWidth
import com.karrar.downloadmanager.core.designsystem.usesRail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Material 3 Adaptive breakpoints are official constants (600 / 840 / 1200 /
 * 1600 dp). These are property-style boundary assertions: the tier must never
 * regress at a boundary and must be monotonic in width.
 */
class LayoutPaneTest {

    @Test
    fun `exact breakpoints select the documented tier`() {
        assertEquals(LayoutPane.COMPACT, layoutPaneForWidth(599))
        assertEquals(LayoutPane.MEDIUM, layoutPaneForWidth(600))
        assertEquals(LayoutPane.EXPANDED, layoutPaneForWidth(840))
        assertEquals(LayoutPane.LARGE, layoutPaneForWidth(1200))
        assertEquals(LayoutPane.EXTRA_LARGE, layoutPaneForWidth(1600))
    }

    @Test
    fun `one dp below each breakpoint keeps the smaller tier`() {
        assertEquals(LayoutPane.COMPACT, layoutPaneForWidth(599))
        assertEquals(LayoutPane.MEDIUM, layoutPaneForWidth(839))
        assertEquals(LayoutPane.EXPANDED, layoutPaneForWidth(1199))
        assertEquals(LayoutPane.LARGE, layoutPaneForWidth(1599))
    }

    @Test
    fun `tier is monotonic across the full width range`() {
        var previous = layoutPaneForWidth(0)
        for (width in 0..3000 step 7) {
            val current = layoutPaneForWidth(width)
            assertTrue(
                "tier went backwards at ${width}dp: $previous -> $current",
                current.ordinal >= previous.ordinal
            )
            previous = current
        }
    }

    @Test
    fun `rail and width cap follow the tier`() {
        assertFalse(LayoutPane.COMPACT.usesRail)
        assertFalse(LayoutPane.MEDIUM.usesRail)
        assertTrue(LayoutPane.EXPANDED.usesRail)
        assertTrue(LayoutPane.LARGE.usesRail)
        assertTrue(LayoutPane.EXTRA_LARGE.usesRail)

        assertFalse(LayoutPane.EXPANDED.capsContentWidth)
        assertTrue(LayoutPane.LARGE.capsContentWidth)
        assertTrue(LayoutPane.EXTRA_LARGE.capsContentWidth)
    }
}
