package com.jd.app.sensor

import com.jd.core.shared.SentinelLogic.GeofenceResult
import com.jd.core.shared.SentinelLogic.GeofenceState
import com.jd.core.shared.SentinelLogic.GeofenceTransition
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-DEC2.11-O194: the breach lasts from leaving home until home again. */
class HomeBreachTest {

    private fun zone(state: GeofenceState, transition: GeofenceTransition = GeofenceTransition.NONE) =
        GeofenceResult(transition, state, 100.0)

    @Test
    fun `starts on leaving and ends only home again`() {
        val breach = HomeBreach()
        assertFalse(breach.onZone(zone(GeofenceState.OUTSIDE, GeofenceTransition.EXIT), isAreaSet = true))
        assertTrue(breach.isBreached)
        assertFalse("Still out", breach.onZone(zone(GeofenceState.OUTSIDE), isAreaSet = true))
        assertFalse("A changed area's first fix in the margin", breach.onZone(zone(GeofenceState.UNKNOWN), isAreaSet = true))
        assertTrue(breach.isBreached)
        assertTrue("Home again ends it", breach.onZone(zone(GeofenceState.INSIDE, GeofenceTransition.ENTER), isAreaSet = true))
        assertFalse(breach.isBreached)
        assertFalse("Ends once", breach.onZone(zone(GeofenceState.INSIDE), isAreaSet = true))
    }

    @Test
    fun `a breach restored after a restart goes on until home again`() {
        val breach = HomeBreach()
        breach.restore(true)
        assertFalse("The restart's first fix outside, without a transition", breach.onZone(zone(GeofenceState.OUTSIDE), isAreaSet = true))
        assertTrue(breach.isBreached)
        assertTrue(breach.onZone(zone(GeofenceState.INSIDE), isAreaSet = true))
        assertFalse(breach.isBreached)
    }

    @Test
    fun `being away at the start is no breach, and a removed home area ends one`() {
        val breach = HomeBreach()
        assertFalse(breach.onZone(zone(GeofenceState.OUTSIDE), isAreaSet = true))
        assertFalse(breach.isBreached)
        breach.onZone(zone(GeofenceState.OUTSIDE, GeofenceTransition.EXIT), isAreaSet = true)
        assertTrue(breach.onZone(zone(GeofenceState.UNKNOWN), isAreaSet = false))
        assertFalse(breach.isBreached)
    }
}
