package com.jd.core.shared

import com.jd.core.shared.GnssStatusWatch.Action
import org.junit.Assert.assertEquals
import org.junit.Test

/** ISSUE-DEC25.15-O325: a satellite status silent while the chip measures satellites has its callbacks restarted. */
class GnssStatusWatchTest {

    /** Measurements of [count] satellites once a second from [fromMs] to [toMs]; the times of the actions not NONE. */
    private fun GnssStatusWatch.measure(fromMs: Long, toMs: Long, count: Int = 25): List<Pair<Long, Action>> =
        (fromMs..toMs step 1000L).map { it to onMeasurements(count, it) }.filter { it.second != Action.NONE }

    @Test
    fun `a minute of measured satellites without a status restarts the callbacks, then every 5 min`() {
        val watch = GnssStatusWatch()
        assertEquals(
            listOf(60_000L, 360_000L, 660_000L).map { it to Action.RESTART_GNSS },
            watch.measure(0L, 700_000L)
        )
        assertEquals(3, watch.restarts)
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
        assertEquals(Action.RESTART_GNSS, watch.onMeasurements(25, 60_000L))
    }

    @Test
    fun `fewer measured satellites than a fix needs say nothing`() {
        val watch = GnssStatusWatch()
        assertEquals(emptyList<Pair<Long, Action>>(), watch.measure(0L, 600_000L, count = GnssStatusWatch.MIN_MEASURED_SATELLITES - 1))
    }

    @Test
    fun `the status coming back after a restart is reported once`() {
        val watch = GnssStatusWatch()
        watch.measure(0L, 60_000L)
        assertEquals(Action.STATUS_BACK, watch.onStatus(46))
        assertEquals(1, watch.restarts)
        assertEquals(Action.NONE, watch.onStatus(46))
    }

    @Test
    fun `a new silence after the status came back waits its own minute`() {
        val watch = GnssStatusWatch()
        watch.measure(0L, 60_000L)
        watch.onStatus(46)
        assertEquals(listOf(162_000L to Action.RESTART_GNSS), watch.measure(102_000L, 200_000L))
        assertEquals(1, watch.restarts)
    }
}
