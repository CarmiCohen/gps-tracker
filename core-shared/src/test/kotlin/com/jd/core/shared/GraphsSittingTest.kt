package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ISSUE-NOV30.1-O180: the Graphs' Sitting and Distance from home points panels, and the short periods with noise and
 * light one point a second.
 */
class GraphsSittingTest {

    private val nowMs = 1_800_000_000_000L

    private fun window(breathAcrossMg: Double, over20Mg: Int = 0) =
        StillnessMeter.Window(500, 3.0, 0, over20Mg, 8.0, 0.1, 0.01, 0.5, breathAcrossMg)

    /** ISSUE-DEC1.6-O188: the seat decoder's minute, null when no model ran. */
    @Test
    fun `a decoder minute shows its highest state and counts its sits and stand-ups`() {
        val m = GRAPH_SAMPLE_INTERVAL_MS
        val t0 = nowMs - nowMs % m // A whole minute: the sample time ending minute 0.
        val tracker = SeatGraphTracker()
        tracker.onSpan(MotionLabel.SIT, t0 + 10_000L)
        assertNull("no model ran", tracker.take(t0 + 2 * m))
        tracker.observe(SeatGraphState.of(paused = false, occupied = null), t0 + m + 1_000L)
        tracker.observe(SeatGraphState.of(paused = false, occupied = false), t0 + m + 2_000L)
        tracker.onSpan(MotionLabel.SIT, t0 + m + 3_000L)
        tracker.onSpan(MotionLabel.KNOCK, t0 + m + 4_000L)
        tracker.observe(SeatGraphState.of(paused = false, occupied = true), t0 + m + 20_000L)
        tracker.observe(SeatGraphState.of(paused = false, occupied = false), t0 + m + 50_000L)
        tracker.onSpan(MotionLabel.STAND_UP, t0 + m + 40_000L)
        assertEquals(SeatMinute(SeatGraphState.OCCUPIED, 1, 1), tracker.take(t0 + 3 * m))
        tracker.observe(SeatGraphState.of(paused = true, occupied = null), t0 + 3 * m)
        assertEquals("A minute's end belongs to that minute", SeatMinute(SeatGraphState.MOVED, 0, 0), tracker.take(t0 + 4 * m))
        assertNull(tracker.take(t0 + 5 * m))
    }

    /** ISSUE-DEC9.6-O224: a sit reported in the next minute is counted in the minute it began. */
    @Test
    fun `a sit near a minute's end counts in its own minute, a very late one in the oldest open minute`() {
        val m = GRAPH_SAMPLE_INTERVAL_MS
        val t0 = nowMs - nowMs % m
        val tracker = SeatGraphTracker()
        tracker.observe(SeatGraphState.of(paused = false, occupied = false), t0 + 50_000L)
        assertNull("The sample at the minute's end does not take it yet", tracker.take(t0 + m))
        // Reported 8 s later, in the next minute, the sit began 2 s before the first minute's end.
        tracker.observe(SeatGraphState.of(paused = false, occupied = true), t0 + m + 3_000L)
        tracker.onSpan(MotionLabel.SIT, t0 + m - 2_000L)
        assertEquals(SeatMinute(SeatGraphState.EMPTY, 1, 0), tracker.take(t0 + 2 * m))
        // A stand-up whose minute was already taken goes to the oldest minute still open.
        tracker.onSpan(MotionLabel.STAND_UP, t0 + m - 1_000L)
        assertEquals(SeatMinute(SeatGraphState.OCCUPIED, 0, 1), tracker.take(t0 + 3 * m))
        assertNull(tracker.take(t0 + 4 * m))
    }

