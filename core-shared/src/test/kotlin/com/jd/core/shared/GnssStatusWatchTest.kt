package com.jd.core.shared

import com.jd.core.shared.GnssStatusWatch.Action
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ISSUE-DEC25.15-O325, ISSUE-DEC26.5-O335: a satellite status silent while the chip measures satellites is declared
 * lost and registered anew; a registration in the background tells whether the phone withholds it there.
 */
class GnssStatusWatchTest {

    /** Measurements of [count] satellites once a second from [fromMs] to [toMs]; the times of the actions not NONE. */
    private fun GnssStatusWatch.measure(fromMs: Long, toMs: Long, count: Int = 25): List<Pair<Long, Action>> =
        (fromMs..toMs step 1000L).map { it to onMeasurements(count, it) }.filter { it.second != Action.NONE }

    /** A status of 30 satellites with each measurement from [fromMs] to [toMs]; the actions not NONE. */
    private fun GnssStatusWatch.alive(fromMs: Long, toMs: Long): List<Pair<Long, Action>> =
        (fromMs..toMs step 1000L).flatMap { listOf(it to onMeasurements(25, it), it to onStatus(30)) }.filter { it.second != Action.NONE }

    @Test
    fun `a minute of measured satellites without a status declares it lost, then registers anew every 5 min`() {
        val watch = GnssStatusWatch()
        assertEquals(
            listOf(60_000L to Action.STATUS_LOST, 360_000L to Action.RESTART_GNSS, 660_000L to Action.RESTART_GNSS),
            watch.measure(0L, 700_000L)
        )
        assertEquals(3, watch.restarts)
        assertTrue(watch.isLost)
    }

    @Test
    fun `a status with satellites never restarts them`() {
        val watch = GnssStatusWatch()
        for (t in 0L..600_000L step 1000L) {
            assertEquals(Action.NONE, watch.onMeasurements(25, t))
            if (t % 5000L == 0L) assertEquals(Action.NONE, watch.onStatus(30))
        }
    }

    @Test
    fun `a status with no satellites does not count as one`() {
        val watch = GnssStatusWatch()
        for (t in 0L until 60_000L step 1000L) {
            watch.onMeasurements(25, t)
            assertEquals(Action.NONE, watch.onStatus(0))
        }
        assertEquals(Action.STATUS_LOST, watch.onMeasurements(25, 60_000L))
    }

    @Test
    fun `ISSUE-DEC26_5-O341 a chip running in short spells is never declared lost by silence summed across its gaps`() {
        val watch = GnssStatusWatch()
        // Spells of 20 s, 30 s apart, for 10 min: no spell is silent for a minute.
        val actions = (0L until 600_000L step 50_000L).flatMap { start -> watch.measure(start, start + 19_000L) }
        assertEquals(emptyList<Pair<Long, Action>>(), actions)
        assertFalse(watch.isLost)
    }

    @Test
    fun `ISSUE-DEC26_5-O341 silence counts from the first measurement of a spell`() {
        val watch = GnssStatusWatch()
        assertEquals(emptyList<Pair<Long, Action>>(), watch.measure(0L, 30_000L))
        // 11 s without measurements: a new spell, silent for its own minute.
        assertEquals(listOf(101_000L to Action.STATUS_LOST), watch.measure(41_000L, 110_000L))
    }

    @Test
    fun `fewer measured satellites than a fix needs say nothing`() {
        val watch = GnssStatusWatch()
        assertEquals(emptyList<Pair<Long, Action>>(), watch.measure(0L, 600_000L, count = GnssStatusWatch.MIN_MEASURED_SATELLITES - 1))
    }

    @Test
    fun `the status coming back after a loss is reported once`() {
        val watch = GnssStatusWatch()
        watch.measure(0L, 60_000L)
        assertEquals(Action.STATUS_BACK, watch.onStatus(46))
        assertEquals(1, watch.restarts)
        assertFalse(watch.isLost)
        assertEquals(Action.NONE, watch.onStatus(46))
    }

    @Test
    fun `a new silence after the status came back waits its own minute`() {
        val watch = GnssStatusWatch()
        watch.measure(0L, 60_000L)
        watch.onStatus(46)
        assertEquals(listOf(162_000L to Action.STATUS_LOST), watch.measure(102_000L, 200_000L))
        assertEquals(1, watch.restarts)
    }

