package com.jd.core.network

import com.jd.core.shared.SystemLogger
import io.socket.client.Socket
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** ISSUE-DEC31.0-O378: a lost relay link is logged with socket.io's reason, so a log tells which side broke it. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class DisconnectReasonLogTest {

    private val lines = mutableListOf<String>()

    @After
    fun tearDown() {
        SystemLogger.logDelegate = null
    }

    @Test
    fun theDisconnectLineCarriesSocketIosReason() = runTest {
        SystemLogger.logDelegate = { level, tag, message -> if (tag == "Signaling") lines += "$level $message" }
        val socket = SignalingResilienceTest.FakeSocket()
        val client = SocketioSignalingClient(SignalingResilienceTest.FakeSocketFactory(socket), StandardTestDispatcher(testScheduler))
        try {
            client.connect("http://localhost", "test-device", "secret")
            socket.simulateConnect()
            runCurrent()

            socket.listeners[Socket.EVENT_DISCONNECT]!!.forEach { it.call("transport close") }

            assertFalse(client.isConnected.value)
            assertEquals(listOf("W Disconnected from relay: transport close"), lines.filter { it.contains("Disconnected") })
        } finally {
            client.disconnect()
        }
    }

    @Test
    fun aMissingReasonIsNamed() {
        assertEquals("Disconnected from relay: ping timeout", disconnectLogLine("ping timeout"))
        assertEquals("Disconnected from relay: no reason given", disconnectLogLine(null))
        assertEquals("Disconnected from relay: no reason given", disconnectLogLine(""))
    }
}
