package com.jd.core.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.jd.core.shared.EventEntry
import com.jd.core.shared.EventLevel
import com.jd.core.shared.EventSource
import com.jd.core.shared.GraphTone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun theMonitorWritesTheSensorEventsInGreenAndItsOwnByLevel() {
        // ISSUE-DEC27.11-O346: the green replaces the source letter; an alarm of the Sensor is green too.
        fun row(source: EventSource, level: EventLevel) = EventEntry("e", 0L, source, level, "text")
        assertEquals(SensorGreen, rowColor(row(EventSource.SENSOR, EventLevel.ALARM), showSource = true))
        assertEquals(SensorGreen, rowColor(row(EventSource.SENSOR, EventLevel.INFO), showSource = true))
        assertEquals(SensorGreen.copy(alpha = 0.6f), rowColor(row(EventSource.SENSOR, EventLevel.DETAIL), showSource = true))
        assertEquals(Rose500, rowColor(row(EventSource.MONITOR, EventLevel.ALARM), showSource = true))
        // The Sensor app's own list keeps the level colours.
        assertEquals(Rose500, rowColor(row(EventSource.SENSOR, EventLevel.ALARM), showSource = false))
    }

    @Test
    fun theLinesOfOneGraphAreFarApart() {
        // The tones that share a graph: one phone's lines, or both phones' (ISSUE-DEC22.7-O266), each with a limit.
        val groups = listOf(
            listOf(GraphTone.MAIN, GraphTone.SECOND, GraphTone.LIMIT),
            listOf(GraphTone.SENSOR, GraphTone.MONITOR, GraphTone.LIMIT),
            // A Monitor's one-phone graphs: the main line in its phone's colour, the second and limit lines unchanged.
            listOf(GraphTone.SENSOR, GraphTone.SECOND, GraphTone.LIMIT),
            listOf(GraphTone.MONITOR, GraphTone.SECOND, GraphTone.LIMIT)
        )
        assertEquals(GraphTone.entries.toSet(), groups.flatten().toSet())
        // The main line takes the app's colour (ISSUE-DEC24.2-O291), so each app's is checked.
        for (appColor in listOf(MonitorPurple, SensorGreen)) groups.forEach { group ->
            val tones = group.map { toneColor(it, appColor) }
            for (i in tones.indices) for (j in i + 1 until tones.size) {
                assertTrue("${group[i]} and ${group[j]} too close", hueDistance(tones[i], tones[j]) >= 30f)
            }
        }
    }

    @Test
    fun aOnePhoneGraphAndItsSectionTitleTakeThatPhonesColour() {
        // ISSUE-DEC24.2-O291: the Sensor app's own graphs are green, not the Monitor's purple.
        assertEquals(SensorGreen, toneColor(GraphTone.MAIN, SensorGreen))
        assertEquals(MonitorPurple, toneColor(GraphTone.MAIN, MonitorPurple))
        assertEquals(SensorGreen, toneColor(GraphTone.SENSOR, MonitorPurple))
        assertEquals(SensorGreen, sectionColor(listOf(GraphTone.MAIN, GraphTone.LIMIT, GraphTone.SECOND), SensorGreen))
        assertEquals(SensorGreen, sectionColor(listOf(GraphTone.SENSOR, GraphTone.LIMIT), MonitorPurple))
        assertEquals(MonitorPurple, sectionColor(listOf(GraphTone.MONITOR, GraphTone.SECOND), MonitorPurple))
        assertEquals("A section of both phones", Color.White, sectionColor(listOf(GraphTone.SENSOR, GraphTone.MONITOR, GraphTone.SENSOR), MonitorPurple))
    }

    @Test
    fun bothPhonesLinesShowWhereTheyOverlap() {
        // ISSUE-DEC22.7-O266: at the same value (both links up) the Monitor's line on top must leave the Sensor's visible.
        assertTrue(graphLineWidth(GraphTone.SENSOR, true) - graphLineWidth(GraphTone.MONITOR, true) >= 4.dp)
        assertTrue("one phone's graphs keep their thin lines", graphLineWidth(GraphTone.MAIN, false) < graphLineWidth(GraphTone.MONITOR, true))
    }

    @Test
    fun aOnePhoneGraphInItsPhonesColourKeepsThinLines() {
        // ISSUE-DEC22.7-O266: the Sensor's green in its Motion or GNSS graph is not the wide line of a graph of both.
        assertEquals(graphLineWidth(GraphTone.MAIN, false), graphLineWidth(GraphTone.SENSOR, false))
        assertEquals(graphLineWidth(GraphTone.MAIN, false), graphLineWidth(GraphTone.MONITOR, false))
        assertTrue(isBothPhones(listOf(GraphTone.SENSOR, GraphTone.MONITOR)))
        assertFalse(isBothPhones(listOf(GraphTone.SENSOR, GraphTone.SECOND, GraphTone.LIMIT)))
        assertFalse(isBothPhones(listOf(GraphTone.MONITOR, GraphTone.SECOND, GraphTone.LIMIT)))
    }

    @Test
    fun eachPhonesChargingBandIsInItsColor() {
        // ISSUE-DEC22.7-O266: the charging green beside the Sensor's green would not tell the phones apart.
        assertEquals(SensorGreen, bandColor(GraphTone.SENSOR))
        assertEquals(MonitorPurple, bandColor(GraphTone.MONITOR))
        assertEquals(StatusGreen, bandColor(GraphTone.MAIN))
    }
}
