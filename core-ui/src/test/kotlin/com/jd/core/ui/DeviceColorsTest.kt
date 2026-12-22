package com.jd.core.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.jd.core.shared.EventSource
import com.jd.core.shared.GraphTone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Verifies Chapter 229: the Monitor's color cannot be taken for the Sensor's (ISSUE-NOV19.2-O123),
 * and the lines of one graph stay apart.
 */
class DeviceColorsTest {

    /** The hue of a color in degrees, 0 to 360. */
    private fun hue(color: Color): Float {
        val r = color.red; val g = color.green; val b = color.blue
        val hi = max(r, max(g, b)); val lo = min(r, min(g, b)); val d = hi - lo
        if (d == 0f) return 0f
        val h = when (hi) {
            r -> ((g - b) / d) % 6f
            g -> (b - r) / d + 2f
            else -> (r - g) / d + 4f
        } * 60f
        return if (h < 0f) h + 360f else h
    }

    private fun hueDistance(a: Color, b: Color): Float {
        val d = abs(hue(a) - hue(b))
        return min(d, 360f - d)
    }

    @Test
    fun theMonitorAndTheSensorColorsAreFarApart() {
        // The old cyan #06B6D4 was 29 degrees from the green; the purple is about 110.
        assertTrue(hueDistance(MonitorPurple, SensorGreen) >= 90f)
    }

    @Test
    fun theMonitorColorIsPurple() {
        val h = hue(MonitorPurple)
        assertTrue("hue $h is not purple", h in 260f..300f)
    }

    @Test
    fun theToolColorsAreTheOldMonitorBrownAndNotTheMonitorColor() {
        val brown = Color(0xFFD2691E)
        assertEquals(brown, GraphsBrown)
        assertEquals(brown, MapToolBrown)
    }

    @Test
    fun monitorOffHasNoHueAndIsFarLighterThanTheStoppedGray() {
        // ISSUE-DEC22.7-O265: the brown was taken for the strip's red; light stripes cannot be.
        val c = MONITOR_OFF_COLOR
        val saturation = (max(c.red, max(c.green, c.blue)) - min(c.red, min(c.green, c.blue))) / max(c.red, max(c.green, c.blue))
        assertTrue("saturation $saturation", saturation < 0.15f)
        assertTrue(c.luminance() - STOPPED_COLOR.luminance() >= 0.5f)
        assertTrue(c.luminance() - Rose500.luminance() >= 0.4f)
    }

    @Test
    fun aMonitorOffSpanOfAPixelStillGetsAStripe() {
        // ISSUE-DEC22.7-O265: stripes start a height left of the span, so every column of it is crossed.
        assertTrue(hatchLineStarts(100f, 101f, 20f, 10f).isNotEmpty())
        assertEquals(listOf(-20f, -10f, 0f, 10f, 20f, 30f), hatchLineStarts(0f, 40f, 20f, 10f))
    }

    @Test
    fun theEventLogMarksEachDeviceInItsColor() {
        assertEquals(MonitorPurple, sourceColor(EventSource.MONITOR))
        assertEquals(SensorGreen, sourceColor(EventSource.SENSOR))
    }

    @Test
    fun theLinesOfOneGraphAreFarApart() {
        val tones = GraphTone.entries.map(::toneColor)
        for (i in tones.indices) for (j in i + 1 until tones.size) {
            assertTrue("tones $i and $j too close", hueDistance(tones[i], tones[j]) >= 30f)
        }
    }
}
