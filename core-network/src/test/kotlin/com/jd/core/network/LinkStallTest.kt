package com.jd.core.network

import com.jd.core.network.SignalingBatchTest.FakeSocket
import com.jd.core.network.SignalingBatchTest.FakeSocketFactory
import com.jd.core.shared.LATENCY_PING_INTERVAL_MS
import com.jd.core.shared.LINK_STALL_MS
import com.jd.core.shared.LinkStats
import com.jd.core.shared.linkStateChanges
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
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
 * ISSUE-DEC29.2-O368: a socket that stays open while nothing comes through counts as a working link in no display. As at
 * 03:37 on 2026-12-29 (the Monitor on mobile data, round trips up to 21 s), a ping unanswered for [LINK_STALL_MS] makes
 * the link down from that ping's sending until an echo comes: the graphs' link-up share, Info's drops and the Events
 * line then tell the same span.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class LinkStallTest {

    private fun TestScope.client(socket: FakeSocket) =
        SocketioSignalingClient(FakeSocketFactory(socket), StandardTestDispatcher(testScheduler))

    private fun FakeSocket.relay(event: String, payload: Any) =
        listeners[event]!!.forEach { it.call(if (payload is JSONObject) JSONObject(payload.toString()) else payload) }

    private fun FakeSocket.pings() = emittedEvents.filter { it.first == "ping_cmd" }.map { it.second }

    @Test
    fun `an unanswered ping makes the open link down from its sending until its echo`() = runTest {
        val socket = FakeSocket()
        val client = client(socket)
        val changes = mutableListOf<LinkStats>()
        backgroundScope.launch(StandardTestDispatcher(testScheduler)) { client.linkStats.linkStateChanges().collect { changes += it } }
        try {
            val beforeMs = System.currentTimeMillis()
            client.connect("http://localhost", "V", "T")
            socket.simulateConnect()
            runCurrent()
            assertTrue(client.linkStats.value.isConnected)

            advanceTimeBy(LINK_STALL_MS - 1)
            assertTrue("Not yet a stall", client.linkStats.value.isConnected)
            advanceTimeBy(2)
            val stalled = client.linkStats.value
            assertFalse("Stalled: down", stalled.isConnected)
            assertTrue("The socket itself stays open", client.isConnected.value)
            assertEquals(1, stalled.drops)
            assertTrue("Dated at the ping's sending", stalled.changedAtMs in beforeMs..System.currentTimeMillis())

            socket.relay("ping_relay", socket.pings().first())
            runCurrent()
            assertTrue("The echo: working again", client.linkStats.value.isConnected)
            assertEquals(1, client.linkStats.value.drops)
            assertEquals("Events: up, down at the ping, up", listOf(true, false, true), changes.map { it.isConnected })
            assertEquals(stalled.changedAtMs, changes[1].changedAtMs)
        } finally {
            client.disconnect()
        }
    }

    @Test
    fun `a ping answered in time is no stall, and a stall that ends in a disconnect stays one drop`() = runTest {
        val socket = FakeSocket()
        val client = client(socket)
        try {
            client.connect("http://localhost", "V", "T")
            socket.simulateConnect()
            runCurrent()
            socket.relay("ping_relay", socket.pings().first())
            advanceTimeBy(LATENCY_PING_INTERVAL_MS + 1)
            socket.relay("ping_relay", socket.pings().last())
            advanceTimeBy(LINK_STALL_MS + 1)
            assertTrue(client.linkStats.value.isConnected)
            assertEquals(0, client.linkStats.value.drops)

            advanceTimeBy(LATENCY_PING_INTERVAL_MS) // The next ping goes unanswered.
            assertFalse(client.linkStats.value.isConnected)
            socket.disconnect()
            assertEquals("The socket's own loss adds no second drop", 1, client.linkStats.value.drops)
            socket.simulateConnect()
            runCurrent()
            assertTrue(client.linkStats.value.isConnected)
        } finally {
            client.disconnect()
        }
    }
}
