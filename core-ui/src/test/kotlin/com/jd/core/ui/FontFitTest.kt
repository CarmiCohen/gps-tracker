package com.jd.core.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-DEC1.2-O186: the HUD font fit gives the old half-sp walk's size with two or three measurements. */
class FontFitTest {

    /** The old fit: half-sp steps down from the largest size until the text fits. */
    private fun walkDown(maxSp: Float, minSp: Float, maxWidthPx: Int, widthAt: (Float) -> Int): Float {
        var size = maxSp
        while (size > minSp && widthAt(size) > maxWidthPx) size -= 0.5f
        return size
    }

    /** About 0.6 em per character over 30 characters, rounded like a measured layout, with a fixed overhead. */
    private fun width(sp: Float, pxPerSp: Float = 2.75f) = Math.ceil(30 * 0.6 * sp * pxPerSp + 3).toInt()

    @Test
    fun givesTheSameSizeAsTheHalfStepWalkForEveryWidth() {
        for (maxWidth in 100..1_200 step 7) {
            for (density in listOf(2.0f, 2.625f, 2.75f, 3.5f)) {
                val widthAt = { sp: Float -> width(sp, density) }
                assertEquals("width $maxWidth density $density",
                    walkDown(18f, 6f, maxWidth, widthAt), fitFontSp(18f, 6f, maxWidth, widthAt), 0f)
            }
        }
    }

    @Test
    fun measuresAtMostFourTimes() {
        for (maxWidth in 100..1_200 step 13) {
            var calls = 0
            fitFontSp(18f, 6f, maxWidth) { calls++; width(it) }
            assertTrue("width $maxWidth measured $calls times", calls <= 4)
        }
    }

    @Test
    fun aWidthThatIsNotProportionalStillGivesTheLargestFittingStep() {
        // A large fixed overhead makes the proportional guess too large; the steps correct it.
        val widthAt = { sp: Float -> (sp * 40 + 200).toInt() }
        assertEquals(walkDown(18f, 6f, 700, widthAt), fitFontSp(18f, 6f, 700, widthAt), 0f)
    }

    @Test
    fun keepsTheLargestSizeWhenItFitsAndTheSmallestWhenNothingFits() {
        assertEquals(18f, fitFontSp(18f, 6f, 10_000) { width(it) }, 0f)
        assertEquals(6f, fitFontSp(18f, 6f, 10) { width(it) }, 0f)
    }
}
