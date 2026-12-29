package com.jd.core.network

import com.jd.core.shared.LevelCondition
import com.jd.core.shared.LevelSince
import com.jd.core.shared.LocationUpdate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** ISSUE-DEC27.12-O349: when each level condition began travels on live rows as `since`, those from the Sensor's start in `sinceStart`. */
@RunWith(RobolectricTestRunner::class)
class LevelSinceWireTest {

    private val since = mapOf(
        LevelCondition.POWER_OFF to LevelSince(500L),
        LevelCondition.NO_GPS_FIX to LevelSince(300L, isFromStart = true)
    )
    private val row = LocationUpdate(deviceId = "T", timestamp = 1_000L, levelSince = since)

    @Test
    fun `the starts travel on live rows`() {
        assertEquals(since, LocationRowWire.decode(LocationRowWire.encode(row, "T", live = true)).levelSince)
    }

    @Test
    fun `left out on backfill and while none holds`() {
        assertFalse(LocationRowWire.encode(row, "T", live = false).has("since"))
        val none = LocationRowWire.encode(row.copy(levelSince = emptyMap()), "T", live = true)
        assertFalse(none.has("since"))
        assertFalse(none.has("sinceStart"))
        assertTrue(LocationRowWire.decode(none).levelSince.isEmpty())
    }

    @Test
    fun `an unknown condition is left out`() {
        val json = LocationRowWire.encode(row, "T", live = true)
        json.getJSONObject("since").put("future", 1L)
        assertEquals(since, LocationRowWire.decode(json).levelSince)
    }
}
