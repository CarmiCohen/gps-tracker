package com.jd.core.network

import com.jd.core.network.SignalingBatchTest.FakeSocket
import com.jd.core.network.SignalingBatchTest.FakeSocketFactory
import com.jd.core.shared.DuplicateSensorNotice
import com.jd.core.shared.SilenceCause
import io.socket.client.IO
import io.socket.client.Socket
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
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** ISSUE-DEC15.4-O243: the Sensor's join carries its install token; the relay's two-Sensors notice reaches both apps. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class DuplicateSensorSignalingTest {

    private fun TestScope.client(socket: FakeSocket) =
        SocketioSignalingClient(FakeSocketFactory(socket), StandardTestDispatcher(testScheduler))

    private fun FakeSocket.join() = emittedEvents.single { it.first == "join" }.second as JSONObject

    /** A new socket per connection, as the real factory gives. */
    private class NewSocketEachTime : SocketFactory {
        val made = mutableListOf<FakeSocket>()
        override fun createSocket(url: String, options: IO.Options): Socket = FakeSocket().also { made.add(it) }
    }

    @Test
    fun aStoppedSensorLeavesTheRelayAfterItsLastWord() = runTest {
        val socket = FakeSocket()
        val client = client(socket)
        client.connect("http://localhost", "T", "T", installToken = "install-a")
        socket.simulateConnect()
        runCurrent()
        client.sendLastWord(SilenceCause.OWNER_STOP)
        client.disconnectAfterLastWord()
        runCurrent()
        assertTrue("the word went before leaving", socket.emittedEvents.any { it.first == "sensor_last_word" })
        assertFalse("no longer joined as T", socket.connected())
        assertFalse(client.isConnected.value)
    }

    @Test
    fun aConnectionMadeAgainMeanwhileIsKept() = runTest {
        val factory = NewSocketEachTime()
        val client = SocketioSignalingClient(factory, StandardTestDispatcher(testScheduler))
        try {
            client.connect("http://localhost", "T", "T", installToken = "install-a")
            factory.made.last().simulateConnect()
            runCurrent()
            client.disconnectAfterLastWord() // The service stopped...
            client.disconnect()
            client.connect("http://localhost", "T", "T", installToken = "install-a") // ...and started again at once.
            factory.made.last().simulateConnect()
            runCurrent()
            assertEquals(2, factory.made.size)
            assertTrue("the new connection stays", factory.made.last().connected())
            assertTrue(client.isConnected.value)
        } finally {
            client.disconnect()
        }
    }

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
            relay(JSONObject().put("type", "duplicate_sensor").put("id", "T").put("phones", 1)) // The warning clears.
            relay(JSONObject().put("type", "duplicate_sensor").put("phones", 3)) // No ID.
            relay(JSONObject().put("type", "duplicate_sensor").put("id", "T")) // No count.
            relay(JSONObject().put("type", "duplicate_sensor").put("id", "T").put("phones", -1))
            runCurrent()
            assertEquals(listOf(DuplicateSensorNotice("T", 2), DuplicateSensorNotice("T", 1)), received)
        } finally {
            client.disconnect()
        }
    }
}
