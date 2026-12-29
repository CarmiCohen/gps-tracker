package com.jd.core.network

import com.jd.core.network.SignalingBatchTest.FakeSocket
import com.jd.core.network.SignalingBatchTest.FakeSocketFactory
import com.jd.core.shared.EventEntry
import com.jd.core.shared.EventLevel
import com.jd.core.shared.EventSource
import com.jd.core.shared.SensorEventBatch
import com.jd.core.shared.SensorSetupReport
import com.jd.core.shared.UserTextKey
import com.jd.core.shared.userText
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Chapter 190 (ISSUE-NOV10.8-O84 Nov15.4): the Sensor's newest events travel to the Monitor inside the relay's existing
 * settings_update / settings_relay event, so the relay needs no change.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SensorEventsWireTest {

    private val events = listOf(
        EventEntry("S1", 1_800_000_000_000L, EventSource.SENSOR, EventLevel.ALARM, "Tilt alert: 40 degrees", kind = "TILT_ALERT"),
        EventEntry("S2", 1_800_000_001_000L, EventSource.SENSOR, EventLevel.INFO, "Relay connected")
    )

    /** As the Monitor keeps them: marked with the Sensor they came from (ISSUE-NOV15.6-O100 part 7, Nov17.2). */
    private val received = events.map { it.copy(trackerId = "T") }

    private fun TestScope.client(socket: FakeSocket) =
        SocketioSignalingClient(FakeSocketFactory(socket), StandardTestDispatcher(testScheduler))

    @Test
    fun `the events survive the round trip under the Sensor's ID`() {
        val wire = SensorEventsWire.encode("T", events)
        assertEquals("The relay routes by id to the Sensor's own room", "T", wire.getString("id"))
        assertEquals("sensor_events", wire.getString("type"))
        assertEquals(SensorEventBatch("T", received), SensorEventsWire.decode(JSONObject(wire.toString())))
    }

    @Test
    fun `the time the events are complete after, and the request for missed events, survive the round trip (O98 part 4)`() {
        val wire = JSONObject(SensorEventsWire.encode("T", events, completeAfterMs = 1_799_999_999_000L).toString())
        assertEquals(SensorEventBatch("T", received, 1_799_999_999_000L), SensorEventsWire.decode(wire))
        assertEquals("0 means complete from the start", 0L, SensorEventsWire.decode(JSONObject(SensorEventsWire.encode("T", events, 0L).toString()))?.completeAfterMs)

        val request = JSONObject(EventsRequestWire.encode("T", 1_800_000_000_000L).toString())
        assertEquals("T", request.getString("id"))
        assertEquals(1_800_000_000_000L, EventsRequestWire.decode(request))
        assertNull("A request is not events", SensorEventsWire.decode(request))
        assertNull("Events are not a request", EventsRequestWire.decode(wire))
        assertNull(GraphRequestWire.decode(request))
    }

    @Test
    fun `other settings types are not read as events, nor events as a setup report`() {
        val eventsWire = JSONObject(SensorEventsWire.encode("T", events).toString())
        assertNull(SensorSetupWire.decode(eventsWire))
        assertNull(GeofenceWire.decode(eventsWire))
        assertNull(SensorBehaviourWire.decode(eventsWire))
        assertNull(SensorEventsWire.decode(JSONObject(SensorSetupWire.encode("T", SensorSetupReport()).toString())))
    }

    /** Chapter 251 (ISSUE-NOV23.4-O139). */
    @Test
    fun `an alarm's kind travels as k, an event without one sends none`() {
        val wire = JSONObject(SensorEventsWire.encode("T", events).toString())
        val sent = wire.getJSONArray("events")
        assertEquals("TILT_ALERT", sent.getJSONObject(0).getString("k"))
        assertEquals(false, sent.getJSONObject(1).has("k"))
        assertEquals(listOf("TILT_ALERT", null), SensorEventsWire.decode(wire)!!.events.map { it.kind })
    }

    /** ISSUE-NOV25.22-O152: the Monitor shows a Sensor event in its own language. */
    @Test
    fun `an event's text by key travels as x, one that does not parse is left out`() {
        val text = userText(UserTextKey.IMPORT_FAILED, userText(UserTextKey.FILE_NOT_THIS_FORMAT, "GPS Sensor settings"))
        val withText = events + EventEntry("S3", 1_800_000_002_000L, EventSource.SENSOR, EventLevel.WARNING, text.english()!!, text = text)
        val wire = JSONObject(SensorEventsWire.encode("T", withText).toString())
        assertFalse(wire.getJSONArray("events").getJSONObject(0).has("x"))
        assertEquals(listOf(null, null, text), SensorEventsWire.decode(wire)!!.events.map { it.text })

        wire.getJSONArray("events").getJSONObject(2).put("x", JSONObject().put("args", "not a list"))
        val decoded = SensorEventsWire.decode(wire)!!.events.last()
        assertNull(decoded.text)
        assertEquals("The English message still shows", "Import failed: Not a GPS Sensor settings file", decoded.message)
    }

    /** ISSUE-DEC9.6-O219: the catch-up counts events in the order recorded. */
    @Test
    fun `a back-dated event's recording time travels as r, others send none`() {
        val backDated = events + EventEntry("S3", 1_800_000_000_500L, EventSource.SENSOR, EventLevel.INFO, "Seat decoder: sit", recordedMs = 1_800_000_030_000L)
        val wire = JSONObject(SensorEventsWire.encode("T", backDated).toString())
        assertFalse(wire.getJSONArray("events").getJSONObject(0).has("r"))
        assertEquals(listOf(null, null, 1_800_000_030_000L), SensorEventsWire.decode(wire)!!.events.map { it.recordedMs })
    }

    @Test
    fun `a level from a newer Sensor is shown as INFO and a malformed payload is ignored`() {
        val newer = JSONObject(SensorEventsWire.encode("T", events.take(1)).toString())
        newer.getJSONArray("events").getJSONObject(0).put("l", "SOMETHING_NEW")
        assertEquals(EventLevel.INFO, SensorEventsWire.decode(newer)!!.events.single().level)
        assertNull(SensorEventsWire.decode(JSONObject().put("type", "sensor_events").put("id", "T")))
    }

    @Test
    fun `the Sensor sends only while connected and the Monitor receives each batch`() = runTest {
        val sensorSocket = FakeSocket()
        val sensor = client(sensorSocket)
        val monitorSocket = FakeSocket()
        val monitor = client(monitorSocket)
        val batches = mutableListOf<SensorEventBatch>()
        val collecting = launch(UnconfinedTestDispatcher(testScheduler)) { monitor.sensorEventsFlow.collect { batches.add(it) } }
        try {
            assertFalse("Nothing can be sent before connecting", sensor.sendSensorEvents(events))
            sensor.connect("http://localhost", "T", "T")
            sensorSocket.simulateConnect()
            runCurrent()
            assertTrue(sensor.sendSensorEvents(events))
            val sent = sensorSocket.emittedEvents.single { it.first == "settings_update" }.second as JSONObject

            monitor.connect("http://localhost", "V", "T")
            monitorSocket.simulateConnect()
            runCurrent()
            monitorSocket.listeners["settings_relay"]!!.forEach { it.call(JSONObject(sent.toString())) }
            assertEquals(listOf(SensorEventBatch("T", received)), batches)
        } finally {
            collecting.cancel()
            sensor.disconnect()
            monitor.disconnect()
        }
    }
}
