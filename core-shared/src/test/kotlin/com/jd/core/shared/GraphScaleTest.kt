package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ISSUE-DEC22.10-O267, ISSUE-DEC23.7-O276: the Graphs' vertical scales run from the data's bottom to its top, so the
 * lines fill the height, and their labels are two or three short round values inside them.
 */
class GraphScaleTest {

    private fun scale(low: Float, high: Float, wholeSteps: Boolean = false) = graphScale(low, high, wholeSteps).let { it.minY to it.maxY }

    private fun ticks(low: Float, high: Float, wholeSteps: Boolean = false) = graphScale(low, high, wholeSteps).ticks

    @Test
    fun `the S21FE's scales fill the height and label it with round values inside`() {
        assertEquals("Rows a minute up to 9999", 0f to 9999f, scale(0f, 9999f, wholeSteps = true))
        assertEquals(listOf(0f, 4000f, 8000f), ticks(0f, 9999f, wholeSteps = true))
        assertEquals("Distance from home up to 1867 m", listOf(0f, 800f, 1600f), ticks(0f, 1867f))
        assertEquals("Breathing band up to 539 mg", listOf(0f, 250f, 500f), ticks(0f, 539f))
        assertEquals("Tilt up to 78.4 degrees", listOf(0f, 30f, 60f), ticks(0f, 78.4f))
        assertEquals("Light up to 213094 lx", listOf(0f, 100_000f, 200_000f), ticks(0f, 213_094f))
        assertEquals("Noise -73.9 to -1.7 dBFS", -73.9f to -1.7f, scale(-73.9f, -1.7f))
        assertEquals(listOf(-60f, -40f, -20f), ticks(-73.9f, -1.7f))
        assertEquals("Temperature 16.8 to 28.6 degrees", listOf(20f, 24f, 28f), ticks(16.8f, 28.6f))
        assertEquals("Vibration up to 1.81 g", listOf(0f, 0.8f, 1.6f), ticks(0f, 1.81f))
    }

    @Test
    fun `the old round-out cases now fill the height`() {
        // 21 to 61 satellites: the round-out drew them 0 to 80, a quarter of the height above them empty.
        assertEquals(21f to 61f, scale(21f, 61f, wholeSteps = true))
        assertEquals(listOf(30f, 45f, 60f), ticks(21f, 61f, wholeSteps = true))
        // Temperature 16.8 to 28.6 was drawn 16 to 32: 4.2 of its 16 degrees empty.
        assertEquals(16.8f to 28.6f, scale(16.8f, 28.6f))
    }

    @Test
    fun `the labels span as much of the scale as they can, every one inside it`() {
        assertEquals("Battery 0 to 100 %: 0, 50, 100, not 0, 40, 80", listOf(0f, 50f, 100f), ticks(0f, 100f))
        (1..400).map { it * 0.37f }.forEach { high ->
            listOf(-50f, 0f, 3.3f).forEach { low ->
                val labels = ticks(low, low + high)
                assertTrue("$low to ${low + high}: $labels", labels.size in 2..3 && labels.all { it >= low - 1e-3f && it <= low + high + 1e-3f })
                assertTrue("$low to ${low + high}: $labels span under a third", labels.last() - labels.first() >= high / 3 - 1e-3f)
            }
        }
    }

    @Test
    fun `a flat line gets a scale, counts are labelled by whole numbers`() {
        assertEquals("A flat line", -70f to -69f, scale(-70f, -70f))
        assertEquals(listOf(-70f, -69.5f, -69f), ticks(-70f, -70f))
        assertEquals("No rows held: 0 and 1, not 0, 0.5, 1", listOf(0f, 1f), ticks(0f, 0f, wholeSteps = true))
        assertEquals("Small values keep fine steps", listOf(0f, 0.015f, 0.03f), ticks(0f, 0.035f))
    }

    private fun usual(low: Float, values: List<Float>, fixedHigh: Float? = null) = usualGraphScale(low, values, fixedHigh).let { it.minY to it.maxY }

    @Test
    fun `one spike far above the usual values does not set the scale`() {
        // The S21FE's Latency: 200 to 600 ms a minute, one minute at 9555 ms.
        val latency = List(59) { 200f + it * 400f / 58 } + 9555f
        assertEquals("The 95th percentile is the top", 0f to latency.sorted()[56], usual(0f, latency))
        // Distance from home: 3 to 34 m, one 2000 m point.
        val distance = List(99) { 3f + it * 31f / 98 } + 2000f
        assertEquals(0f to distance.sorted()[94], usual(0f, distance))
    }

    @Test
    fun `a sustained rise, a spike not far above, or a few points still hold every value`() {
        val rise = List(90) { 300f } + List(10) { 3000f }
        assertEquals("A rise lasting over 5 % of the period", 0f to 3000f, usual(0f, rise))
        assertEquals("A peak under twice the usual top", 0f to 900f, usual(0f, List(99) { 500f } + 900f))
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
