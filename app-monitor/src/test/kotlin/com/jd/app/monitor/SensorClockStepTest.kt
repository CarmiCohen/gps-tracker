package com.jd.app.monitor

import com.jd.core.network.SensorSilence
import com.jd.core.shared.AlertSettings
import com.jd.core.shared.LocationUpdate
import com.jd.core.shared.SilenceCause
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ISSUE-DEC27.16-O357: the Monitor orders the Sensor's rows by their sequence numbers, so a step back of the Sensor's
 * clock (a network time correction, the user, a reboot without network) neither freezes the reading nor raises a
 * false Sensor offline alarm, and a late queued row still cannot undo a newer one.
 */
class SensorClockStepTest {

    private class Watch(scope: CoroutineScope) {
        val target = MutableStateFlow<String?>("T")
        val telemetry = MutableSharedFlow<LocationUpdate>(extraBufferCapacity = 16)
        val silences = MutableSharedFlow<SensorSilence>(extraBufferCapacity = 16)
        val settings = MutableSharedFlow<AlertSettings>(replay = 1)
        val ticks = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
        val acks = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
        @Volatile var now = START_MS
        val books = MutableStateFlow(listOf<AlarmBook>())
        val job = scope.launch {
            alarmBooks(
                target, telemetry, settings, ticks, acks, MutableStateFlow(true), MutableStateFlow(true), silences
            ) { now }.collect { book -> books.update { it + book } }
        }

        suspend fun ready() = withTimeout(5.seconds) {
            listOf(telemetry, silences, ticks, acks).forEach { flow -> flow.subscriptionCount.first { it > 0 } }
        }

        suspend fun awaitBook(predicate: (AlarmBook) -> Boolean): AlarmBook =
            withTimeout(5.seconds) { books.first { it.any(predicate) }.last(predicate) }

        suspend fun settle() = delay(200.milliseconds)
    }

    private fun row(seq: Long, sensorTimeMs: Long) = LocationUpdate(
        deviceId = "T", lat = 32.0, lng = 34.0, accuracy = 5f, batteryLevel = 80, isCharging = true, isPluggedIn = true,
        tempCelsius = 30f, timestamp = sensorTimeMs, sequenceId = seq
    )

    private fun AlarmBook.types() = alarms.filter { it.isActive }.map { it.type }.toSet()

    @Test
    fun `rows after a step back of the Sensor's clock keep it heard`() = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(AlertSettings())
        watch.ready()
        watch.telemetry.emit(row(10L, START_MS))
        watch.awaitBook { it.isTrackerOnline == true }

        // The Sensor's clock goes back 10 min; its rows keep coming every 10 s.
        for (step in 1..6) {
            watch.now += 10_000L
            watch.telemetry.emit(row(10L + step, START_MS - 600_000L + step * 10_000L))
        }
        watch.ticks.emit(Unit)
        watch.settle()
        val book = watch.books.value.last()
        assertFalse("No false offline alarm", AlarmType.TRACKER_OFFLINE in book.types())
        assertEquals(true, book.isTrackerOnline)
        watch.job.cancel()
    }

    @Test
    fun `a row after the relay's silence notice ends it even with an older time`() = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(AlertSettings())
        watch.ready()
        watch.telemetry.emit(row(20L, START_MS))
        watch.silences.emit(SensorSilence("T", START_MS, 20L, 40_000L, SilenceCause.AIRPLANE_MODE))
        watch.ticks.emit(Unit)
        watch.awaitBook { AlarmType.TRACKER_FORCED_OFFLINE in it.types() }

        watch.now += 120_000L
        watch.telemetry.emit(row(21L, START_MS - 3_600_000L)) // Back after a reboot with the clock an hour behind.
        val back = watch.awaitBook { AlarmType.TRACKER_FORCED_OFFLINE !in it.types() }
        assertEquals(true, back.isTrackerOnline)
        watch.job.cancel()
    }

    @Test
    fun `the order is the sequence number, the Sensor's time only without one or between copies`() {
        val newer = row(12L, START_MS).toTrackerReading(START_MS)
        val lateQueued = row(11L, START_MS + 5_000L).toTrackerReading(START_MS + 6_000L)
        assertTrue("A late queued row does not undo a newer one", newerReading(newer, lateQueued) === newer)
        val afterStepBack = row(13L, START_MS - 600_000L).toTrackerReading(START_MS + 10_000L)
        assertTrue(newerReading(newer, afterStepBack) === afterStepBack)
        val copy = row(12L, START_MS).toTrackerReading(START_MS + 100L)
        assertFalse("A copy is not later", copy.isLaterThan(newer))
        assertTrue("Without numbers, by time", row(0L, START_MS + 1L).toTrackerReading(START_MS).isLaterThan(row(0L, START_MS).toTrackerReading(START_MS)))
    }

    private companion object {
        const val START_MS = 1_800_000_000_000L
    }
}
