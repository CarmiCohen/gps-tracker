package com.jd.app.sensor

import com.jd.core.shared.RestMark
import com.jd.core.shared.SentinelLogic.GeofenceResult
import com.jd.core.shared.SentinelLogic.GeofenceState
import com.jd.core.shared.SentinelLogic.GeofenceTransition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-DEC25.6-O317: no home-area exit while the phone has been felt at rest since its last fix inside. */
class HomeExitAtRestTest {

    private val inside = GeofenceResult(GeofenceTransition.NONE, GeofenceState.INSIDE, 10.0)
    private val exit = GeofenceResult(GeofenceTransition.EXIT, GeofenceState.OUTSIDE, 120.0)

    @Test
    fun anExitWithNoMotionSinceTheLastInsideFixIsHeldBack() {
        val watch = HomeExitAtRest()
        watch.judge(inside, RestMark(samples = 100, motions = 3))

        val first = watch.judge(exit, RestMark(samples = 150, motions = 3))
        assertEquals(GeofenceTransition.NONE, first.zone.transition)
        assertEquals("Still inside, so a later outside fix can exit", GeofenceState.INSIDE, first.zone.currentState)
        assertEquals("The distance stays measured", 120.0, first.zone.distanceToCenter, 0.0)
        assertTrue(first.isHoldStart)

        val second = watch.judge(exit, RestMark(samples = 200, motions = 3))
        assertEquals(GeofenceTransition.NONE, second.zone.transition)
        assertFalse("One event per hold", second.isHoldStart)
    }

    @Test
    fun aMotionLetsTheNextOutsideFixExit() {
        val watch = HomeExitAtRest()
        watch.judge(inside, RestMark(samples = 100, motions = 3))
        watch.judge(exit, RestMark(samples = 150, motions = 3))

        val moved = watch.judge(exit, RestMark(samples = 200, motions = 4))
        assertEquals(exit, moved.zone)
        assertFalse(moved.isHoldStart)
    }

    @Test
    fun anExitAfterAMotionPassesAtOnce() {
        val watch = HomeExitAtRest()
        watch.judge(inside, RestMark(samples = 100, motions = 3))
        assertEquals(exit, watch.judge(exit, RestMark(samples = 150, motions = 9)).zone)
    }

    @Test
    fun withoutSamplesNothingIsHeld() {
        val watch = HomeExitAtRest()
        watch.judge(inside, RestMark(samples = 100, motions = 3))
        assertEquals("The accelerometer stopped: no evidence of rest", exit, watch.judge(exit, RestMark(samples = 100, motions = 3)).zone)
    }

    @Test
    fun withoutAnInsideFixNothingIsHeld() {
        assertEquals(exit, HomeExitAtRest().judge(exit, RestMark(samples = 100, motions = 3)).zone)
    }

    @Test
    fun theRestCountsFromTheLatestInsideFix() {
        val watch = HomeExitAtRest()
        watch.judge(inside, RestMark(samples = 100, motions = 3))
        watch.judge(inside, RestMark(samples = 150, motions = 5)) // Moved, then lay still inside again.
        assertEquals(GeofenceTransition.NONE, watch.judge(exit, RestMark(samples = 200, motions = 5)).zone.transition)
    }
}
