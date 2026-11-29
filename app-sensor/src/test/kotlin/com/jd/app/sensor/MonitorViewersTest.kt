package com.jd.app.sensor

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** SIMP-NOV22.8-S2: the Sensor sends every row only while a Monitor of the room is on screen. */
class MonitorViewersTest {

    @Test
    fun noMonitorInTheRoomIsNeverWatched() {
        val viewers = MonitorViewers(leaseMs = 75_000L)
        viewers.onView("M1", isForeground = true, nowMs = 0L)
        assertFalse(viewers.isWatched(isMonitorInRoom = false, nowMs = 1_000L))
    }

    @Test
    fun aMonitorNotHeardYetCountsAsWatched() {
        // A Monitor before Nov29.33 sends no view; a new one sends it on joining.
        assertTrue(MonitorViewers().isWatched(isMonitorInRoom = true, nowMs = 0L))
    }

    @Test
    fun aMonitorInTheBackgroundIsNotWatched() {
        val viewers = MonitorViewers()
        viewers.onView("M1", isForeground = false, nowMs = 0L)
        assertFalse(viewers.isWatched(true, 1_000L))
    }

    @Test
    fun foregroundLastsTheLeaseAndARefreshRenewsIt() {
        val viewers = MonitorViewers(leaseMs = 75_000L)
        viewers.onView("M1", isForeground = true, nowMs = 0L)
        assertTrue(viewers.isWatched(true, 74_999L))
        assertFalse("A Monitor killed on screen stops counting", viewers.isWatched(true, 75_000L))
        viewers.onView("M1", isForeground = true, nowMs = 80_000L)
        assertTrue(viewers.isWatched(true, 100_000L))
    }

    @Test
    fun backgroundEndsTheForegroundAtOnce() {
        val viewers = MonitorViewers()
        viewers.onView("M1", isForeground = true, nowMs = 0L)
        viewers.onView("M1", isForeground = false, nowMs = 1_000L)
        assertFalse(viewers.isWatched(true, 2_000L))
    }

    @Test
    fun oneMonitorOnScreenOfTwoIsEnough() {
        val viewers = MonitorViewers()
        viewers.onView("M1", isForeground = false, nowMs = 0L)
        viewers.onView("M2", isForeground = true, nowMs = 0L)
        assertTrue(viewers.isWatched(true, 1_000L))
        viewers.onView("M2", isForeground = false, nowMs = 2_000L)
        assertFalse(viewers.isWatched(true, 3_000L))
    }

    @Test
    fun anEmptyRoomForgetsEveryView() {
        val viewers = MonitorViewers()
        viewers.onView("M1", isForeground = false, nowMs = 0L)
        viewers.onRoomEmpty()
        assertTrue("Until the joining Monitor's view arrives", viewers.isWatched(true, 1_000L))
    }
}
