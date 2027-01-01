package com.jd.core.network

import com.jd.core.shared.RelayTrafficReport
import com.jd.core.shared.SensorBehaviour
import com.jd.core.shared.TrafficPlan
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** ISSUE-NOV27.1-O166: the relay's traffic report and the Monitor's plan on the wire. */
@RunWith(RobolectricTestRunner::class)
class RelayTrafficWireTest {

    @Test
    fun `the relay's report is read as the relay sends it`() {
        val sent = JSONObject("""{"id":"T","type":"relay_traffic","start":1764000000000,"in":1200,"out":3400,"kinds":{"location_batch":1000,"location_relay":3000}}""")
        val message = SettingsWire.decode(sent)
        assertEquals(
            SettingsMessage.RelayTraffic(RelayTrafficReport(1_764_000_000_000L, 1200L, 3400L, mapOf("location_batch" to 1000L, "location_relay" to 3000L))),
            message
        )
    }

    @Test
    fun `a report without kinds is read, a malformed one is not`() {
        val bare = SettingsWire.decode(JSONObject("""{"type":"relay_traffic","start":1,"in":2,"out":3}"""))
        assertEquals(SettingsMessage.RelayTraffic(RelayTrafficReport(1L, 2L, 3L)), bare)
        assertNull(SettingsWire.decode(JSONObject("""{"type":"relay_traffic","start":1}""")))
    }

    // ISSUE-JAN1.7-O387: the start time every join gets.
    @Test
    fun `the relay's start is read as the relay sends it, one without a start is not`() {
        val sent = JSONObject("""{"type":"relay_start","id":"T","start":1767247000000}""")
        assertEquals(SettingsMessage.RelayStart(1_767_247_000_000L), SettingsWire.decode(sent))
        assertNull(SettingsWire.decode(JSONObject("""{"type":"relay_start","id":"T"}""")))
    }

    @Test
    fun `the plan travels with the detection settings, and an older Monitor's settings give the default`() {
        val behaviour = SensorBehaviour(revision = 5L, trafficPlan = TrafficPlan(limitMb = 2048, resetDay = 15, warnPercent = 60, alarmPercent = 85))
        val wire = SensorBehaviourWire.encode("T", behaviour)
        assertEquals(behaviour, SensorBehaviourWire.decode(JSONObject(wire.toString())))
        listOf("trafLimitMb", "trafResetDay", "trafWarn", "trafAlarm").forEach(wire::remove)
        assertEquals(TrafficPlan(), SensorBehaviourWire.decode(wire)!!.trafficPlan)
    }
}
