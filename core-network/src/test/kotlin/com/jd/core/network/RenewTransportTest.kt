package com.jd.core.network

import com.jd.core.network.SignalingBatchTest.FakeSocket
import com.jd.core.network.SignalingBatchTest.FakeSocketFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * ISSUE-DEC26.2-O327: a switch of the default network renews the relay socket at once, so a socket left on the dead
 * network neither reads as connected nor waits for its ping to time out.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class RenewTransportTest {

    @Test
    fun `a renewed transport reports the disconnection and connects again`() = runTest {
        val socket = FakeSocket()
        val client = SocketioSignalingClient(FakeSocketFactory(socket), StandardTestDispatcher(testScheduler))
        try {
            client.connect("http://localhost", "M1", "T")
            socket.simulateConnect()
            runCurrent()
            assertTrue(client.isConnected.value)
            val connectsBefore = socket.connectCalls

            client.renewTransport()
            runCurrent()

            assertFalse("Disconnected at once, not after the ping timeout", client.isConnected.value)
            assertEquals("Connecting again", connectsBefore + 1, socket.connectCalls)
            socket.simulateConnect()
            runCurrent()
            assertTrue(client.isConnected.value)
        } finally {
            client.disconnect()
        }
    }

    @Test
    fun `no session, nothing to renew`() {
        val socket = FakeSocket()
        SocketioSignalingClient(FakeSocketFactory(socket)).renewTransport()
        assertEquals(0, socket.connectCalls)
    }
}
