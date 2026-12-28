package com.jd.app.monitor

import com.jd.core.shared.LocationUpdate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A Sensor's freshness is judged by the Monitor's clock, not the Sensor's (ISSUE-DEC28.7-O361). */
class HeardTimesTest {

    private val now = 1_800_000_000_000L
    private val clockStepMs = 650_000L

    private fun row(sensorTimeMs: Long, ageMs: Long = 0L, isReplay: Boolean = false, id: String = "S-A15") =
        LocationUpdate(deviceId = id, timestamp = sensorTimeMs, ageMs = ageMs, isRelayReplay = isReplay)

    @Test
    fun liveRowFromSensorWithClockBehindIsCurrent() {
        val heard = (null as HeardTimes?).onRow(row(now - clockStepMs), arrivedAtMs = now, isFix = true)
        val lastHeard = lastHeardAtMs(heard, "S-A15", now - clockStepMs)
        assertEquals(now, lastHeard)
        assertEquals(MarkerLook(), sensorMarkerLook(lastHeard, now + 5_000L, texts))
    }

    @Test
    fun rowFromSensorWithClockAheadAgesByArrival() {
        val heard = (null as HeardTimes?).onRow(row(now + clockStepMs), arrivedAtMs = now, isFix = false)
        assertEquals(now, lastHeardAtMs(heard, "S-A15", now + clockStepMs))
        assertNull(heard?.fixAtMs)
        assertEquals(true, sensorMarkerLook(lastHeardAtMs(heard, "S-A15", null), now + TRACKER_PRESENT_MS, texts).isStale)
    }

    @Test
    fun heldRowCountsFromWhenItWasTaken() {
        val heard = (null as HeardTimes?).onRow(row(now - clockStepMs - 60_000L, ageMs = 60_000L), arrivedAtMs = now, isFix = true)
        assertEquals(now - 60_000L, heard?.rowAtMs)
        assertEquals(now - 60_000L, heard?.fixAtMs)
    }

    @Test
    fun laterHeldRowDoesNotMoveLastHeardBack() {
        val live = (null as HeardTimes?).onRow(row(now), arrivedAtMs = now, isFix = true)
        val held = live.onRow(row(now - 300_000L, ageMs = 300_000L), arrivedAtMs = now + 1_000L, isFix = true)
        assertEquals(now, held?.rowAtMs)
        assertEquals(now, held?.fixAtMs)
    }

    @Test
    fun relayReplayIsNotHeardLive() {
        val heard = (null as HeardTimes?).onRow(row(now - 3_600_000L, isReplay = true), arrivedAtMs = now, isFix = true)
        assertNull(heard)
        assertEquals(now - 3_600_000L, lastHeardAtMs(heard, "S-A15", now - 3_600_000L))
    }

    @Test
    fun anotherSensorStartsOverAndIsNotUsedForTheTarget() {
        val heard = (null as HeardTimes?).onRow(row(now, id = "X"), arrivedAtMs = now, isFix = true)
        assertEquals(now - 1_000L, lastHeardAtMs(heard, "S-A15", now - 1_000L))
        val switched = heard.onRow(row(now - 50_000L), arrivedAtMs = now + 10_000L, isFix = false)
        assertEquals(HeardTimes("S-A15", rowAtMs = now + 10_000L), switched)
    }

    private val texts = com.jd.core.ui.StringsXmlTexts(listOf(R.string::class.java), listOf("app-monitor"))
}
