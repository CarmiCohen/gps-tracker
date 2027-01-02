package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-DEC24.2-O292: the Graphs' window, zoomed by a pinch to any span and moved by a drag. */
class GraphWindowTest {

    private val nowMs = 1_800_000_000_000L
    private val minute = 60_000L
    private val hour = 60 * minute

    @Test
    fun `a pinch apart zooms in around the fingers, together zooms out, within six minutes and the week kept`() {
        val day = GraphWindow(24 * hour, nowMs - 10 * hour)
        val zoomedIn = day.zoomed(0.5f, 0.25f, nowMs)
        assertEquals(12 * hour, zoomedIn.spanMs)
        // The time under the fingers (a quarter in: 6 h after the start) stays a quarter in.
        val anchor = day.endAt(nowMs) - 24 * hour + 6 * hour
        assertEquals(anchor, zoomedIn.endAt(nowMs) - 12 * hour + 3 * hour)

        assertEquals(GraphWindow.MIN_ZOOM_SPAN_MS, GraphWindow(hour).zoomed(0.01f, 0.5f, nowMs).spanMs)
        assertEquals("A shorter period's chip only widens", 2 * minute, GraphWindow(2 * minute).zoomed(0.01f, 0.5f, nowMs).spanMs)
        assertEquals(GraphWindow.MAX_SPAN_MS, GraphWindow(24 * hour).zoomed(100f, 0.5f, nowMs).spanMs)
        assertEquals("3.5 h, as the user asked", 210 * minute, GraphWindow(7 * hour, nowMs - hour).zoomed(0.5f, 0.5f, nowMs).spanMs)
    }

    @Test
    fun `zooming in at the middle of a live window leaves now, zooming out stays live`() {
        val live = GraphWindow(hour)
        val inMiddle = live.zoomed(0.5f, 0.5f, nowMs)
        assertFalse(inMiddle.isLive)
        assertEquals(nowMs - 15 * minute, inMiddle.endAt(nowMs))
        assertTrue("At its right edge the end stays now", live.zoomed(0.5f, 1f, nowMs).isLive)
        assertTrue(live.zoomed(2f, 0.5f, nowMs).isLive)
    }

    @Test
    fun `a drag to the right goes back in time, back to the left returns to now and goes no further`() {
        val back = GraphWindow(hour).panned(0.5f, nowMs)
        assertEquals(nowMs - 30 * minute, back.endMs)
        assertEquals(nowMs - 20 * minute, back.panned(-1f / 6f, nowMs).endMs)
        assertTrue(back.panned(-0.5f, nowMs).isLive)
        assertTrue("Never past now", back.panned(-3f, nowMs).isLive)
        assertTrue("A live window dragged to the left stays live", GraphWindow(hour).panned(-0.2f, nowMs).isLive)
    }

    @Test
    fun `a window never starts before the week kept`() {
        val far = GraphWindow(hour).panned(1_000f, nowMs)
        assertEquals(nowMs - GraphWindow.MAX_SPAN_MS + hour, far.endMs)
        assertTrue("The whole week is always live", GraphWindow(GraphWindow.MAX_SPAN_MS).panned(0.5f, nowMs).isLive)
    }

    @Test
    fun `a chip keeps a live window live and an older one around its middle`() {
        assertEquals(GraphWindow(6 * hour), GraphWindow(hour).withPeriod(ViewPeriod.SIX_HOURS, nowMs))
        val older = GraphWindow(hour, nowMs - 10 * hour)
        assertEquals(GraphWindow(6 * minute, nowMs - 10 * hour - 27 * minute), older.withPeriod(ViewPeriod.SIX_MINUTES, nowMs))
        assertTrue("Past now: live", older.withPeriod(ViewPeriod.WEEK, nowMs).isLive)
    }

    @Test
    fun `up to six minutes a window is short, as the 1 min and 6 min periods`() {
        assertTrue(GraphWindow(ViewPeriod.SIX_MINUTES.durationMs).isShort)
        assertTrue(GraphWindow(4 * minute).isShort)
        assertFalse(GraphWindow(6 * minute + 1_000L).isShort)
    }

    @Test
    fun `a pinch to six minutes keeps the minute panels and names its span, the 6 min chip is short`() {
        // ISSUE-DEC24.13-O307: the panels vanished under the fingers and the place in the list was lost.
        val pinched = GraphWindow(hour).zoomed(0.01f, 0.5f, nowMs)
        assertFalse("Still long", pinched.isShort)
        assertFalse("Not the 6 min chip", pinched.isPeriod(ViewPeriod.SIX_MINUTES))
        assertFalse("A drag keeps it long", pinched.panned(0.5f, nowMs).isShort)
        assertTrue("Widened, an ordinary window again", pinched.zoomed(2f, 0.5f, nowMs).let { !it.isPinchedMinutes && !it.isShort })
        val chip = GraphWindow(ViewPeriod.SIX_MINUTES.durationMs)
        assertTrue(chip.isPeriod(ViewPeriod.SIX_MINUTES))
        assertTrue("The chip pinched in stays short", chip.zoomed(0.5f, 0.5f, nowMs).isShort)
        assertTrue("A chip after the pinch is short", pinched.withPeriod(ViewPeriod.SIX_MINUTES, nowMs).isShort)
    }

    @Test
    fun `a pinched span is named by its two largest parts`() {
        assertEquals("3 h 30 min", graphSpanText(210 * minute))
        assertEquals("1 h", graphSpanText(hour))
        assertEquals("2 d 4 h", graphSpanText(52 * hour + 7 * minute))
        assertEquals("6 min 20 s", graphSpanText(380_000L))
        assertEquals("45 s", graphSpanText(45_000L))
    }

    @Test
    fun `both screens draw any window, a point a minute, and a short one a point a second`() {
        val minutes = (1..300).map { GraphSample.of(nowMs - it * minute, mapOf(GraphField.VIBRATION_G to 0.1, GraphField.NOISE_DBFS to -50.0)) }
        val seconds = (0 until 240).map { GraphSample.of(nowMs - 3 * hour - it * 1_000L, mapOf(GraphField.NOISE_DBFS to -30.0)) }
        val window = GraphWindow(210 * minute, nowMs - hour)
        for (screen in listOf(
            sensorGraphScreen(minutes, window, nowMs),
            monitorGraphScreen(minutes, minutes, window, nowMs)
        )) {
            assertEquals(nowMs - hour, screen.endMs)
            assertEquals(nowMs - hour - 210 * minute, screen.startMs)
            assertEquals(window, screen.window)
            assertEquals(210, screen.sections.flatMap { it.panels }.first { it.title == "Vibration" }.lines.first().points.size)
            assertNotNull(screen.sitting)
        }
        val short = GraphWindow(4 * minute, nowMs - 3 * hour)
        for (screen in listOf(
            sensorGraphScreen(minutes, short, nowMs, secondSamples = seconds),
            monitorGraphScreen(minutes, minutes, short, nowMs, sensorSecondSamples = seconds)
        )) {
            assertEquals(listOf("Lift", "Noise", "Light"), screen.sections.flatMap { it.panels }.map { it.title }) // Lift: ISSUE-DEC26.0-O326
            val noise = screen.sections.first().panels.first { it.title == "Noise" }.lines.first().points
            assertEquals(240, noise.size)
            assertTrue(noise.all { it == -30f })
            assertNull(screen.sitting)
            assertNull(screen.homeDistance)
        }
    }
}
