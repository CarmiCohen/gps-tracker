package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ISSUE-DEC29.2-O368: a time with no real-time connection to the Sensor is one span, from the last thing received to the
 * first again, told alike by the Events line, the connection strip and the Graphs' Summary, as at 03:37 on 2026-12-29:
 * 57 s, while both links counted as up and no rows were missing.
 */
class SensorOutagesTest {

    private val nowMs = 1_800_000_000_000L
    private val minute = GRAPH_SAMPLE_INTERVAL_MS

    private fun event(id: String, atMs: Long, text: UserText, source: EventSource = EventSource.MONITOR) =
        EventEntry(id, atMs, source, EventLevel.WARNING, text.message(), text = text)

    private fun offline(atMs: Long) = event("off$atMs", atMs, UserText(UserTextKey.SENSOR_OFFLINE))
    private fun online(atMs: Long) = event("on$atMs", atMs, UserText(UserTextKey.SENSOR_ONLINE))
    private fun sample(atMs: Long, vararg readings: Pair<GraphField, Number?>) = GraphSample.of(atMs, readings.toMap())

    @Test
    fun `an outage runs from the offline line to the online line`() {
        val lastHeard = nowMs - 10 * minute + 3_000L
        val outages = sensorOutages(listOf(offline(lastHeard), online(lastHeard + 57_000L)), nowMs - 60 * minute, nowMs, nowMs)
        assertEquals(listOf(SensorOutage(lastHeard, lastHeard + 57_000L, isOngoing = false)), outages)
        assertEquals("t for 57 s", outages.single().describeText { "t" }.message())
    }

    @Test
    fun `an outage still open lasts to now, and one open at a pairing change ends there`() {
        val paired = event("p", nowMs - 20 * minute, userText(UserTextKey.PAIRED_WITH, "X"))
        val events = listOf(offline(nowMs - 30 * minute), paired, offline(nowMs - 5 * minute))
        val outages = sensorOutages(events, nowMs - 60 * minute, nowMs, nowMs)
        assertEquals(
            listOf(
                SensorOutage(nowMs - 30 * minute, nowMs - 20 * minute, isOngoing = false),
                SensorOutage(nowMs - 5 * minute, nowMs, isOngoing = true)
            ),
            outages
        )
        assertEquals("t until now", outages.last().describeText { "t" }.message())
    }

    @Test
    fun `only this Monitor's lines count, and an outage outside the period is left out`() {
        val sensorLine = event("s", nowMs - 3 * minute, UserText(UserTextKey.SENSOR_OFFLINE), EventSource.SENSOR)
        val old = listOf(offline(nowMs - 120 * minute), online(nowMs - 119 * minute))
        assertEquals(emptyList<SensorOutage>(), sensorOutages(old + sensorLine, nowMs - 60 * minute, nowMs, nowMs))
    }

    @Test
    fun `an offline line recorded before this version, with its argument, still reads and counts`() {
        val older = event("o", nowMs - 2 * minute, userText(UserTextKey.SENSOR_OFFLINE, 35))
        assertEquals("No real-time connection with the Sensor", older.text!!.message())
        assertEquals(1, sensorOutages(listOf(older), nowMs - 60 * minute, nowMs, nowMs).size)
    }

    @Test
    fun `a minute with an outage is not connected though both links were up and no rows were missing`() {
        // Each sample covers the minute before it.
        val own = (0..2).map { sample(nowMs - it * minute, GraphField.LINK_UP_PERCENT to 100, GraphField.ROWS_MISSING to 0) }
        val sensor = (0..2).map { sample(nowMs - it * minute, GraphField.LINK_UP_PERCENT to 100) }
        val outage = SensorOutage(nowMs - 3 * minute + 3_000L, nowMs - 3 * minute + 60_000L, isOngoing = false)
        val strip = connectionStrip(sensor, own, nowMs - 3 * minute, nowMs, 3, listOf(outage))
        assertEquals(listOf(LinkPoint.NOT_CONNECTED, LinkPoint.CONNECTED, LinkPoint.CONNECTED), strip.points)
        assertEquals(
            listOf(LinkPoint.CONNECTED, LinkPoint.CONNECTED, LinkPoint.CONNECTED),
            connectionStrip(sensor, own, nowMs - 3 * minute, nowMs, 3).points
        )
    }

    @Test
    fun `the Monitor's Graphs screen gives the strip and the Summary the same outages`() {
        val own = (1..60).map { sample(nowMs - it * minute, GraphField.LINK_UP_PERCENT to 100, GraphField.ROWS_MISSING to 0) }
        val sensor = (0..60).map { sample(nowMs - it * minute, GraphField.LINK_UP_PERCENT to 100) }
        val lastHeard = nowMs - 30 * minute + 3_000L
        val events = listOf(offline(lastHeard), online(lastHeard + 57_000L))
        val screen = monitorGraphScreen(sensor, own, ViewPeriod.HOUR, nowMs, events)
        assertEquals(listOf(SensorOutage(lastHeard, lastHeard + 57_000L, isOngoing = false)), screen.sensorOutages)
        assertTrue("The strip shows it", LinkPoint.NOT_CONNECTED in screen.connectionStrip!!.points)
    }
}
