package com.jd.core.network

import com.jd.core.shared.DEFAULT_SEAT_PLACEMENT
import com.jd.core.shared.SeatPlacement
import com.jd.core.shared.SeatType
import com.jd.core.shared.SensorBehaviour
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Chapter 188 (ISSUE-NOV10.8-O83): the Sensor's detection settings travel from the Monitor inside the relay's existing
 * settings_update / settings_relay event, next to the geofence, so the relay needs no change.
 */
@RunWith(RobolectricTestRunner::class)
class SensorBehaviourWireTest {

    private val behaviour = SensorBehaviour(
        tiltAlert = false,
        vibrationAlert = true,
        noiseAlert = false,
        liftAlert = true,
        tiltSensitivity = 0.3f,
        vibrationSensitivity = 0.9f,
        noiseSensitivity = 0.7f,
        lightAlert = false,
        lightSensitivity = 0.8f,
        sitAlert = false,
        placement = SeatPlacement(id = 3L, name = "Driver", type = SeatType.CAR_SEAT),
        revision = 1_794_000_000_000L
    )

    @Test
    fun `the settings survive the round trip`() {
        val wire = SensorBehaviourWire.encode("TRK-1", behaviour)
        assertEquals("The relay routes by id to the tracker's room", "TRK-1", wire.getString("id"))
        assertEquals("sensor_behaviour", wire.getString("type"))
        assertEquals(behaviour, SensorBehaviourWire.decode(JSONObject(wire.toString())))
    }

    @Test
    fun `the two settings types do not read each other`() {
        val behaviourWire = JSONObject(SensorBehaviourWire.encode("TRK-1", behaviour).toString())
        assertNull("A Sensor before Nov15.2 ignores the new type", GeofenceWire.decode(behaviourWire))
        val geofenceWire = JSONObject(GeofenceWire.encode("TRK-1", com.jd.core.shared.GeofenceConfig()).toString())
        assertNull(SensorBehaviourWire.decode(geofenceWire))
    }

    @Test
    fun `a Monitor before Nov22 4 sends no light setting, and the Sensor keeps light detection on at the default`() {
        val wire = JSONObject(SensorBehaviourWire.encode("TRK-1", behaviour).toString())
        wire.remove("light")
        wire.remove("lightSens")
        val read = SensorBehaviourWire.decode(wire)
        assertEquals(behaviour.copy(lightAlert = true, lightSensitivity = com.jd.core.shared.DEFAULT_LIGHT_SENSITIVITY), read)
    }

    @Test
    fun `a Monitor before Nov25 23 sends no sit setting, and the Sensor keeps sit detection on`() {
        val wire = JSONObject(SensorBehaviourWire.encode("TRK-1", behaviour).toString())
        wire.remove("sit")
        assertEquals(behaviour.copy(sitAlert = true), SensorBehaviourWire.decode(wire))
    }

    /** ISSUE-NOV26.0-O163: the active seat placement travels with the settings; an old Monitor's or an unknown type reads as the default chair. */
    @Test
    fun `a Monitor before Nov26 4 sends no placement, and the Sensor uses the default chair`() {
        val wire = JSONObject(SensorBehaviourWire.encode("TRK-1", behaviour).toString())
        assertEquals("CAR_SEAT", wire.getString("placeType"))
        val unknownType = JSONObject(wire.toString()).put("placeType", "BICYCLE")
        assertEquals(behaviour.copy(placement = DEFAULT_SEAT_PLACEMENT), SensorBehaviourWire.decode(unknownType))
        listOf("placeId", "placeName", "placeType").forEach { wire.remove(it) }
        assertEquals(behaviour.copy(placement = DEFAULT_SEAT_PLACEMENT), SensorBehaviourWire.decode(wire))
    }

    @Test
    fun `malformed payloads are ignored`() {
        assertNull(SensorBehaviourWire.decode(JSONObject().put("id", "TRK-1")))
        assertNull(SensorBehaviourWire.decode(JSONObject().put("type", "sensor_behaviour").put("rev", 1L)))
    }
}
