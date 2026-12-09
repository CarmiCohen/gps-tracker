package com.jd.core.network

import com.jd.core.shared.EventEntry
import com.jd.core.shared.EventLevel
import com.jd.core.shared.EventSource
import com.jd.core.shared.GeofenceConfig
import com.jd.core.shared.GraphRequest
import com.jd.core.shared.HomePoint
import com.jd.core.shared.SensorBehaviour
import com.jd.core.shared.SensorEventBatch
import com.jd.core.shared.SensorGraphBatch
import com.jd.core.shared.SensorInfo
import com.jd.core.shared.SensorSetupReport
import com.jd.core.shared.PlacementExamples
import com.jd.core.shared.SitExample
import com.jd.core.shared.SitExampleBook
import com.jd.core.shared.SitExampleReport
import com.jd.core.shared.SitFeatures
import com.jd.core.shared.SitLabel
import com.jd.core.shared.SitLearnRequest
import com.jd.core.shared.SitVerdict
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Chapter 236 (SIMP-NOV15.3-S1): one decoder reads every message of the relay's settings_update / settings_relay
 * event once, by its type, into one sealed [SettingsMessage].
 */
class SettingsWireTest {

    /** The payload as the relay forwards it: JSON text read back, not the sender's own object. */
    private fun relayed(payload: JSONObject): JSONObject = JSONObject(payload.toString())

    @Test
    fun `every settings type reads as its own message`() {
        val config = GeofenceConfig(listOf(HomePoint(32.1, 34.8)), radiusMeters = 40.0, revision = 3L)
        assertEquals(SettingsMessage.Geofence(config), SettingsWire.decode(relayed(GeofenceWire.encode("T", config))))

        val behaviour = SensorBehaviour(tiltAlert = false, revision = 5L)
        assertEquals(SettingsMessage.Behaviour(behaviour), SettingsWire.decode(relayed(SensorBehaviourWire.encode("T", behaviour))))

        val report = SensorSetupReport(trackerId = "T", behaviourRevision = 5L, sentAtMs = 9_000L)
        assertEquals(SettingsMessage.Setup(report), SettingsWire.decode(relayed(SensorSetupWire.encode("T", report))))

        val event = EventEntry("S1", 1_800_000_000_000L, EventSource.SENSOR, EventLevel.ALARM, "Tilt alert", trackerId = "T")
        assertEquals(
            SettingsMessage.Events(SensorEventBatch("T", listOf(event), completeAfterMs = 7L)),
            SettingsWire.decode(relayed(SensorEventsWire.encode("T", listOf(event.copy(trackerId = "")), 7L)))
        )
        assertEquals(SettingsMessage.EventsRequest(7L), SettingsWire.decode(relayed(EventsRequestWire.encode("T", 7L))))

        val info = SensorInfo(capturedAtMs = 1_000L, sensorId = "T", version = "Nov22.3")
        assertEquals(SettingsMessage.Info(info), SettingsWire.decode(relayed(SensorInfoWire.encode("T", info))))
        assertEquals(SettingsMessage.InfoRequest(false), SettingsWire.decode(relayed(InfoRequestWire.encode("T", withSatellites = false))))
        assertEquals(SettingsMessage.InfoRequest(true), SettingsWire.decode(relayed(InfoRequestWire.encode("T", withSatellites = true))))

        assertEquals(
            SettingsMessage.GraphRequest(GraphRequest(7L, compressed = true)),
            SettingsWire.decode(relayed(GraphRequestWire.encode("T", 7L)))
        )
        assertEquals(
            SettingsMessage.GraphSamples(SensorGraphBatch("T", emptyList())),
            SettingsWire.decode(relayed(GraphSamplesWire.encode("T", emptyList())))
        )

        // ISSUE-NOV26.0-O163 part 2.
        val learn = SitLearnRequest(placementId = 7L, label = SitLabel.STAND_UP, keepIds = listOf(1L, 7L))
        assertEquals(SettingsMessage.SitLearn(learn), SettingsWire.decode(relayed(SitLearnWire.encode("T", learn))))
        val example = SitExample(SitLabel.SIT, 1_000L, SitFeatures(joltG = 0.45, firstMoveMs2 = -0.15, tiltDeg = 0.8, settleMs = 600L), SitVerdict.SIT)
        val examples = SitExampleReport("SM-A155F", hasBarometer = false, book = SitExampleBook(listOf(PlacementExamples(7L, "SM-A155F", false, listOf(example)))))
        assertEquals(SettingsMessage.SitExamples("T", examples), SettingsWire.decode(relayed(SitExamplesWire.encode("T", examples))))

        // ISSUE-DEC1.6-O188: the teach page's tap and its open and closed words.
        val tap = com.jd.core.shared.SeatTeachRequest.tap(7L, com.jd.core.shared.MotionLabel.SIT, tapMs = 1_000L, sentMs = 1_400L)
        assertEquals(SettingsMessage.SeatTeach(tap), SettingsWire.decode(relayed(SeatTeachWire.encode("T", tap))))
        val closed = com.jd.core.shared.SeatTeachRequest(7L, teaching = false)
        assertEquals(SettingsMessage.SeatTeach(closed), SettingsWire.decode(relayed(SeatTeachWire.encode("T", closed))))
        // The teach page's retrain and undo.
        for (name in listOf(com.jd.core.shared.SeatRetraining.RETRAIN, com.jd.core.shared.SeatRetraining.UNDO)) {
            val command = com.jd.core.shared.SeatTeachRequest.command(7L, name)
            assertEquals(SettingsMessage.SeatTeach(command), SettingsWire.decode(relayed(SeatTeachWire.encode("T", command))))
        }
        // Dec9.3: a verdict on a span event and a removed example.
        val verdict = com.jd.core.shared.SeatVerdictRequest.judge("S1", com.jd.core.shared.MotionLabel.KNOCK)
        assertEquals(SettingsMessage.SeatVerdict(verdict), SettingsWire.decode(relayed(SeatVerdictWire.encode("T", verdict))))
        val removal = com.jd.core.shared.SeatVerdictRequest.remove("A1")
        assertEquals(SettingsMessage.SeatVerdict(removal), SettingsWire.decode(relayed(SeatVerdictWire.encode("T", removal))))
    }

