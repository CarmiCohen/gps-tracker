package com.jd.app.monitor

import com.jd.core.shared.AlertSettings
import com.jd.core.shared.LocationUpdate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.seconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ISSUE-DEC23.20-O285: the relay's replay of the Sensor's last row, sent as a Monitor joins, is last known state that
 * may be old, so it keeps or ends the alarms its row tells but never raises one; the next live row does.
 * ISSUE-DEC23.20-O286: the Sensor counts as online only once one of its own rows arrives, not at the session's start
 * or from the replay, so `Sensor online` is never logged before the Sensor is heard.
 */
class RelayReplayAlarmTest {

    private class Watch(scope: CoroutineScope) {
        val target = MutableStateFlow<String?>("T")
        val telemetry = MutableSharedFlow<LocationUpdate>(extraBufferCapacity = 16)
        val settings = MutableSharedFlow<AlertSettings>(replay = 1)
        val ticks = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
        val acks = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
        @Volatile var now = 1_000_000L
        val books = MutableStateFlow(listOf<AlarmBook>())
        val job = scope.launch {
            alarmBooks(target, telemetry, settings, ticks, acks, MutableStateFlow(true), MutableStateFlow(true)) { now }
                .collect { book -> books.update { it + book } }
        }

        suspend fun ready() = withTimeout(5.seconds) {
            listOf(telemetry, ticks, acks).forEach { flow -> flow.subscriptionCount.first { it > 0 } }
        }

        suspend fun awaitBook(predicate: (AlarmBook) -> Boolean): AlarmBook =
            withTimeout(5.seconds) { books.first { it.any(predicate) }.last(predicate) }

        /** Every changed book from now on, once the events sent meanwhile are handled; the book is sent only on a change. */
        suspend fun booksAfter(send: suspend () -> Unit): List<AlarmBook> {
            val from = books.value.size
            send()
            delay(200.milliseconds)
            return books.value.drop(from)
        }
    }

    private fun row(time: Long, noiseOff: Boolean = false, plugged: Boolean = true, replay: Boolean = false) = LocationUpdate(
        deviceId = "T", lat = 32.0, lng = 34.0, accuracy = 5f, batteryLevel = 80, isCharging = plugged, isPluggedIn = plugged,
        tempCelsius = 30f, timestamp = time, isNoiseDetectionOff = noiseOff, isRelayReplay = replay
    )

    private fun AlarmBook.types() = alarms.filter { it.isActive }.map { it.type }.toSet()

    @Test
    fun `a replayed row with noise detection off raises nothing, the next live row does`() = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(AlertSettings())
        watch.ready()

        val afterReplay = watch.booksAfter { watch.telemetry.emit(row(time = 1L, noiseOff = true, replay = true)) }
        assertTrue("No alarm, no siren from the replay", afterReplay.none { it.alarms.isNotEmpty() || it.needsSiren })

        watch.telemetry.emit(row(time = 2L, noiseOff = true))
        assertEquals(setOf(AlarmType.NOISE_DETECTION_OFF), watch.awaitBook { it.needsSiren }.types())
        watch.job.cancel()
    }

    @Test
    fun `the Dec23 burst - an old replay then a live row that listens - never sounds`() = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(AlertSettings())
        watch.ready()

        val books = watch.booksAfter {
            watch.telemetry.emit(row(time = 1L, noiseOff = true, replay = true))
            watch.telemetry.emit(row(time = 20L, noiseOff = false))
        }
        assertTrue(books.none { it.alarms.isNotEmpty() || it.needsSiren })
        watch.job.cancel()
    }

    @Test
    fun `a replayed copy of the row already read keeps its alarm as it was`() = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(AlertSettings())
        watch.ready()
        watch.telemetry.emit(row(time = 5L, plugged = false))
        val raised = watch.awaitBook { it.needsSiren }.alarms.single { it.type == AlarmType.POWER_DISCONNECTED }

        // The Monitor's link blinks and the relay replays the same row on the rejoin.
        val books = watch.booksAfter {
            watch.telemetry.emit(row(time = 5L, plugged = false, replay = true))
            watch.ticks.emit(Unit)
        }
        (books + watch.books.value.last()).forEach { book ->
            assertEquals("Neither ended nor raised again", raised, book.alarms.single { it.type == AlarmType.POWER_DISCONNECTED })
        }
        watch.job.cancel()
    }

    @Test
    fun `a newer replay ends an alarm its row no longer tells, and raises none of its own`() = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(AlertSettings())
        watch.ready()
        watch.telemetry.emit(row(time = 5L, plugged = false))
        watch.awaitBook { AlarmType.POWER_DISCONNECTED in it.types() }

        // Rows missed while the Monitor was away: power back, the microphone off.
        watch.telemetry.emit(row(time = 9L, plugged = true, noiseOff = true, replay = true))
        val book = watch.awaitBook { AlarmType.POWER_DISCONNECTED !in it.types() }
        assertEquals(emptySet<AlarmType>(), book.types())
        watch.job.cancel()
    }

    @Test
    fun `the Sensor is online only once its own row arrives`() = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(AlertSettings())
        watch.ready()

        val beforeAnyRow = watch.booksAfter {
            watch.ticks.emit(Unit)
            watch.now += 1_000L
            watch.ticks.emit(Unit)
            watch.telemetry.emit(row(time = 1L, replay = true))
            watch.now += 1_000L
            watch.ticks.emit(Unit)
        }
        (beforeAnyRow + watch.books.value.last()).forEach { assertNull("Not heard: neither the session's start nor the replay is the Sensor", it.isTrackerOnline) }
        assertTrue("No Events line before it is heard", beforeAnyRow.zipWithNext().none { (a, b) -> trackerLinkEvent(a.isTrackerOnline, b.isTrackerOnline) != null })

        watch.telemetry.emit(row(time = 2L))
        assertEquals(true, watch.awaitBook { it.isTrackerOnline == true }.isTrackerOnline)
        watch.job.cancel()
    }
}