    @Test
    fun `the Sitting panel carries the decoder's strip and marks beside the fixed rules`() {
        val start = nowMs - ViewPeriod.HOUR.durationMs
        val samples = listOf(
            GraphSample.of(start + 10 * GRAPH_SAMPLE_INTERVAL_MS, mapOf(GraphField.SIT_STATE to SitGraphState.EMPTY.code, GraphField.SEAT_DECODER_STATE to SeatGraphState.EMPTY.code)),
            GraphSample.of(start + 20 * GRAPH_SAMPLE_INTERVAL_MS, mapOf(
                GraphField.SIT_STATE to SitGraphState.EMPTY.code, GraphField.SEAT_DECODER_STATE to SeatGraphState.OCCUPIED.code,
                GraphField.SEAT_DECODER_SITS to 1
            ))
        )
        val panel = sittingPanel(samples, start, nowMs, graphPointCount(ViewPeriod.HOUR.durationMs))
        assertTrue(panel.hasDecoder)
        assertEquals(listOf(SeatGraphState.EMPTY, SeatGraphState.OCCUPIED), panel.decoder.filterNotNull())
        assertEquals("The decoder's minute is drawn one before its sample's (O224)", listOf(8, 18), panel.decoder.indices.filter { panel.decoder[it] != null })
        assertEquals(listOf(19), panel.states.indices.filter { panel.states[it] != null }.drop(1))
        assertEquals(1, panel.decoderSits.count { it })
        assertEquals(listOf(18), panel.decoderSits.indices.filter { panel.decoderSits[it] })
        assertEquals(0, panel.decoderStandUps.count { it })
        assertTrue(panel.summary, panel.summary.endsWith("· decoder: occupied 50% · 1 sits"))

        val rulesOnly = sittingPanel(samples.map { GraphSample.of(it.timeMs, mapOf(GraphField.SIT_STATE to it[GraphField.SIT_STATE])) }, start, nowMs, graphPointCount(ViewPeriod.HOUR.durationMs))
        assertFalse(rulesOnly.hasDecoder)
        assertFalse(rulesOnly.summary.contains("decoder"))
    }

    @Test
    fun `a minute shows the highest seat state it saw and counts the sits that began and ended`() {
        val tracker = SitGraphTracker()
        assertEquals(SitMinute(SitGraphState.EMPTY, 0, 0, null), tracker.take())

        tracker.onSeated(true)
        tracker.onSeated(true) // The same state again is no new sit.
        assertEquals(SitMinute(SitGraphState.UNCONFIRMED, 1, 0, null), tracker.take())

        tracker.onConfirmed()
        tracker.onSeated(false)
        assertEquals("Confirmed, then ended within the minute", SitMinute(SitGraphState.CONFIRMED, 0, 1, null), tracker.take())
        assertEquals(SitGraphState.EMPTY, tracker.take().state)
    }

    @Test
    fun `a new sit starts unconfirmed, and a movement window makes the minute a movement`() {
        val tracker = SitGraphTracker()
        tracker.onSeated(true)
        tracker.onConfirmed()
        tracker.take()
        tracker.onSeated(false)
        tracker.take()
        tracker.onSeated(true)
        tracker.take()
        assertEquals("Carried into the next minute, not confirmed", SitGraphState.UNCONFIRMED, tracker.take().state)

        tracker.onWindow(window(0.6))
        tracker.onWindow(window(SIT_MOVEMENT_BREATH_ACROSS_MG + 0.2))
        tracker.onWindow(window(0.9))
        val minute = tracker.take()
        assertEquals(SitGraphState.MOVING, minute.state)
        assertEquals(SIT_MOVEMENT_BREATH_ACROSS_MG + 0.2, minute.breathAcrossPeakMg!!, 1e-9)
        assertNull("The peak starts again", tracker.take().breathAcrossPeakMg)
    }

    @Test
    fun `the farthest fix of the minute is kept with its own limit`() {
        val tracker = HomeDistanceTracker()
        assertNull(tracker.take())
        tracker.offer(HomeDistance(40.0, 146.0))
        tracker.offer(HomeDistance(158.0, 146.0))
        tracker.offer(HomeDistance(90.0, 110.0))
        assertEquals(HomeDistance(158.0, 146.0), tracker.take())
        assertNull(tracker.take())
    }

    @Test
    fun `the breach limit drawn is the geofence's own boundary`() {
        assertEquals(50.0 + 16.0 * SentinelLogic.HOME_ACCURACY_MULT, SentinelLogic.homeBoundaryMeters(50.0, 16f), 1e-9)
    }

