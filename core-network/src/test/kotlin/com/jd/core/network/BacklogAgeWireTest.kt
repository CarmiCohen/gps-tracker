package com.jd.core.network

import com.jd.core.network.SignalingBatchTest.FakeSocket
import com.jd.core.network.SignalingBatchTest.FakeSocketFactory
import com.jd.core.shared.LocationUpdate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * ISSUE-DEC27.16-O353: a row the Sensor held while the relay was away carries its age, the time from its taking to
 * its sending, so the Monitor judges it at its own time and not as news; a row sent at once carries none.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class BacklogAgeWireTest {

    private fun row(sequence: Long, takenAtMs: Long) = LocationUpdate(
        sequenceId = sequence, timestamp = takenAtMs, lat = 32.0, lng = 35.0, accuracy = 5f
    )

    @Test
    fun aHeldRowCarriesItsAgeAtTheSending() {
        val held = row(1L, takenAtMs = 10_000L).apply { isBuffered = true }
        val json = LocationRowWire.encode(held, "S1", live = true, sentAtMs = 75_000L)
        assertEquals(65_000L, json.getLong("age"))
        assertEquals(65_000L, LocationRowWire.decode(json).ageMs)
    }

    @Test
    fun aRowSentAtOnceAndABackfilledRowCarryNoAge() {
        assertFalse(LocationRowWire.encode(row(1L, 10_000L), "S1", live = true, sentAtMs = 75_000L).has("age"))
        val held = row(2L, 10_000L).apply { isBuffered = true }
        assertFalse("Backfill is history by its own path", LocationRowWire.encode(held, "S1", live = false, sentAtMs = 75_000L).has("age"))
        assertEquals(0L, LocationRowWire.decode(JSONObject().put("id", "S1").put("ts", 1L)).ageMs)
    }

    @Test
    fun aSensorClockBehindItsRowGivesNoNegativeAge() {
        val held = row(1L, takenAtMs = 10_000L).apply { isBuffered = true }
        assertEquals(0L, LocationRowWire.encode(held, "S1", live = true, sentAtMs = 9_000L).getLong("age"))
        assertEquals(0L, LocationRowWire.decode(JSONObject().put("id", "S1").put("age", -5L)).ageMs)
    }

    @Test
    fun rowsQueuedWhileOfflineAreFlushedWithTheirAgeAndLiveRowsWithout() = runTest {
        val socket = FakeSocket()
        val client = SocketioSignalingClient(FakeSocketFactory(socket), StandardTestDispatcher(testScheduler))
        try {
            client.connect("http://localhost", "S1", "secret")
            runCurrent()
            val takenAtMs = System.currentTimeMillis() - 10 * 60_000L
            client.sendTelemetry(row(1L, takenAtMs))
            client.sendTelemetry(row(2L, takenAtMs + 1_000L).apply { status = com.jd.core.shared.RowStatus.LIFT_ALERT; isCritical = true })

            socket.simulateConnect()
            runCurrent()
            val flushed = socket.emittedEvents.filter { it.first == "location_batch" }
                .flatMap { (_, payload) -> (payload as JSONArray).let { array -> (0 until array.length()).map(array::getJSONObject) } }
            assertEquals(listOf(1L, 2L), flushed.map { it.getLong("seq") })
            flushed.forEach { assertTrue("Ten minutes old: ${it.optLong("age")}", it.getLong("age") >= 10 * 60_000L - 1_000L) }
            assertTrue("Still pushed as an alarm row", flushed[1].getBoolean("crit"))

            socket.emittedEvents.clear()
            client.sendTelemetry(row(3L, System.currentTimeMillis()).apply { isCritical = true })
            runCurrent()
            val live = (socket.emittedEvents.first { it.first == "location_batch" }.second as JSONArray).getJSONObject(0)
            assertFalse(live.has("age"))
        } finally {
            client.disconnect()
        }
    }
}
