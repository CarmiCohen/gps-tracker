package com.jd.core.network

import com.jd.core.shared.LocationUpdate
import com.jd.core.shared.SensorBehaviour
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * ISSUE-NOV25.9-O140: the Monitor's `Use microphone` reaches the Sensor as `mic`, and the alerts the Sensor's cool-down
 * held back reach the Monitor on live rows as `held`; both are absent from older apps and read as before.
 */
@RunWith(RobolectricTestRunner::class)
class TamperWireTest {

    @Test
    fun `use microphone survives the round trip and defaults to used`() {
        val off = SensorBehaviour(useMicrophone = false)
        assertEquals(off, SensorBehaviourWire.decode(JSONObject(SensorBehaviourWire.encode("T", off).toString())))
        val old = SensorBehaviourWire.encode("T", SensorBehaviour()).apply { remove("mic") }
        assertTrue(SensorBehaviourWire.decode(old)!!.useMicrophone)
    }

    @Test
    fun `held-back alerts travel on live rows only`() {
        val row = LocationUpdate(deviceId = "T", timestamp = 1L, heldBackAlerts = 2)
        assertEquals(2, LocationRowWire.decode(LocationRowWire.encode(row, "T", live = true)).heldBackAlerts)
        val backfill = LocationRowWire.encode(row, "T", live = false)
        assertFalse(backfill.has("held"))
        assertEquals(0, LocationRowWire.decode(backfill).heldBackAlerts)
        assertFalse("None held: left out", LocationRowWire.encode(row.copy(heldBackAlerts = 0), "T", live = true).has("held"))
    }
}