    @Test
    fun `a registration in the background that stays silent is withheld by the phone`() {
        val watch = GnssStatusWatch()
        watch.onRegistered(0L, screenInFront = false)
        assertNull(watch.withheldInBackground)
        watch.measure(0L, 60_000L)
        assertEquals(true, watch.withheldInBackground)
    }

    @Test
    fun `a status on a registration in the background clears the verdict`() {
        val watch = GnssStatusWatch()
        watch.onRegistered(0L, screenInFront = false)
        watch.measure(0L, 60_000L)
        watch.onRegistered(60_000L, screenInFront = false)
        assertEquals(Action.STATUS_BACK, watch.onStatus(45))
        assertEquals(false, watch.withheldInBackground)
    }

    @Test
    fun `a registration with a Sensor screen in front tells nothing about the background`() {
        val watch = GnssStatusWatch()
        watch.onRegistered(0L, screenInFront = true)
        watch.measure(0L, 60_000L)
        assertNull(watch.withheldInBackground)
        watch.onRegistered(60_000L, screenInFront = true)
        watch.onStatus(45)
        assertNull(watch.withheldInBackground)
    }

    @Test
    fun `a registration soon after the screen left the front tells nothing, one after the settle time does`() {
        val watch = GnssStatusWatch(backgroundSettleMs = 90_000L)
        watch.onScreen(inFront = true, nowMs = 0L)
        watch.onScreen(inFront = false, nowMs = 10_000L)
        watch.onRegistered(20_000L, screenInFront = false)
        watch.measure(20_000L, 80_000L)
        assertNull(watch.withheldInBackground)
        watch.onRegistered(100_000L, screenInFront = false)
        watch.onStatus(45)
        assertEquals(false, watch.withheldInBackground)
    }

    @Test
    fun `a Sensor screen coming to the front while the status is lost registers anew at once`() {
        val watch = GnssStatusWatch()
        watch.onRegistered(0L, screenInFront = false)
        watch.measure(0L, 60_000L)
        assertEquals(Action.NONE, watch.onScreen(inFront = false, nowMs = 70_000L))
        assertEquals(Action.RESTART_GNSS, watch.onScreen(inFront = true, nowMs = 80_000L))
        assertEquals(2, watch.restarts)
        watch.onRegistered(80_000L, screenInFront = true)
        assertEquals(Action.STATUS_BACK, watch.onStatus(45))
        assertEquals("a registration in front does not clear the background verdict", true, watch.withheldInBackground)
    }

    @Test
    fun `a Sensor screen coming to the front with the status alive changes nothing`() {
        val watch = GnssStatusWatch()
        watch.alive(0L, 10_000L)
        assertEquals(Action.NONE, watch.onScreen(inFront = true, nowMs = 11_000L))
    }

    @Test
    fun `a requested check registers once in the background while the status is alive`() {
        val watch = GnssStatusWatch(backgroundSettleMs = 90_000L)
        watch.onScreen(inFront = true, nowMs = 0L)
        watch.onRegistered(0L, screenInFront = true)
        watch.requestBackgroundCheck()
        assertEquals("not while a Sensor screen is in front", emptyList<Pair<Long, Action>>(), watch.alive(0L, 30_000L))
        watch.onScreen(inFront = false, nowMs = 30_000L)
        assertEquals("only after the settle time", listOf(120_000L to Action.CHECK_BACKGROUND), watch.alive(31_000L, 200_000L))
    }

    @Test
    fun `a check registration that stays silent is withheld, and one that brings the status is not`() {
        val withheld = GnssStatusWatch()
        withheld.requestBackgroundCheck()
        assertEquals(Action.CHECK_BACKGROUND, withheld.onMeasurements(25, 0L))
        withheld.onRegistered(0L, screenInFront = false)
        assertEquals(listOf(60_000L to Action.STATUS_LOST), withheld.measure(1_000L, 60_000L))
        assertEquals(true, withheld.withheldInBackground)

        val delivered = GnssStatusWatch()
        delivered.requestBackgroundCheck()
        assertEquals(Action.CHECK_BACKGROUND, delivered.onMeasurements(25, 0L))
        delivered.onRegistered(0L, screenInFront = false)
        delivered.onStatus(30)
        assertEquals(false, delivered.withheldInBackground)
        assertEquals("the check is done", emptyList<Pair<Long, Action>>(), delivered.alive(1_000L, 30_000L))
    }
}
