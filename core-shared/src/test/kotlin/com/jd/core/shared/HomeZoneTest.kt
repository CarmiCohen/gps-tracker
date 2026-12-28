package com.jd.core.shared

import com.jd.core.shared.SentinelLogic.GeofenceState.INSIDE
import com.jd.core.shared.SentinelLogic.GeofenceState.OUTSIDE
import com.jd.core.shared.SentinelLogic.GeofenceState.UNKNOWN
import com.jd.core.shared.SentinelLogic.GeofenceTransition.ENTER
import com.jd.core.shared.SentinelLogic.GeofenceTransition.EXIT
import com.jd.core.shared.SentinelLogic.GeofenceTransition.NONE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Chapter 156 (ISSUE-NOV8.13-O51): the Sensor checks each fix against the Monitor user's Home Points.
 * One degree of latitude is about 111 km, so 0.001 degrees is about 111 m.
 */
class HomeZoneTest {

    private val home = HomePoint(32.0, 34.0)
    private val config = GeofenceConfig(points = listOf(home), radiusMeters = 100.0, revision = 1L)

    private fun northOfHome(meters: Double) = 32.0 + meters / 111_195.0

    @Test
    fun `leaving the only home point is an exit`() {
        val inside = SentinelLogic.evaluateHomeZone(northOfHome(50.0), 34.0, 5f, config, INSIDE)
        assertEquals(INSIDE, inside.currentState)
        assertEquals(NONE, inside.transition)

        val out = SentinelLogic.evaluateHomeZone(northOfHome(300.0), 34.0, 5f, config, INSIDE)
        assertEquals(OUTSIDE, out.currentState)
        assertEquals(EXIT, out.transition)
        assertEquals(300.0, out.distanceToCenter, 2.0)
    }

    @Test
    fun `coming back is an enter, and the next exit alarms again`() {
        val back = SentinelLogic.evaluateHomeZone(northOfHome(20.0), 34.0, 5f, config, OUTSIDE)
        assertEquals(ENTER, back.transition)
        val again = SentinelLogic.evaluateHomeZone(northOfHome(400.0), 34.0, 5f, config, back.currentState)
        assertEquals(EXIT, again.transition)
    }

    @Test
    fun `the first fix after a start or a change sets the state without a transition`() {
        val away = SentinelLogic.evaluateHomeZone(northOfHome(5_000.0), 34.0, 5f, config, UNKNOWN)
        assertEquals(OUTSIDE, away.currentState)
        assertEquals("Being away when checking starts is not a breach", NONE, away.transition)

        val home = SentinelLogic.evaluateHomeZone(northOfHome(10.0), 34.0, 5f, config, UNKNOWN)
        assertEquals(INSIDE, home.currentState)
        assertEquals(NONE, home.transition)
    }

    @Test
    fun `the home area reaches six accuracies beyond the radius`() {
        // ISSUE-DEC2.9-O193: radius 100 m and 20 m accuracy give a 220 m boundary.
        assertEquals(220.0, SentinelLogic.homeBoundaryMeters(100.0, 20f), 0.0)
        val within = SentinelLogic.evaluateHomeZone(northOfHome(150.0), 34.0, 20f, config, INSIDE)
        assertEquals(INSIDE, within.currentState)
        assertEquals("150 m with 20 m accuracy is still home", NONE, within.transition)

        val beyond = SentinelLogic.evaluateHomeZone(northOfHome(250.0), 34.0, 20f, config, INSIDE)
        assertEquals(EXIT, beyond.transition)

        // A poor fix widens the area: 400 m with 80 m accuracy (580 m boundary) is no breach.
        val noisy = SentinelLogic.evaluateHomeZone(northOfHome(400.0), 34.0, 80f, config, INSIDE)
        assertEquals("GPS noise raises no breach", NONE, noisy.transition)
    }

    @Test
    fun `a radius of 0 m is a home area of six accuracies around the point`() {
        val zero = config.withRadius(0.0)
        val atHome = SentinelLogic.evaluateHomeZone(northOfHome(30.0), 34.0, 8f, zero, UNKNOWN)
        assertEquals("30 m with 8 m accuracy is within 48 m", INSIDE, atHome.currentState)

        val left = SentinelLogic.evaluateHomeZone(northOfHome(60.0), 34.0, 8f, zero, atHome.currentState)
        assertEquals(OUTSIDE, left.currentState)
        assertEquals("Leaving a 0 m home area still alarms", EXIT, left.transition)
    }

