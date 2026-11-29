package com.jd.app.sensor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-NOV5.2-O16: a reinstalled Sensor numbers its rows above every row the Monitor holds from its earlier install. */
class SequenceStartTest {

    private val day = 86_400_000L
    private val now = SEQUENCE_CLOCK_ORIGIN_MS + 332 * day // 2026-11-29

    @Test
    fun freshBufferStartsAtTheClockFloor() {
        assertEquals(332 * day / FASTEST_ROW_INTERVAL_MS + SEQUENCE_FLOOR_MARGIN, startSequence(0L, 0L, now))
    }

    @Test
    fun reinstallStartsAboveTheOldInstallsHighestPossibleNumber() {
        val installedAt = now - 30 * day
        val firstNumber = startSequence(0L, 0L, installedAt)
        val reinstalledAt = installedAt + 10 * day
        // One row per FASTEST_ROW_INTERVAL_MS for ten days: the most the old install can have numbered.
        val oldTop = firstNumber + 10 * day / FASTEST_ROW_INTERVAL_MS - 1
        assertTrue(startSequence(0L, 0L, reinstalledAt) > oldTop)
    }

    @Test
    fun reinstallStartsAboveASensorThatBeganAtZero() {
        val oldTop = 1_000_000L // about 11 days at one row a second
        assertTrue(startSequence(0L, 0L, now) > oldTop)
    }

    @Test
    fun bufferWithNumbersContinuesWithoutAGap() {
        assertEquals(500_001L, startSequence(500_001L, 0L, now))
    }

    @Test
    fun importedFloorAboveTheBufferWins() {
        assertEquals(700_000L, startSequence(500_001L, 700_000L, now))
    }

    @Test
    fun importedFloorAboveTheClockFloorWinsOnAFreshBuffer() {
        val floor = sequenceClockFloor(now) + 5L
        assertEquals(floor, startSequence(0L, floor, now))
    }

    @Test
    fun clockBeforeTheOriginFallsBackToTheStoredFloor() {
        assertEquals(0L, sequenceClockFloor(0L))
        assertEquals(42L, startSequence(0L, 42L, nowMs = 0L))
    }
}
