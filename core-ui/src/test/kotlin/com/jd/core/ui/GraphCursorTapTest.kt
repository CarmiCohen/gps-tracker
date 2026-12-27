package com.jd.core.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** ISSUE-DEC23.7-O276: the values sit by the cursor, the scale's labels at their values' height. */
class GraphCursorTapTest {

    @Test
    fun theValuesSitRightOfTheCursorOrLeftOfItAtThePlotsEnd() {
        assertEquals(103, readoutX(cursorX = 100, width = 50, plotWidth = 300, gap = 3))
        assertEquals("no room on the right", 247, readoutX(cursorX = 280, width = 30, plotWidth = 300, gap = 3))
        assertEquals("wider than either side: kept in the plot", 0, readoutX(cursorX = 20, width = 290, plotWidth = 300, gap = 3))
    }

    @Test
    fun aLabelSitsAtItsValuesHeight() {
        assertEquals(80f, tickY(0f, 100f, 0f, 80f), 1e-4f)
        assertEquals(40f, tickY(0f, 100f, 50f, 80f), 1e-4f)
        assertEquals(0f, tickY(-70f, -40f, -40f, 80f), 1e-4f)
    }
}
