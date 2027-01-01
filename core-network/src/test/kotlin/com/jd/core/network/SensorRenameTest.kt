package com.jd.core.network

import com.jd.core.network.SignalingBatchTest.FakeSocket
import com.jd.core.shared.ForensicIdentity
import com.jd.core.shared.SensorRename
import io.socket.client.IO
import io.socket.client.Socket
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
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

/** ISSUE-JAN1.2-O386: a Sensor's own rename reaches its old room's Monitors as a rename, not as a silence. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SensorRenameTest {

    private class SequenceFactory(vararg sockets: FakeSocket) : SocketFactory {
        private val next = ArrayDeque(sockets.toList())
        override fun createSocket(url: String, options: IO.Options): Socket = next.removeFirst()
    }

    @Test
    fun `a rename is a change between two chosen IDs only`() {
        assertEquals(SensorRename("X", "XS"), SensorRename.between("X", "XS"))
        assertNull("The first join", SensorRename.between(null, "XS"))
        assertNull("The ID before the user chose one", SensorRename.between(ForensicIdentity.PENDING_ID, "XS"))
        assertNull("Unchanged", SensorRename.between("XS", "XS"))
        assertNull("Blank", SensorRename.between("X", " "))
        assertTrue(SensorRename("X", "XS").concerns("X"))
        assertFalse(SensorRename("X", "XS").concerns("XS"))
        assertFalse(SensorRename("X", "XS").concerns(null))
    }

    @Test
    fun `a silence of the new ID from before the rename is stale, a later one is not`() {
        val rename = SensorRename("AS2", "AS", atMs = 10_000L)
        assertTrue("The relay's silence from the minute the ID was away", rename.outdatesSilence("AS", 9_000L))
        assertTrue("No row known", rename.outdatesSilence("AS", 0L))
        assertFalse("Silent after the rename", rename.outdatesSilence("AS", 10_001L))
        assertFalse("Another Sensor", rename.outdatesSilence("XS", 9_000L))
    }

    @Test
    fun `the rename travels in the old room as a settings message`() {
        val wire = SensorRenameWire.encode(SensorRename("S-S21", "SS", atMs = 1_767_280_651_000L))
        assertEquals("S-S21", wire.getString("id")) // The relay forwards a settings message to the room of its id.
        assertEquals(
            SettingsMessage.Renamed(SensorRename("S-S21", "SS", atMs = 1_767_280_651_000L)),
            SettingsWire.decode(JSONObject(wire.toString()))
        )
        assertNull(SettingsWire.decode(JSONObject("""{"id":"X","type":"sensor_renamed"}""")))
    }

    @Test
    fun `the Sensor tells its old room before it joins under the new ID`() = runTest {
        val old = FakeSocket()
        val new = FakeSocket()
        val client = SocketioSignalingClient(SequenceFactory(old, new), StandardTestDispatcher(testScheduler))
        try {
            client.connect("http://localhost", "X", "X")
            old.simulateConnect()
            runCurrent()

            assertFalse("Not as another ID", client.sendSensorRename(SensorRename("Y", "XS")))
            assertTrue(client.sendSensorRename(SensorRename("X", "XS")))
            client.connect("http://localhost", "XS", "XS")

            val told = old.emittedEvents.last { it.first == "settings_update" }.second as JSONObject
            assertEquals("sensor_renamed", told.getString("type"))
            assertEquals("X", told.getString("id"))
            assertEquals("XS", told.getString("to"))
            assertFalse("Once replaced, the old session sends nothing more", client.sendSensorRename(SensorRename("X", "XS")))
        } finally {
            client.disconnect()
        }
    }

    @Test
    fun `a Monitor in the old room hears the rename, the Sensor's own echo is none`() = runTest {
        val monitorSocket = FakeSocket()
        val sensorSocket = FakeSocket()
        val monitor = SocketioSignalingClient(SequenceFactory(monitorSocket), StandardTestDispatcher(testScheduler))
        val sensor = SocketioSignalingClient(SequenceFactory(sensorSocket), StandardTestDispatcher(testScheduler))
        val heardByMonitor = mutableListOf<SensorRename>()
        val heardBySensor = mutableListOf<SensorRename>()
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) { monitor.sensorRenameFlow.collect { heardByMonitor += it } }
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) { sensor.sensorRenameFlow.collect { heardBySensor += it } }
        try {
            monitor.connect("http://localhost", "AM", "X")
            monitorSocket.simulateConnect()
            sensor.connect("http://localhost", "X", "X")
            sensorSocket.simulateConnect()
            runCurrent()

            val relayed = SensorRenameWire.encode(SensorRename("X", "XS"))
            monitorSocket.listeners["settings_relay"]!!.forEach { it.call(relayed) }
            sensorSocket.listeners["settings_relay"]!!.forEach { it.call(relayed) }
            runCurrent()

            assertEquals(listOf(SensorRename("X", "XS")), heardByMonitor)
            assertTrue(heardBySensor.isEmpty())
        } finally {
            monitor.disconnect()
            sensor.disconnect()
        }
    }
}