    @Test
    fun `a fix with no accuracy counts as 15 m`() {
        assertEquals(190.0, SentinelLogic.homeBoundaryMeters(100.0, 0f), 0.0)
        assertEquals(190.0, SentinelLogic.homeBoundaryMeters(100.0, -1f), 0.0)
    }

    @Test
    fun `back home only 5 m inside the boundary`() {
        // Boundary 130 m (radius 100, accuracy 5): 127 m keeps the state, 124 m is home again.
        val wavering = SentinelLogic.evaluateHomeZone(northOfHome(127.0), 34.0, 5f, config, OUTSIDE)
        assertEquals(OUTSIDE, wavering.currentState)
        assertEquals(NONE, wavering.transition)

        val back = SentinelLogic.evaluateHomeZone(northOfHome(124.0), 34.0, 5f, config, OUTSIDE)
        assertEquals(ENTER, back.transition)
    }

    @Test
    fun `the tracker is home while inside any home point`() {
        val second = HomePoint(northOfHome(1_000.0), 34.0)
        val two = config.withPoint(second)
        val atSecond = SentinelLogic.evaluateHomeZone(northOfHome(1_020.0), 34.0, 5f, two, INSIDE)
        assertEquals(INSIDE, atSecond.currentState)
        assertEquals(NONE, atSecond.transition)
        assertEquals(20.0, atSecond.distanceToCenter, 2.0)

        val between = SentinelLogic.evaluateHomeZone(northOfHome(500.0), 34.0, 5f, two, INSIDE)
        assertEquals(EXIT, between.transition)
    }

    @Test
    fun `no home points means no geofence`() {
        val none = SentinelLogic.evaluateHomeZone(northOfHome(5_000.0), 34.0, 5f, GeofenceConfig(), INSIDE)
        assertEquals(UNKNOWN, none.currentState)
        assertEquals(NONE, none.transition)
        assertFalse(GeofenceConfig().isActive)
    }

    @Test
    fun `edits keep the radius in range and the revision always grows`() {
        // ISSUE-DEC2.9-O193: any radius from 0 m up, no upper limit.
        assertEquals(0.0, config.withRadius(0.0).radiusMeters, 0.0)
        assertEquals(1.0, config.withRadius(1.0).radiusMeters, 0.0)
        assertEquals(0.0, config.withRadius(-5.0).radiusMeters, 0.0)
        assertEquals(10_000.0, config.withRadius(10_000.0).radiusMeters, 0.0)
        assertEquals(config.radiusMeters, config.withRadius(Double.NaN).radiusMeters, 0.0)
        assertEquals(250.0, config.withRadius(250.0).radiusMeters, 0.0)

        val two = config.withPoint(HomePoint(1.0, 2.0))
        assertEquals(listOf(home), two.withoutPoint(1).points)
        assertEquals("An index that is gone changes nothing", two, two.withoutPoint(5))
        assertTrue(two.cleared().points.isEmpty())
        assertEquals(two.radiusMeters, two.cleared().radiusMeters, 0.0)

        val previous = config.copy(revision = 5_000L)
        assertEquals(6_000L, config.revisedAfter(previous, nowMs = 6_000L).revision)
        assertEquals("A clock that went back still yields a newer revision", 5_001L, config.revisedAfter(previous, nowMs = 10L).revision)
    }

    /**
     * ISSUE-DEC27.16-O357: the revision is a logical clock: a Monitor whose clock runs an hour fast does not win the
     * later edits of a Monitor that took its set, so wall clocks do not decide which edit wins.
     */
    @Test
    fun `a later edit wins over a set from a Monitor whose clock runs fast`() {
        val nowMs = 1_800_000_000_000L
        val fast = config.revisedAfter(config.copy(revision = nowMs - 60_000L), nowMs = nowMs + 3_600_000L)
        val taken = fast // The other Monitor stores the shared set it took.
        val later = taken.cleared().revisedAfter(taken, nowMs = nowMs + 60_000L)
        assertTrue(later.supersedes(fast))
        assertTrue(later.cleared().revisedAfter(later, nowMs = nowMs + 120_000L).supersedes(later))
    }

    /** Chapter 253 (ISSUE-NOV22.7-O134): one shared set, the newest edit wins on every phone. */
    @Test
    fun `only a newer revision replaces a set`() {
        val older = config.copy(revision = 5L)
        val newer = config.cleared().copy(revision = 6L)
        assertTrue(newer.supersedes(older))
        assertFalse("An older set never replaces a newer one", older.supersedes(newer))
        assertFalse("The same revision is the same set: no reply, no loop", older.supersedes(older.withRadius(300.0)))
        assertTrue("A Monitor that never edited takes any edited set", older.supersedes(GeofenceConfig()))
    }
}
