package com.jd.app.sensor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** SIMP-NOV22.8-S1: while no Monitor watches, one row per 10 s goes to the relay; alarm rows always go. */
class UnwatchedRowPacingTest {

    private fun sentOf(pacing: UnwatchedRowPacing, seconds: IntRange, connected: Boolean = true, watched: Boolean = false) =
        seconds.count { pacing.shouldSend(connected, watched, isCritical = false, nowMs = it * 1000L) }

    @Test
    fun whileWatchedEveryRowGoes() {
        assertEquals(60, sentOf(UnwatchedRowPacing(), 0 until 60, watched = true))
    }

    @Test
    fun whileUnwatchedOneRowPerTenSecondsGoes() {
        assertEquals(6, sentOf(UnwatchedRowPacing(), 0 until 60))
    }

    @Test
    fun whileOfflineEveryRowIsQueuedAsBefore() {
        assertEquals(60, sentOf(UnwatchedRowPacing(), 0 until 60, connected = false))
    }

    @Test
    fun anAlarmRowAlwaysGoesAndRestartsTheInterval() {
        val pacing = UnwatchedRowPacing()
        assertTrue(pacing.shouldSend(true, false, isCritical = false, nowMs = 0L))
        assertTrue(pacing.shouldSend(true, false, isCritical = true, nowMs = 3_000L))
        assertFalse(pacing.shouldSend(true, false, isCritical = false, nowMs = 12_000L))
        assertTrue(pacing.shouldSend(true, false, isCritical = false, nowMs = 13_000L))
    }

    @Test
    fun aMonitorComingBackGetsTheNextRowAtOnce() {
        val pacing = UnwatchedRowPacing()
        assertTrue(pacing.shouldSend(true, false, false, 0L))
        assertFalse(pacing.shouldSend(true, false, false, 1_000L))
        assertTrue(pacing.shouldSend(true, true, false, 2_000L))
        assertTrue(pacing.shouldSend(true, true, false, 3_000L))
    }
}
