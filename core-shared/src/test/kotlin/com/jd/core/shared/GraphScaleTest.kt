package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Test

/** ISSUE-DEC22.10-O267: the Graphs' vertical scales run in two round steps, their labels short. */
class GraphScaleTest {

    private fun scale(low: Float, high: Float, wholeSteps: Boolean = false) = graphScale(low, high, wholeSteps).let { it.minY to it.maxY }

    @Test
    fun `the S21FE's odd scales become round`() {
        assertEquals("Rows a minute up to 9999", 0f to 10_000f, scale(0f, 9999f, wholeSteps = true))
        assertEquals("Distance from home up to 1867 m", 0f to 2000f, scale(0f, 1867f))
        assertEquals("Breathing band up to 539 mg", 0f to 600f, scale(0f, 539f))
        assertEquals("Tilt up to 78.4 degrees", 0f to 80f, scale(0f, 78.4f))
        assertEquals("Light up to 213094 lx", 0f to 300_000f, scale(0f, 213_094f))
        assertEquals("Noise -73.9 to -1.7 dBFS", -80f to 0f, scale(-73.9f, -1.7f))
        assertEquals("Temperature 16.8 to 28.6 degrees", 16f to 32f, scale(16.8f, 28.6f))
        assertEquals("Vibration up to 1.81 g", 0f to 2f, scale(0f, 1.81f))
    }

    @Test
    fun `a scale already round stays, a flat line gets one, counts step by whole numbers`() {
        assertEquals("Battery 0 to 100 %", 0f to 100f, scale(0f, 100f))
        assertEquals("A flat line", -70f to -69f, scale(-70f, -70f))
        assertEquals("No rows held: 0, 1, 2, not 0, 0.5, 1", 0f to 2f, scale(0f, 0f, wholeSteps = true))
        assertEquals("Small values keep fine steps", 0f to 0.04f, scale(0f, 0.035f))
    }

    @Test
    fun `axis labels drop trailing zeros and write large values in thousands`() {
        assertEquals(listOf("0", "5", "10"), listOf(0f, 5f, 10f).map(::axisLabel))
        assertEquals(listOf("0.02", "1.5", "-40", "-0.25"), listOf(0.02f, 1.5f, -40f, -0.25f).map(::axisLabel))
        assertEquals(listOf("9999", "10k", "150k", "12.5k"), listOf(9999f, 10_000f, 150_000f, 12_500f).map(::axisLabel))
    }
}
