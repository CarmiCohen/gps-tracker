package com.jd.app.monitor

import com.jd.core.network.SensorSilence
import com.jd.core.shared.AlertSettings
import com.jd.core.shared.LocationUpdate
import com.jd.core.shared.SilenceCause
import com.jd.core.shared.durationText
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
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A Monitor restarted while its Sensor is silent, as in the A15 test of 2026-12-24.
 * ISSUE-DEC24.0-O288: the relay's silence notice at the join keeps the forced cause, so the alarm is the forced one at
 * once, not a plain "no connection" 35 s after the restart.
 * ISSUE-DEC24.0-O289: the alarm's end counts from the silence's start, not from the restarted Monitor's raise.
 * ISSUE-DEC29.2-O368: the silence starts at the last thing received, the 35 s wait included, as the Events line tells it.
 */
class RestartedMonitorSilenceTest {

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

    private fun row(time: Long, replay: Boolean = false) = LocationUpdate(
        deviceId = "T", lat = 32.0, lng = 34.0, accuracy = 5f, batteryLevel = 80, isCharging = true, isPluggedIn = true,
        tempCelsius = 30f, timestamp = time, isRelayReplay = replay
    )

    private fun AlarmBook.types() = alarms.filter { it.isActive }.map { it.type }.toSet()

    private fun endLine(previous: AlarmBook, current: AlarmBook, nowMs: Long) =
        alarmEvents(previous, current, nowMs).single { it.level == com.jd.core.shared.EventLevel.DETAIL }.message

    @Test
    fun `a joining Monitor told of a closed socket raises the forced alarm at once`() = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(AlertSettings())
        watch.ready()
        val lastRowMs = START_MS - 180_000L

        // The relay's join: the silence notice, then the replay of the last row.
        watch.silences.emit(SensorSilence("T", lastRowMs, 4L, 200_000L, SilenceCause.CLOSED))
        watch.telemetry.emit(row(lastRowMs, replay = true))
        watch.ticks.emit(Unit)
        val book = watch.awaitBook { AlarmType.TRACKER_FORCED_OFFLINE in it.types() }
        assertTrue("Not the plain silence", AlarmType.TRACKER_OFFLINE !in book.types())
        watch.job.cancel()
    }

    @Test
    fun `the end of a silence raised again after a restart counts from the silence's start`() = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(AlertSettings())
        watch.ready()
        val lastRowMs = START_MS - 240_000L
        watch.silences.emit(SensorSilence("T", lastRowMs, 4L, 240_000L, SilenceCause.SILENT))
        watch.telemetry.emit(row(lastRowMs, replay = true))
        watch.ticks.emit(Unit)
        val raised = watch.awaitBook { AlarmType.TRACKER_OFFLINE in it.types() }

        watch.now += 20_000L
        watch.telemetry.emit(row(watch.now))
        val ended = watch.awaitBook { AlarmType.TRACKER_OFFLINE !in it.types() }
        // 4 min 20 s without a real-time connection: not the 20 s since this Monitor raised it.
        assertTrue(endLine(raised, ended, watch.now).endsWith("for ${durationText(240_000L + 20_000L)}"))
        watch.job.cancel()
    }

    @Test
    fun `a silence the Monitor saw from its start counts from the last row, the wait included`() = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(AlertSettings())
        watch.ready()
        watch.telemetry.emit(row(watch.now))
        watch.awaitBook { it.isTrackerOnline == true }

        watch.now += TRACKER_PRESENT_MS
        watch.ticks.emit(Unit)
        val raised = watch.awaitBook { AlarmType.TRACKER_OFFLINE in it.types() }
        watch.now += 10_000L
        watch.telemetry.emit(row(watch.now))
        val ended = watch.awaitBook { AlarmType.TRACKER_OFFLINE !in it.types() }
        watch.settle()
        assertEquals("Ended: Sensor lost its connection, for ${durationText(TRACKER_PRESENT_MS + 10_000L)}", endLine(raised, ended, watch.now))
        val offline = alarmEvents(watch.books.value.first { it.isTrackerOnline == true }, raised, watch.now)
            .single { it.text.key == com.jd.core.shared.UserTextKey.SENSOR_OFFLINE.name }
        assertEquals("The offline line dated at the last row", watch.now - 10_000L - TRACKER_PRESENT_MS, offline.atMs)
        watch.job.cancel()
    }

    private companion object {
        const val START_MS = 1_800_000_000_000L
    }
}
