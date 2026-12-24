package com.jd.core.ui

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-DEC23.7-O276: a tap sets the cursor at once, two taps close together make a double tap, the values sit by the cursor. */
class GraphCursorTapTest {

    private val at = Offset(100f, 40f)

    private fun TapPairing.tap(downMs: Long, position: Offset = at) = isSecondTap(downMs, downMs + 80, position, TIMEOUT_MS, SLOP)

    @Test
    fun aSecondTapSoonAfterAtTheSamePlaceIsADoubleTap() {
        val pairing = TapPairing()
        assertFalse("the first tap is a tap, taken at once", pairing.tap(0))
        assertTrue("within the timeout of its end", pairing.tap(80 + TIMEOUT_MS))
    }

    @Test
    fun aLateFarOrThirdTapIsATapOfItsOwn() {
        val late = TapPairing()
        late.tap(0)
        assertFalse(late.tap(80 + TIMEOUT_MS + 1))

        val far = TapPairing()
        far.tap(0)
        assertFalse(far.tap(200, at + Offset(SLOP + 1f, 0f)))

        val triple = TapPairing()
        triple.tap(0)
        assertTrue(triple.tap(200))
        assertFalse("a third tap starts a new pair", triple.tap(400))
        assertTrue(triple.tap(600))
    }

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

    private companion object {
        const val TIMEOUT_MS = 300L
        const val SLOP = 100f
    }
}
