package com.jd.app.monitor

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-DEC24.11-O305: the alarm offers one acknowledgement when going back returns to the Monitor's map. */
class MonitorScreenTrackerTest {

    private val tracker = MonitorScreenTracker()

    @Test
    fun beforeTheMapEverShowedItIsNotBehind() {
        assertFalse(tracker.isMapBehind)
    }

    @Test
    fun anAlarmOpenedOverTheStartedMapGoesBackToIt() {
        tracker.onMapStarted()
        assertTrue(tracker.isMapBehind)
    }

    @Test
    fun anotherAppInFrontIsNotTheMap() {
        tracker.onMapStarted()
        tracker.onMapStopped(screenOn = true)
        assertFalse(tracker.isMapBehind)
    }

    @Test
    fun theScreenGoingOffKeepsTheMapBehind() {
        tracker.onMapStarted()
        tracker.onMapStopped(screenOn = false)
        assertTrue(tracker.isMapBehind)
    }

    @Test
    fun leavingTheMapAfterUnlockingForgetsTheScreenOff() {
        tracker.onMapStarted()
        tracker.onMapStopped(screenOn = false)
        tracker.onMapStarted()
        tracker.onMapStopped(screenOn = true)
        assertFalse(tracker.isMapBehind)
    }
}