    @Test
    fun `sitting and the distance from home come right after the connection strip, from the Sensor's samples`() {
        val sensor = listOf(
            GraphSample.of(
                nowMs - 3 * GRAPH_SAMPLE_INTERVAL_MS,
                mapOf(
                    GraphField.SIT_STATE to SitGraphState.CONFIRMED.code,
                    GraphField.SIT_STARTS to 1,
                    GraphField.BREATH_ACROSS_MG to 0.8,
                    GraphField.BREATH_ACROSS_LIMIT_MG to SIT_MOVEMENT_BREATH_ACROSS_MG,
                    GraphField.HOME_DISTANCE_M to 158,
                    GraphField.HOME_LIMIT_M to 146
                )
            ),
            GraphSample.of(nowMs - GRAPH_SAMPLE_INTERVAL_MS, mapOf(GraphField.SIT_STATE to SitGraphState.EMPTY.code, GraphField.SIT_ENDS to 1))
        )
        for (screen in listOf(sensorGraphScreen(sensor, ViewPeriod.HOUR, nowMs), monitorGraphScreen(sensor, emptyList(), ViewPeriod.HOUR, nowMs))) {
            val sitting = screen.sitting!!
            assertEquals(60, sitting.states.size)
            assertEquals(SitGraphState.CONFIRMED, sitting.states[56])
            assertEquals(SitGraphState.EMPTY, sitting.states[58])
            assertNull("Unknown without a sample", sitting.states[0])
            assertTrue(sitting.ends[58])
            assertEquals(listOf(56), sitting.starts.indices.filter { sitting.starts[it] })
            assertEquals("Seated or moving 50% of the known time · 1 sits", sitting.summary)
            assertEquals(listOf(GraphField.BREATH_ACROSS_MG, GraphField.BREATH_ACROSS_LIMIT_MG), sittingBreathSpec.lines.map { it.field })
            assertEquals(SIT_MOVEMENT_BREATH_ACROSS_MG.toFloat(), sitting.breath.lines[1].points[56]!!, 1e-6f)

            val distance = screen.homeDistance!!
            assertEquals("Distance from home points", distance.title)
            assertEquals(158f, distance.lines[0].points[56])
            assertEquals(GraphTone.LIMIT, distance.lines[1].tone)
            assertEquals(146f, distance.lines[1].points[56])
        }
    }

    @Test
    fun `a Monitor draws the Sensor's sitting and home distance lines in the Sensor's colour`() {
        // ISSUE-DEC24.1-O290: both panels show the Sensor's samples; the limits keep their own tone.
        val monitor = monitorGraphScreen(emptyList(), emptyList(), ViewPeriod.HOUR, nowMs)
        assertEquals(listOf(GraphTone.SENSOR, GraphTone.LIMIT), monitor.sitting!!.breath.lines.map { it.tone })
        assertEquals(listOf(GraphTone.SENSOR, GraphTone.LIMIT), monitor.homeDistance!!.lines.map { it.tone })
        val sensor = sensorGraphScreen(emptyList(), ViewPeriod.HOUR, nowMs)
        assertEquals("The Sensor app keeps its main tone", GraphTone.MAIN, sensor.sitting!!.breath.lines[0].tone)
        assertEquals(GraphTone.MAIN, sensor.homeDistance!!.lines[0].tone)
    }

    @Test
    fun `a sit spanning a week's point shows the most active minute`() {
        val samples = listOf(
            GraphSample.of(nowMs - 20 * GRAPH_SAMPLE_INTERVAL_MS, mapOf(GraphField.SIT_STATE to SitGraphState.UNCONFIRMED.code)),
            GraphSample.of(nowMs - 19 * GRAPH_SAMPLE_INTERVAL_MS, mapOf(GraphField.SIT_STATE to SitGraphState.MOVING.code)),
            GraphSample.of(nowMs - 18 * GRAPH_SAMPLE_INTERVAL_MS, mapOf(GraphField.SIT_STATE to SitGraphState.EMPTY.code))
        )
        val sitting = sittingPanel(samples, nowMs - ViewPeriod.WEEK.durationMs, nowMs, graphPointCount(ViewPeriod.WEEK.durationMs))
        assertEquals(listOf(SitGraphState.MOVING), sitting.states.filterNotNull())
    }

