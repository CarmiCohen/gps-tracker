package com.jd.app.sensor

import com.jd.core.shared.LocationUpdate
import com.jd.core.shared.RowStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SIMP-NOV22.8-S1, SIMP-NOV22.8-S2: while nobody looks at a Monitor one row per 10 s goes to the relay; alarm rows,
 * held-back alerts and state changes always go; rows left out while a Monitor was in the room are named as paced.
 */
class UnwatchedRowPacingTest {

    private fun row(seq: Long) = LocationUpdate(sequenceId = seq)

    private fun UnwatchedRowPacing.sent(
        row: LocationUpdate,
        atS: Int,
        connected: Boolean = true,
        inRoom: Boolean = true,
        watched: Boolean = false
    ) = rowToSend(row, connected, inRoom, watched, nowMs = atS * 1000L)

    private fun UnwatchedRowPacing.send(
        row: LocationUpdate,
        atS: Int,
        connected: Boolean = true,
        inRoom: Boolean = true,
        watched: Boolean = false
    ) = sent(row, atS, connected, inRoom, watched) != null

    private fun sentOf(pacing: UnwatchedRowPacing, seconds: IntRange, connected: Boolean = true, inRoom: Boolean = true, watched: Boolean = false) =
        seconds.count { pacing.send(row(it.toLong()), it, connected, inRoom, watched) }

    @Test
    fun whileWatchedEveryRowGoes() {
        assertEquals(60, sentOf(UnwatchedRowPacing(), 0 until 60, watched = true))
    }

    @Test
    fun whileUnwatchedOneRowPerTenSecondsGoes() {
        assertEquals(6, sentOf(UnwatchedRowPacing(), 0 until 60))
        assertEquals(6, sentOf(UnwatchedRowPacing(), 0 until 60, inRoom = false))
    }

    @Test
    fun whileOfflineEveryRowIsQueuedAsBefore() {
        assertEquals(60, sentOf(UnwatchedRowPacing(), 0 until 60, connected = false))
    }

    @Test
    fun anAlarmRowAlwaysGoesAndRestartsTheInterval() {
        val pacing = UnwatchedRowPacing()
        assertTrue(pacing.send(row(0), 0))
        assertTrue(pacing.send(row(3).copy(isCritical = true), 3))
        assertFalse(pacing.send(row(12), 12))
        assertTrue(pacing.send(row(13), 13))
    }

    @Test
    fun aRowWithHeldBackAlertsAlwaysGoes() {
        val pacing = UnwatchedRowPacing()
        assertTrue(pacing.send(row(0), 0))
        assertTrue(pacing.send(row(2).copy(heldBackAlerts = 2), 2))
    }

    @Test
    fun aChangedStateGoesAtOnce() {
        val pacing = UnwatchedRowPacing()
        assertTrue(pacing.send(row(0).copy(isPluggedIn = true), 0))
        assertFalse(pacing.send(row(1).copy(isPluggedIn = true), 1))
        assertTrue("Charger pulled", pacing.send(row(2).copy(isPluggedIn = false), 2))
        assertTrue("Fix lost", pacing.send(row(3).copy(isPluggedIn = false, status = RowStatus.NO_FIX), 3))
        assertFalse(pacing.send(row(4).copy(isPluggedIn = false, status = RowStatus.NO_FIX), 4))
    }

    @Test
    fun aMonitorComingBackGetsTheNextRowAtOnce() {
        val pacing = UnwatchedRowPacing()
        assertTrue(pacing.send(row(0), 0))
        assertFalse(pacing.send(row(1), 1))
        assertTrue(pacing.send(row(2), 2, watched = true))
        assertTrue(pacing.send(row(3), 3, watched = true))
    }

    @Test
    fun rowsLeftOutWhileAMonitorIsInTheRoomAreNamedAsPaced() {
        val pacing = UnwatchedRowPacing()
        assertTrue(pacing.send(row(100), 0))
        for (s in 1..9) assertFalse(pacing.send(row(100L + s), s))
        val next = row(110)
        val sent = pacing.sent(next, 10)
        assertEquals(100L, sent?.pacedFromSeq)
        assertNull("The sensing loop's own row is not changed", next.pacedFromSeq)
    }

    @Test
    fun aRowAfterNoneLeftOutIsNotPaced() {
        val pacing = UnwatchedRowPacing()
        assertTrue(pacing.send(row(1), 0, watched = true))
        val sent = pacing.sent(row(2), 1, watched = true)
        assertTrue(sent != null)
        assertNull(sent?.pacedFromSeq)
    }

    @Test
    fun rowsLeftOutWhileTheRoomWasEmptyAreNotPacedSoAReturningMonitorFillsThem() {
        val pacing = UnwatchedRowPacing()
        assertTrue(pacing.send(row(100), 0))
        assertFalse(pacing.send(row(101), 1, inRoom = false))
        assertFalse(pacing.send(row(102), 2))
        val sent = pacing.sent(row(103), 3, watched = true)
        assertTrue(sent != null)
        assertNull(sent?.pacedFromSeq)
    }
}
