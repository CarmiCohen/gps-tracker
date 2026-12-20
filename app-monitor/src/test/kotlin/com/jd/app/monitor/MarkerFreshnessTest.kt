package com.jd.app.monitor

import com.jd.core.ui.GPS_NO_INFO_AFTER_MS
import com.jd.core.ui.StringsXmlTexts
import org.junit.Assert.assertEquals
import org.junit.Test

/** The map dots turn gray with a "last seen" label once their position is old (ISSUE-DEC13.1-O233), texts from strings.xml (ISSUE-NOV25.22-O152). */
class MarkerFreshnessTest {

    private val now = 1_000_000_000L
    private val texts = StringsXmlTexts(listOf(R.string::class.java), listOf("app-monitor"))

    @Test
    fun sensorDotIsCurrentWhileHeard() {
        assertEquals(MarkerLook(), sensorMarkerLook(lastHeardAtMs = now - 5_000L, nowMs = now, texts))
        assertEquals(MarkerLook(), sensorMarkerLook(lastHeardAtMs = now - TRACKER_PRESENT_MS + 1, nowMs = now, texts))
    }

    @Test
    fun sensorDotGraysWhenTheTrkChipDoes() {
        assertEquals(MarkerLook(isStale = true, label = "Last seen 1 min ago"), sensorMarkerLook(now - TRACKER_PRESENT_MS, now, texts))
    }

    @Test
    fun sensorForcedOffHoursAgoSaysWhenItWasLastSeen() {
        val ageMs = (3 * 60 + 7) * 60_000L + 42_000L
        assertEquals(MarkerLook(isStale = true, label = "Last seen 3 h 07 min ago"), sensorMarkerLook(now - ageMs, now, texts))
    }

    @Test
    fun sensorNeverHeardIsGray() {
        assertEquals(MarkerLook(isStale = true, label = "Not seen yet"), sensorMarkerLook(null, now, texts))
    }

    @Test
    fun monitorDotFollowsTheGpsLedGray() {
        assertEquals(MarkerLook(), monitorMarkerLook(GPS_NO_INFO_AFTER_MS - 1, texts))
        assertEquals(MarkerLook(isStale = true, label = "Last GPS fix 2 min ago"), monitorMarkerLook(GPS_NO_INFO_AFTER_MS, texts))
        assertEquals(MarkerLook(isStale = true, label = "No GPS fix"), monitorMarkerLook(null, texts))
    }

    @Test
    fun agoTextIsInWholeMinutes() {
        assertEquals("1 min", agoText(10_000L, texts))
        assertEquals("59 min", agoText(59 * 60_000L + 59_000L, texts))
        assertEquals("1 h 00 min", agoText(60 * 60_000L, texts))
        assertEquals("2 d 4 h", agoText((2 * 24 + 4) * 3_600_000L + 5 * 60_000L, texts))
        assertEquals("1 min", agoText(-5_000L, texts))
    }
}