    @Test
    fun `a verdict names its Monitor and is no teach tap`() {
        val payload = SettingsWire.fromMonitor(SeatVerdictWire.encode("T", com.jd.core.shared.SeatVerdictRequest.judge("S1", com.jd.core.shared.MotionLabel.SIT)), "M1")
        val message = SettingsWire.decode(payload)
        assertEquals("M1", SettingsWire.monitorIdOf(payload, message))
        // A Sensor before Dec9.3 knows no seat_verdict type, so it ignores the verdict rather than read a tap or hold its alerts.
        assertNull(SeatTeachWire.decode(payload))
    }

    @Test
    fun `a retrain read by a Sensor before Dec9_2 is only the open page's word`() {
        // Dec9.1's request had no command field; its reader skips unknown fields.
        val text = SeatTeachWire.encode("T", com.jd.core.shared.SeatTeachRequest.command(7L, com.jd.core.shared.SeatRetraining.RETRAIN)).getString("req")
        val dec91 = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString<Dec91TeachRequest>(text)
        assertEquals(Dec91TeachRequest(7L, null, 0L, 0L, true), dec91)
    }

    @kotlinx.serialization.Serializable
    private data class Dec91TeachRequest(val placementId: Long, val label: String? = null, val tapMs: Long = 0L, val sentMs: Long = 0L, val teaching: Boolean = true)

    @Test
    fun `a teach tap names its Monitor and a newer Monitor's label still reads`() {
        val payload = SettingsWire.fromMonitor(SeatTeachWire.encode("T", com.jd.core.shared.SeatTeachRequest(7L, label = "WAVE")), "M1")
        val message = SettingsWire.decode(payload)
        assertEquals("M1", SettingsWire.monitorIdOf(payload, message))
        // The message is read; only its label is unknown, so the Sensor skips the tap but still holds its alerts.
        assertNull((message as SettingsMessage.SeatTeach).request.motionLabel())
    }

    @Test
    fun `an unknown, missing or malformed type reads as nothing`() {
        assertNull("A newer peer's type is ignored", SettingsWire.decode(JSONObject().put("id", "T").put("type", "siren")))
        assertNull(SettingsWire.decode(JSONObject().put("id", "T")))
        assertNull("A malformed geofence", SettingsWire.decode(JSONObject().put("type", GeofenceWire.TYPE).put("rev", 1L)))
        assertNull("A malformed Info", SettingsWire.decode(JSONObject().put("type", SensorInfoWire.TYPE).put("info", "not json")))
        assertNull("A malformed learn request", SettingsWire.decode(JSONObject().put("type", SitLearnWire.TYPE).put("req", "{}")))
        assertNull("Examples without the Sensor's ID", SettingsWire.decode(JSONObject().put("type", SitExamplesWire.TYPE).put("report", "{}")))
        assertNull("A malformed teach request", SettingsWire.decode(JSONObject().put("type", SeatTeachWire.TYPE).put("req", "{}")))
        assertNull("A verdict without its event", SettingsWire.decode(JSONObject().put("type", SeatVerdictWire.TYPE).put("req", "{}")))
    }

    @Test
    fun `the type names are distinct`() {
        val types = listOf(
            GeofenceWire.TYPE, SensorBehaviourWire.TYPE, SensorSetupWire.TYPE, SensorEventsWire.TYPE, EventsRequestWire.TYPE,
            SensorInfoWire.TYPE, InfoRequestWire.TYPE, GraphRequestWire.TYPE, GraphSamplesWire.TYPE,
            SitLearnWire.TYPE, SitExamplesWire.TYPE, SeatTeachWire.TYPE, SeatVerdictWire.TYPE, MonitorViewWire.TYPE, RelayTrafficWire.TYPE
        )
        assertEquals(types.size, types.toSet().size)
    }
}
