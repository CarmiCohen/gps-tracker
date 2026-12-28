package com.jd.app.monitor

import com.jd.core.shared.LocationUpdate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-DEC27.16-O352 (9): the relay's join replay of the last row is no contact with the Sensor and no live row. */
class LiveRowTallyTest {

    private fun row(seq: Long, replay: Boolean = false) =
        LocationUpdate(deviceId = "T", sequenceId = seq, timestamp = seq, isRelayReplay = replay)

    @Test
    fun `a replay at the join of a dead Sensor is neither contact nor a live row`() {
        val tally = LiveRowTally()
        val replay = row(7, replay = true)

        tally.onArrival(replay, nowMs = 1_000L)
        tally.onStored(replay)

        assertNull("No contact", tally.lastLiveMs("T"))
        assertEquals("No live row", 0, tally.takeStored())
        assertFalse("The thinning mark waits", mayAdvanceThinning(tally.lastLiveMs("T"), 1_000L, false, 0L))
    }

    @Test
    fun `live rows are contact and counted, a later replay keeps the last contact`() {
        val tally = LiveRowTally()
        listOf(row(8), row(9)).forEach { tally.onArrival(it, nowMs = 2_000L); tally.onStored(it) }
        tally.onArrival(row(9, replay = true), nowMs = 9_000L)

        assertEquals(2_000L, tally.lastLiveMs("T"))
        assertTrue(mayAdvanceThinning(tally.lastLiveMs("T"), 2_000L, false, 0L))
        assertEquals(2, tally.takeStored())
        assertEquals("Taken once", 0, tally.takeStored())
    }

    @Test
    fun `a live row the trail clear drops is contact but not counted`() {
        val tally = LiveRowTally()
        tally.onArrival(row(3), nowMs = 5_000L)

        assertEquals(5_000L, tally.lastLiveMs("T"))
        assertEquals(0, tally.takeStored())
    }
}