    @Test
    fun `the short periods are the Graphs' alone, with second ticks`() {
        assertEquals(listOf(ViewPeriod.HOUR, ViewPeriod.SIX_HOURS, ViewPeriod.DAY, ViewPeriod.WEEK), ViewPeriod.eventPeriods)
        assertEquals(1, graphPointCount(ViewPeriod.MINUTE.durationMs))
        assertEquals(6, graphPointCount(ViewPeriod.SIX_MINUTES.durationMs))
        assertEquals(60, graphSecondCount(ViewPeriod.MINUTE.durationMs))
        assertEquals(360, graphSecondCount(ViewPeriod.SIX_MINUTES.durationMs))
        assertEquals(listOf(0L, 10L, 20L, 30L, 40L, 50L, 60L), graphTicks(nowMs, nowMs + 60_000L) { 0 }.map { (it.timeMs - nowMs) / 1_000L })
        assertEquals(7, graphTicks(nowMs, nowMs + 360_000L) { 0 }.size)
    }

    @Test
    fun `in a short period noise and light have a point a second, a sound of a few seconds included`() {
        val seconds = (1..60).map { age ->
            GraphSample.of(
                nowMs - age * GRAPH_SECOND_INTERVAL_MS,
                mapOf(GraphField.NOISE_DBFS to if (age in 10..12) -20.0 else -60.0, GraphField.LIGHT_LUX to 5.0)
            )
        }
        val minutes = listOf(GraphSample.of(nowMs, mapOf(GraphField.NOISE_DBFS to -20.0, GraphField.VIBRATION_G to 0.1)))
        for (screen in listOf(
            sensorGraphScreen(minutes, ViewPeriod.MINUTE, nowMs, secondSamples = seconds),
            monitorGraphScreen(minutes, emptyList(), ViewPeriod.MINUTE, nowMs, sensorSecondSamples = seconds)
        )) {
            val motion = screen.sections.first()
            val noise = motion.panels.single { it.title == "Noise" }.lines.first().points
            assertEquals(60, noise.size)
            assertEquals(listOf(47, 48, 49), noise.indices.filter { noise[it] == -20f })
            assertEquals(60, motion.panels.single { it.title == "Light" }.lines.first().points.size)
        }
        val hour = sensorGraphScreen(minutes, ViewPeriod.HOUR, nowMs, secondSamples = seconds)
        assertEquals("Not in the longer periods", 60, hour.sections.first().panels.single { it.title == "Noise" }.lines.first().points.size)
        assertFalse(hour.sections.first().panels.single { it.title == "Noise" }.lines.first().points.dropLast(1).any { it != null })
    }

    @Test
    fun `a short period shows only the panels with a point a second`() {
        val minutes = listOf(GraphSample.of(nowMs, mapOf(GraphField.NOISE_DBFS to -20.0, GraphField.VIBRATION_G to 0.1)))
        for (period in listOf(ViewPeriod.MINUTE, ViewPeriod.SIX_MINUTES)) {
            for (screen in listOf(
                sensorGraphScreen(minutes, period, nowMs),
                monitorGraphScreen(minutes, minutes, period, nowMs)
            )) {
                val panels = screen.sections.flatMap { it.panels }.map { it.title }
                assertEquals("$period", listOf("Noise", "Light"), panels)
                assertNull(screen.sitting)
                assertNull(screen.homeDistance)
                assertNull(screen.connectionStrip)
            }
        }
        val hour = monitorGraphScreen(minutes, minutes, ViewPeriod.HOUR, nowMs)
        assertTrue("The longer periods keep every panel", hour.sections.flatMap { it.panels }.any { it.title == "Vibration" })
        assertNotNull(hour.sitting)
        assertNotNull(hour.homeDistance)
        assertNotNull(hour.connectionStrip)
    }

    @Test
    fun `the per-second history keeps the last six minutes before its newest second`() {
        val history = SecondHistory()
        history.add((0..400).map { GraphSample.of(nowMs + it * 1_000L, mapOf(GraphField.NOISE_DBFS to -50.0)) })
        history.add(GraphSample.of(nowMs + 400_000L, mapOf(GraphField.NOISE_DBFS to -10.0)))
        val kept = history.samples.value
        assertEquals(360, kept.size)
        assertEquals(nowMs + 41_000L, kept.first().timeMs)
        assertEquals("A second already kept is not replaced", -50f, kept.last()[GraphField.NOISE_DBFS])
        assertEquals(nowMs + 400_000L, history.newestTimeMs)
        history.clear()
        assertEquals(0L, history.newestTimeMs)
    }
}
