package com.jd.core.network

import com.jd.core.network.SignalingBatchTest.FakeSocket
import com.jd.core.network.SignalingBatchTest.FakeSocketFactory
import com.jd.core.shared.DuplicateSensorNotice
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
import org.junit.Test

/** ISSUE-DEC15.4-O243: the Sensor's join carries its install token; the relay's two-Sensors notice reaches both apps. */
@OptIn(ExperimentalCoroutinesApi::class)
class DuplicateSensorSignalingTest {

    private fun TestScope.client(socket: FakeSocket) =
        SocketioSignalingClient(FakeSocketFactory(socket), StandardTestDispatcher(testScheduler))

    private fun FakeSocket.join() = emittedEvents.single { it.first == "join" }.second as JSONObject

    @Test
    fun sensorJoinCarriesTheInstallToken() = runTest {
        val socket = FakeSocket()
        val client = client(socket)
        try {
            client.connect("http://localhost", "T", "T", installToken = "install-a")
            socket.simulateConnect()
            runCurrent()
            assertEquals("install-a", socket.join().getString("token"))
        } finally {
            client.disconnect()
        }
    }

    @Test
    fun monitorJoinHasNoToken() = runTest {
        val socket = FakeSocket()
        val client = client(socket)
        try {
            client.connect("http://localhost", "V", "T")
            socket.simulateConnect()
            runCurrent()
            assertFalse(socket.join().has("token"))
        } finally {
            client.disconnect()
        }
    }

    @Test
    fun relayNoticeIsReadAndAMalformedOneDropped() = runTest {
        val socket = FakeSocket()
        val client = client(socket)
        val received = mutableListOf<DuplicateSensorNotice>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { client.duplicateSensorFlow.collect { received.add(it) } }
        try {
            client.connect("http://localhost", "V", "T")
            socket.simulateConnect()
            runCurrent()
            fun relay(payload: JSONObject) = socket.listeners["settings_relay"]!!.forEach { it.call(payload) }
            relay(JSONObject().put("type", "duplicate_sensor").put("id", "T").put("phones", 2).put("ts", 1L))
            relay(JSONObject().put("type", "duplicate_sensor").put("id", "T").put("phones", 1)) // Not a duplicate.
            relay(JSONObject().put("type", "duplicate_sensor").put("phones", 3)) // No ID.
            runCurrent()
            assertEquals(listOf(DuplicateSensorNotice("T", 2)), received)
        } finally {
            client.disconnect()
        }
    }
}
