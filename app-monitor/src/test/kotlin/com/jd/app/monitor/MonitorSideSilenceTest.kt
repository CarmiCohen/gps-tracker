package com.jd.app.monitor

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
 * ISSUE-DEC29.3-O369: a lost connection is told by its side. The Sensor's silence alarms only once the relay answered
 * this phone after the Sensor's last row, or told of the silence; a stall or loss of the Monitor's own link raises only
 * the Monitor's own alarms, which are off unless chosen.
 */
class MonitorSideSilenceTest {

    private val lastRowMs = 1_800_000_000_000L
    private val reading = TrackerReading(
        receivedAtMs = lastRowMs, sensorTimeMs = lastRowMs, batteryLevel = 80, isCharging = true,
        tempCelsius = 30f, lat = 32.0, lng = 34.0, accuracy = 5f, isPluggedIn = true
    )
    private val silentNow = lastRowMs + TRACKER_PRESENT_MS + 5_000L

    private fun conditions(
        answeredAtMs: Long?,
        active: Set<AlarmType> = emptySet(),
        cause: SilenceCause? = null,
        isRelayConnected: Boolean = true
    ) = alarmConditions(
        reading, watchingSinceMs = lastRowMs - 60_000L, nowMs = silentNow, active = active,
        isRelayConnected = isRelayConnected, relayLostSinceMs = if (isRelayConnected) null else lastRowMs + 10_000L,
        silenceCause = cause, relayAnsweredAtMs = answeredAtMs
    )

    @Test
    fun `the relay answered this phone after the last row, so the silence is the Sensor's`() {
        assertTrue(AlarmType.TRACKER_OFFLINE in conditions(answeredAtMs = lastRowMs + 29_000L))
    }

    @Test
    fun `no answer since the last row, the Monitor's own link is in doubt, no Sensor alarm`() {
        val held = conditions(answeredAtMs = lastRowMs - 1_000L)
        assertFalse(AlarmType.TRACKER_OFFLINE in held)
        assertFalse(AlarmType.TRACKER_FORCED_OFFLINE in held)
    }

    @Test
    fun `an alarm already raised is kept while the Monitor's own link is in doubt`() {
        val held = conditions(answeredAtMs = lastRowMs - 1_000L, active = setOf(AlarmType.TRACKER_OFFLINE))
        assertTrue(AlarmType.TRACKER_OFFLINE in held)
    }

    @Test
    fun `the relay's own silence notice tells the Sensor's side without an answer`() {
        assertTrue(AlarmType.TRACKER_OFFLINE in conditions(answeredAtMs = lastRowMs - 1_000L, cause = SilenceCause.SILENT))
    }

    @Test
    fun `a stalled link is the Monitor's side, only its relay alarm, silent by default`() {
        val held = conditions(answeredAtMs = lastRowMs - 1_000L, isRelayConnected = false)
        assertEquals(setOf(AlarmType.RELAY_DISCONNECTED), held intersect CONNECTION_ALARMS)
        val defaults = AlertSettings()
        assertFalse("relay", defaults.allows(AlarmType.RELAY_DISCONNECTED))
        assertFalse("internet", defaults.allows(AlarmType.LOCAL_INTERNET_OFFLINE))
        assertTrue("the Sensor's side alarms by default", defaults.allows(AlarmType.TRACKER_OFFLINE))
    }

    @Test
    fun `untracked answers keep the old judgement`() {
        assertTrue(AlarmType.TRACKER_OFFLINE in conditions(answeredAtMs = null))
    }

    /** The 03:37 case: the socket open, the relay's echo late; the Sensor alarm only once the relay answered. */
    @Test
    fun `the book raises the Sensor alarm only after the relay answers during the silence`() = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(AlertSettings())
        watch.ready()
        watch.answered.value = watch.now - 1_000L // The last echo before the Sensor's last row.
        watch.telemetry.emit(row(watch.now))
        watch.awaitBook { it.isTrackerOnline == true }

        watch.now += TRACKER_PRESENT_MS + 5_000L
        watch.ticks.emit(Unit)
        watch.settle()
        assertTrue("no Sensor alarm while unanswered", watch.books.value.none { AlarmType.TRACKER_OFFLINE in it.types() })
        assertTrue("no offline line either", watch.books.value.none { it.isTrackerOnline == false })

        watch.answered.value = watch.now
        watch.ticks.emit(Unit)
        val raised = watch.awaitBook { AlarmType.TRACKER_OFFLINE in it.types() }
        assertEquals(false, raised.isTrackerOnline)
        watch.job.cancel()
    }

    private class Watch(scope: CoroutineScope) {
        val target = MutableStateFlow<String?>("T")
        val telemetry = MutableSharedFlow<LocationUpdate>(extraBufferCapacity = 16)
        val settings = MutableSharedFlow<AlertSettings>(replay = 1)
        val ticks = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
        val acks = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
        val answered = MutableStateFlow(0L)
        @Volatile var now = 1_800_000_000_000L
        val books = MutableStateFlow(listOf<AlarmBook>())
        val job = scope.launch {
            alarmBooks(
                target, telemetry, settings, ticks, acks, MutableStateFlow(true), MutableStateFlow(true),
                relayAnsweredAtMs = answered
            ) { now }.collect { book -> books.update { it + book } }
        }

        suspend fun ready() = withTimeout(5.seconds) {
            listOf(telemetry, ticks, acks).forEach { flow -> flow.subscriptionCount.first { it > 0 } }
            answered.subscriptionCount.first { it > 0 }
        }

        suspend fun awaitBook(predicate: (AlarmBook) -> Boolean): AlarmBook =
            withTimeout(5.seconds) { books.first { it.any(predicate) }.last(predicate) }

        suspend fun settle() = delay(200.milliseconds)
    }

    private fun row(time: Long) = LocationUpdate(
        deviceId = "T", lat = 32.0, lng = 34.0, accuracy = 5f, batteryLevel = 80, isCharging = true, isPluggedIn = true,
        tempCelsius = 30f, timestamp = time
    )

    private fun AlarmBook.types() = alarms.filter { it.isActive }.map { it.type }.toSet()

    private companion object {
        val CONNECTION_ALARMS = setOf(
            AlarmType.TRACKER_OFFLINE, AlarmType.TRACKER_FORCED_OFFLINE, AlarmType.RELAY_DISCONNECTED,
            AlarmType.LOCAL_INTERNET_OFFLINE
        )
    }
}
