package com.jd.app.monitor

import com.jd.core.shared.GnssSummary
import com.jd.core.shared.GraphField
import com.jd.core.ui.BatteryReading
import com.jd.core.ui.FixReading
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import androidx.core.location.LocationRequestCompat
import org.junit.Test

/** Chapter 192 (ISSUE-NOV10.8-O84 part 3): what the Monitor's own minute sample holds. */
class MonitorGraphsTest {

    @Test
    fun `the Monitor samples its link and the Sensor's rows`() {
        val sample = monitorGraphSample(1_800_000_000_000L, 100f, 259L, RowCounts(live = 60, backfilled = 120, missing = 4L))
        assertEquals(100f, sample[GraphField.LINK_UP_PERCENT])
        assertEquals(259f, sample[GraphField.LATENCY_MS])
        assertEquals(60f, sample[GraphField.ROWS_LIVE])
        assertEquals(120f, sample[GraphField.ROWS_BACKFILLED])
        assertEquals(4f, sample[GraphField.ROWS_MISSING])
        assertNull("The Sensor's fields", sample[GraphField.VIBRATION_G])
        assertNull("No latency while disconnected", monitorGraphSample(0L, 0f, null, RowCounts(0, 0, 0L))[GraphField.LATENCY_MS])
    }

    @Test
    fun `the Monitor samples its own battery and temperature`() {
        // ISSUE-DEC22.7-O266: drawn beside the Sensor's.
        val rows = RowCounts(0, 0, 0L)
        val sample = monitorGraphSample(0L, 100f, 200L, rows, BatteryReading(level = 72, isCharging = true, tempCelsius = 29.5f))
        assertEquals(72f, sample[GraphField.BATTERY_PERCENT])
        assertEquals(1f, sample[GraphField.CHARGING])
        assertEquals(29.5f, sample[GraphField.TEMPERATURE_C])
        val unknown = monitorGraphSample(0L, 100f, 200L, rows, BatteryReading())
        assertNull("Not known: no level, no charging", unknown[GraphField.BATTERY_PERCENT])
        assertNull(unknown[GraphField.CHARGING])
        assertNull(unknown[GraphField.TEMPERATURE_C])
    }

    @Test
    fun `the Monitor samples its own GNSS, unknown without fine location`() {
        // ISSUE-DEC23.8-O277: drawn beside the Sensor's.
        val rows = RowCounts(0, 0, 0L)
        val sample = monitorGraphSample(0L, 100f, 200L, rows, gnss = OwnGnssReading(GnssSummary(9, 31, 27.5f), 6f))
        assertEquals(6f, sample[GraphField.ACCURACY_M])
        assertEquals(9f, sample[GraphField.SATS_USED])
        assertEquals(31f, sample[GraphField.SATS_IN_VIEW])
        assertEquals(27.5f, sample[GraphField.SIGNAL_DBHZ])
        val unknown = monitorGraphSample(0L, 100f, 200L, rows)
        listOf(GraphField.ACCURACY_M, GraphField.SATS_USED, GraphField.SATS_IN_VIEW, GraphField.SIGNAL_DBHZ).forEach { assertNull(it.name, unknown[it]) }
        val stopped = monitorGraphSample(0L, 100f, 200L, rows, gnss = OwnGnssReading(GnssSummary(0, 0, null)))
        assertEquals("GPS stopped: no satellites", 0f, stopped[GraphField.SATS_USED])
        assertNull("No signal without a used satellite", stopped[GraphField.SIGNAL_DBHZ])
    }

    @Test
    fun `the own accuracy is a fix of the last minute only`() {
        val timeMs = 1_800_000_060_000L
        fun fix(ageMs: Long, accuracy: Float = 5f) = FixReading(timeMs - ageMs, accuracy, null)
        assertEquals(5f, ownFixAccuracy(fix(10_000L), timeMs))
        assertNull("The chip lost its fix: the last one is old", ownFixAccuracy(fix(60_000L), timeMs))
        assertNull("A fix without accuracy", ownFixAccuracy(fix(10_000L, accuracy = 0f), timeMs))
        assertNull(ownFixAccuracy(null, timeMs))
    }

    @Test
    fun `the own accuracy comes from GNSS fixes that do not wait for movement`() {
        // ISSUE-DEC23.8-O277: a Monitor standing still keeps a fix in every minute.
        val request = MonitorLocationSource.GNSS_GRAPH_REQUEST
        assertEquals(0f, request.minUpdateDistanceMeters)
        assertTrue("A fix in every minute sample", request.intervalMillis < com.jd.core.shared.GRAPH_SAMPLE_INTERVAL_MS)
        assertEquals(LocationRequestCompat.QUALITY_HIGH_ACCURACY, request.quality)
    }
}
