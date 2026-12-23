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

    private fun usual(low: Float, values: List<Float>, fixedHigh: Float? = null) = usualGraphScale(low, values, fixedHigh).let { it.minY to it.maxY }

    @Test
    fun `one spike far above the usual values does not set the scale`() {
        // The S21FE's Latency: 200 to 600 ms a minute, one minute at 9555 ms.
        val latency = List(59) { 200f + it * 400f / 58 } + 9555f
        assertEquals(0f to 600f, usual(0f, latency))
        // Distance from home: 3 to 34 m, one 2000 m point.
        assertEquals(0f to 40f, usual(0f, List(99) { 3f + it * 31f / 98 } + 2000f))
    }

    @Test
    fun `a sustained rise, a spike not far above, or a few points still hold every value`() {
        val rise = List(90) { 300f } + List(10) { 3000f }
        assertEquals("A rise lasting over 5 % of the period", 0f to 3000f, usual(0f, rise))
        assertEquals("A peak under twice the usual top", 0f to 1000f, usual(0f, List(99) { 500f } + 900f))
        assertEquals("Three points: the 95th percentile is the peak", 0f to 5000f, usual(0f, listOf(100f, 110f, 5000f)))
        assertEquals("No values", 0f to 1f, usual(0f, emptyList()))
    }

    @Test
    fun `a limit or a ceiling stays in view above the usual values`() {
        val light = List(99) { 50f } + 200_000f
        assertEquals("The light limit at 2000 lx", 0f to 2000f, usual(0f, light, fixedHigh = 2000f))
        assertEquals("A percent graph", 0f to 100f, usual(0f, List(99) { 10f } + 90f, fixedHigh = 100f))
    }

    @Test
    fun `axis labels drop trailing zeros and write large values in thousands`() {
        assertEquals(listOf("0", "5", "10"), listOf(0f, 5f, 10f).map(::axisLabel))
        assertEquals(listOf("0.02", "1.5", "-40", "-0.25"), listOf(0.02f, 1.5f, -40f, -0.25f).map(::axisLabel))
        assertEquals(listOf("9999", "10k", "150k", "12.5k"), listOf(9999f, 10_000f, 150_000f, 12_500f).map(::axisLabel))
    }
}
