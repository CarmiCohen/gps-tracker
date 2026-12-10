package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-NOV29.4-O173: the sitting period on the Sensor's rows, and its end once, with its length. */
class SeatedRowsTest {

    private val rows = SeatedRows().apply { onSitAlert(isHeld = false) }

    private fun stamped(isSeated: Boolean, nowMs: Long): Pair<Boolean, LocationUpdate> =
        LocationUpdate().let { rows.stamp(it, isSeated, nowMs) to it }

    @Test
    fun aRowCarriesSeatedWhileThePeriodIsOpen() {
        val (isEnd, row) = stamped(isSeated = true, nowMs = 1_000L)
        assertFalse(isEnd)
        assertTrue(row.isSeated)
        assertNull(row.sitForMs)
        assertFalse("No period", stamped(isSeated = false, nowMs = 2_000L).second.isSeated)
    }

    @Test
    fun theFirstRowAfterTheEndCarriesItsLengthOnce() {
        rows.onSitPeriod(SitPeriodEvent(SitPeriodEvent.Kind.CONFIRMED, startMs = 10_000L, atMs = 40_000L))
        assertFalse("A confirmation is no end", stamped(isSeated = true, nowMs = 41_000L).first)

        rows.onSitPeriod(SitPeriodEvent(SitPeriodEvent.Kind.ENDED_STOOD_UP, startMs = 10_000L, atMs = 730_000L))
        // The loop read the period still open just before it closed: the end wins, the row is no longer seated.
        val (isEnd, row) = stamped(isSeated = true, nowMs = 850_000L)
        assertTrue("Sent as a critical row", isEnd)
        assertFalse(row.isSeated)
        assertEquals(720_000L, row.sitForMs)
        assertEquals(120_000L, row.sitAgoMs)

        val (isEndAgain, next) = stamped(isSeated = false, nowMs = 851_000L)
        assertFalse(isEndAgain)
        assertNull(next.sitForMs)
        assertNull(next.sitAgoMs)
    }

    @Test
    fun aQuietEndIsDatedToTheLastMovement() {
        rows.onSitPeriod(SitPeriodEvent(SitPeriodEvent.Kind.ENDED_QUIET, startMs = 0L, atMs = 300_000L))
        val row = stamped(isSeated = false, nowMs = 300_000L + SIT_QUIET_END_MS).second
        assertEquals(300_000L, row.sitForMs)
        assertEquals(SIT_QUIET_END_MS, row.sitAgoMs)
    }

    /** ISSUE-DEC1.6-O188: the teach page held the sit alert; the Monitor must not raise it from the rows instead. */
    @Test
    fun aPeriodOpenedByAHeldSitNeverReachesTheRows() {
        val held = SeatedRows().apply { onSitAlert(isHeld = true) }
        val open = LocationUpdate().also { held.stamp(it, isSeated = true, nowMs = 1_000L) }
        assertFalse(open.isSeated)

        held.onSitPeriod(SitPeriodEvent(SitPeriodEvent.Kind.ENDED_STOOD_UP, startMs = 0L, atMs = 60_000L))
        val after = LocationUpdate()
        assertFalse("No end row for a period the Monitor never saw", held.stamp(after, isSeated = true, nowMs = 61_000L))
        assertFalse(after.isSeated)
        assertNull(after.sitForMs)

        held.onSitAlert(isHeld = false) // The next sit is sent.
        assertTrue(LocationUpdate().also { held.stamp(it, isSeated = true, nowMs = 200_000L) }.isSeated)
    }

    @Test
    fun aPeriodSeenBeforeItsAlertWaitsForIt() {
        // The sentinel opens the period before its alert is handled: the row in between is not seated.
        val fresh = SeatedRows()
        assertFalse(LocationUpdate().also { fresh.stamp(it, isSeated = true, nowMs = 1_000L) }.isSeated)
        fresh.onSitAlert(isHeld = false)
        assertTrue(LocationUpdate().also { fresh.stamp(it, isSeated = true, nowMs = 2_000L) }.isSeated)
    }

    @Test
    fun aPooledRowIsResetToNoPeriod() {
        val row = LocationUpdate(isSeated = true, sitForMs = 1L, sitAgoMs = 2L).apply { reset() }
        assertEquals(LocationUpdate(), row)
    }
}
