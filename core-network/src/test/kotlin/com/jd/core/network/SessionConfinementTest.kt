package com.jd.core.network

import com.jd.core.network.SignalingBatchTest.FakeSocket
import com.jd.core.shared.LATENCY_PING_INTERVAL_MS
import com.jd.core.shared.LocationUpdate
import io.socket.client.IO
import io.socket.client.Socket
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * ISSUE-DEC27.16-O352 (6): a relay session is swapped as a whole; a replaced session's socket events change nothing
 * and its timers end with it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SessionConfinementTest {

    private class SequenceFactory(vararg sockets: FakeSocket) : SocketFactory {
        private val next = ArrayDeque(sockets.toList())
        override fun createSocket(url: String, options: IO.Options): Socket = next.removeFirst()
    }

    private fun row(sequence: Long) = LocationUpdate(lat = 32.5, lng = 35.25, timestamp = 1_000L + sequence, sequenceId = sequence)

    @Test
    fun `a replaced socket's late events neither deliver rows nor end the new session`() = runTest {
        val old = FakeSocket()
        val new = FakeSocket()
        val client = SocketioSignalingClient(SequenceFactory(old, new), StandardTestDispatcher(testScheduler))
        val received = mutableListOf<LocationUpdate>()
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) { client.telemetryFlow.collect { received += it } }
        try {
            client.connect("http://localhost", "M1", "SENSOR-A")
            old.simulateConnect()
            client.connect("http://localhost", "M1", "SENSOR-B") // Another Sensor watched.
            new.simulateConnect()
            runCurrent()
            assertTrue(client.isConnected.value)

            old.listeners["location_relay"]!!.forEach { it.call(LocationRowWire.encode(row(7), "SENSOR-A", live = true, sentAtMs = 2_000L)) }
            old.listeners[Socket.EVENT_DISCONNECT]!!.forEach { it.call() }
            runCurrent()

            assertTrue("The old Sensor's row is dropped", received.isEmpty())
            assertTrue("The new session stays connected", client.isConnected.value)

            new.listeners["location_relay"]!!.forEach { it.call(LocationRowWire.encode(row(8), "SENSOR-B", live = true, sentAtMs = 2_000L)) }
            runCurrent()
            assertEquals(listOf(8L), received.map { it.sequenceId })
        } finally {
            client.disconnect()
        }
    }

    @Test
    fun `a connect event after disconnect joins nothing and starts no timer`() = runTest {
        val socket = FakeSocket()
        val client = SocketioSignalingClient(SequenceFactory(socket), StandardTestDispatcher(testScheduler))
        client.connect("http://localhost", "S1", "S1")
        client.disconnect()

        socket.simulateConnect() // Queued on socket.io's thread before the disconnect.
        advanceTimeBy(LATENCY_PING_INTERVAL_MS * 2)
        runCurrent()

        assertFalse(client.isConnected.value)
        assertTrue("Nothing sent: ${socket.emittedEvents}", socket.emittedEvents.isEmpty())
    }

    @Test
    fun `the session's pings end with it`() = runTest {
        val socket = FakeSocket()
        val client = SocketioSignalingClient(SequenceFactory(socket), StandardTestDispatcher(testScheduler))
        client.connect("http://localhost", "S1", "S1")
        socket.simulateConnect()
        runCurrent()
        assertTrue(socket.emittedEvents.any { it.first == "ping_cmd" })

        client.disconnect()
        socket.emittedEvents.clear()
        advanceTimeBy(LATENCY_PING_INTERVAL_MS * 3)
        runCurrent()

        assertTrue("No ping after the session: ${socket.emittedEvents}", socket.emittedEvents.none { it.first == "ping_cmd" })
    }

    @Test
    fun `a ping carries its own session's room`() = runTest {
        val socket = FakeSocket()
        val client = SocketioSignalingClient(SequenceFactory(socket), StandardTestDispatcher(testScheduler))
        try {
            client.connect("http://localhost", "M1", "SENSOR-A")
            socket.simulateConnect()
            runCurrent()
            val ping = socket.emittedEvents.first { it.first == "ping_cmd" }.second as JSONObject
            assertTrue(ping.toString(), ping.toString().contains("SENSOR-A"))
        } finally {
            client.disconnect()
        }
    }
}
