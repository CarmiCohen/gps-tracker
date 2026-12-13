package com.jd.app.monitor

import com.jd.core.ui.GPS_NO_INFO_AFTER_MS
import org.junit.Assert.assertEquals
import org.junit.Test

/** The map dots turn gray with a "last seen" label once their position is old (ISSUE-DEC13.1-O233). */
class MarkerFreshnessTest {

    private val now = 1_000_000_000L

    @Test
    fun sensorDotIsCurrentWhileHeard() {
        assertEquals(MarkerLook(), sensorMarkerLook(lastHeardAtMs = now - 5_000L, nowMs = now))
        assertEquals(MarkerLook(), sensorMarkerLook(lastHeardAtMs = now - TRACKER_PRESENT_MS + 1, nowMs = now))
    }

    @Test
    fun sensorDotGraysWhenTheTrkChipDoes() {
        assertEquals(MarkerLook(isStale = true, label = "Last seen 1 min ago"), sensorMarkerLook(now - TRACKER_PRESENT_MS, now))
    }

    @Test
    fun sensorForcedOffHoursAgoSaysWhenItWasLastSeen() {
        val ageMs = (3 * 60 + 7) * 60_000L + 42_000L
        assertEquals(MarkerLook(isStale = true, label = "Last seen 3 h 07 min ago"), sensorMarkerLook(now - ageMs, now))
    }

    @Test
    fun sensorNeverHeardIsGray() {
        assertEquals(MarkerLook(isStale = true, label = "Not seen yet"), sensorMarkerLook(null, now))
    }

    @Test
    fun monitorDotFollowsTheGpsLedGray() {
        assertEquals(MarkerLook(), monitorMarkerLook(GPS_NO_INFO_AFTER_MS - 1))
        assertEquals(MarkerLook(isStale = true, label = "Last GPS fix 2 min ago"), monitorMarkerLook(GPS_NO_INFO_AFTER_MS))
        assertEquals(MarkerLook(isStale = true, label = "No GPS fix"), monitorMarkerLook(null))
    }

    @Test
    fun agoTextIsInWholeMinutes() {
        assertEquals("1 min", agoText(10_000L))
        assertEquals("59 min", agoText(59 * 60_000L + 59_000L))
        assertEquals("1 h 00 min", agoText(60 * 60_000L))
        assertEquals("2 d 4 h", agoText((2 * 24 + 4) * 3_600_000L + 5 * 60_000L))
        assertEquals("1 min", agoText(-5_000L))
    }
}
