package com.jd.app.monitor

import com.jd.core.shared.AlertSettings
import com.jd.core.shared.LIFT_ALERT_STATUS
import com.jd.core.shared.LocationUpdate
import com.jd.core.shared.SIT_ALERT_STATUS
import com.jd.core.shared.TILT_ALERT_STATUS
import com.jd.core.shared.VIBRATION_ALERT_STATUS
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.seconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Chapter 162 (ISSUE-NOV5.2-O11 Group 5): a tilt or lift the Sensor reports raises the Monitor's `Tracker tilted` or
 * `Tracker lifted` alarm, switched by `Tilt Angle Detection Sensor` (`tiltAlert`) and `Lift / Height Change Sensor` (`liftAlert`).
 * Chapter 164 (Group 7): a vibration raises `Tracker vibration detected`, switched by `Tamper / Vibration Sensor` (`tamperAlert`).
 */
class MotionAlarmTest {

    private class Watch(scope: CoroutineScope) {
        val telemetry = MutableSharedFlow<LocationUpdate>(extraBufferCapacity = 16)
        val settings = MutableSharedFlow<AlertSettings>(replay = 1)
        val ticks = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
        val acks = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
        val latest = MutableStateFlow<AlarmBook?>(null)
        val job = scope.launch {
            alarmBooks(MutableStateFlow("T"), telemetry, settings, ticks, acks, MutableStateFlow(true), MutableStateFlow(true)) { 1_000_000L }
                .collect { latest.value = it }
        }

        suspend fun ready() = withTimeout(5.seconds) {
            listOf(telemetry, ticks, acks).forEach { flow -> flow.subscriptionCount.first { it > 0 } }
        }

        suspend fun awaitBook(predicate: (AlarmBook) -> Boolean): AlarmBook =
            withTimeout(5.seconds) { latest.filterNotNull().first(predicate) }
    }

    /** An unplugged row: its power alarm shows it was evaluated. */
    private fun unpluggedRow(status: String) = LocationUpdate(
        deviceId = "T", lat = 32.0, lng = 34.0, accuracy = 5f, batteryLevel = 80, isCharging = false,
        tempCelsius = 30f, status = status
    )

    /** A plugged-in row sent at [timestamp] on the tracker's clock. */
    private fun row(status: String, timestamp: Long) = LocationUpdate(
        deviceId = "T", lat = 32.0, lng = 34.0, accuracy = 5f, batteryLevel = 80, isCharging = true,
        tempCelsius = 30f, status = status, timestamp = timestamp
    )

    /**
     * The pending alarms after one row with [status]. The row is also unplugged, so the power alarm proves it was
     * evaluated even when the alarm under test is switched off.
     */
    private fun pendingFor(status: String, settings: AlertSettings = AlertSettings()): List<AlarmType> =
        pendingAlarmsFor(status, settings).map { it.type }

    /** The pending alarms after one row with [status], without the power alarm; see [pendingFor]. */
    private fun pendingAlarmsFor(status: String, settings: AlertSettings): List<Alarm> =
        bookFor(status, settings).pending.filter { it.type != AlarmType.POWER_DISCONNECTED }

    /** The book after one row with [status]; see [pendingFor]. */
    private fun bookFor(status: String, settings: AlertSettings): AlarmBook = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(settings)
        watch.ready()
        watch.telemetry.emit(unpluggedRow(status))
        val book = watch.awaitBook { book -> book.pending.any { it.type == AlarmType.POWER_DISCONNECTED } }
        watch.job.cancel()
        book
    }

    /**
     * The one alarm [status] raises with its switch off: recorded, yet inhibited, so not pending: no red alert and no
     * siren (ISSUE-DEC6.1-O205).
     */
    private fun assertRaisedInhibited(expected: AlarmType, status: String, settings: AlertSettings) {
        val book = bookFor(status, settings)
        val alarm = book.alarms.single { it.type != AlarmType.POWER_DISCONNECTED }
        assertEquals(expected, alarm.type)
        assertTrue(alarm.isInhibited && alarm.isSilent)
        assertEquals("Not pending", listOf(AlarmType.POWER_DISCONNECTED), book.pending.map { it.type })
    }

    @Test
    fun `a tilt status raises the tilt alarm, not a GPS jump`() {
        assertEquals(listOf(AlarmType.TILT_ALERT), pendingFor(TILT_ALERT_STATUS))
    }

    @Test
    fun `a lift status raises the lift alarm, not a GPS jump`() {
        assertEquals(listOf(AlarmType.LIFT_ALERT), pendingFor(LIFT_ALERT_STATUS))
    }

    @Test
    fun `switched off tilt and lift alarms are inhibited`() {
        assertRaisedInhibited(AlarmType.TILT_ALERT, TILT_ALERT_STATUS, AlertSettings(tiltAlert = false))
        assertRaisedInhibited(AlarmType.LIFT_ALERT, LIFT_ALERT_STATUS, AlertSettings(liftAlert = false))
    }

    /** SIMP-NOV8.13-S2: the lift row is the alarm's only path, so the alarm must outlast the next normal row. */
    @Test
    fun `a lift alarm stays after the next normal row until acknowledged`() = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(AlertSettings())
        watch.ready()
        watch.telemetry.emit(row(LIFT_ALERT_STATUS, timestamp = 1L))
        assertEquals(listOf(AlarmType.LIFT_ALERT), watch.awaitBook { it.needsSiren }.pending.map { it.type })
        watch.telemetry.emit(row("VALID", timestamp = 2L))
        val passed = watch.awaitBook { book -> book.alarms.any { it.type == AlarmType.LIFT_ALERT && !it.isActive } }
        assertEquals(listOf(AlarmType.LIFT_ALERT), passed.pending.map { it.type })
        watch.acks.emit(Unit)
        watch.awaitBook { !it.needsSiren }
        watch.job.cancel()
    }

    @Test
    fun `each switch silences only its own alarm`() {
        val noTilt = AlertSettings(tiltAlert = false)
        assertFalse(noTilt.sounds(AlarmType.TILT_ALERT))
        assertTrue(noTilt.sounds(AlarmType.LIFT_ALERT))
        assertTrue(noTilt.sounds(AlarmType.VIBRATION_ALERT))
        val noLift = AlertSettings(liftAlert = false)
        assertFalse(noLift.sounds(AlarmType.LIFT_ALERT))
        assertTrue(noLift.sounds(AlarmType.TILT_ALERT))
        assertTrue(noLift.sounds(AlarmType.VIBRATION_ALERT))
        val noVibration = AlertSettings(tamperAlert = false)
        assertFalse(noVibration.sounds(AlarmType.VIBRATION_ALERT))
        assertTrue(noVibration.sounds(AlarmType.TILT_ALERT))
        assertTrue(noVibration.sounds(AlarmType.LIFT_ALERT))
        assertFalse(AlertSettings(globalMute = true).sounds(AlarmType.TILT_ALERT))
        assertFalse(AlertSettings(globalMute = true).sounds(AlarmType.VIBRATION_ALERT))
    }

    /** ISSUE-NOV25.22-O150: the sit alarm, switched by `Sit / Seat Occupied Sensor` (`sitAlert`), ranks above leaving range. */
    @Test
    fun `a sit status raises the sit alarm, switched by its own setting`() {
        assertEquals(listOf(AlarmType.SIT_ALERT), pendingFor(SIT_ALERT_STATUS))
        assertEquals("Tracker touch or sit detected", AlarmType.SIT_ALERT.title)
        // Switched off: inhibited, not pending (ISSUE-DEC6.1-O205).
        assertRaisedInhibited(AlarmType.SIT_ALERT, SIT_ALERT_STATUS, AlertSettings(sitAlert = false))
        assertFalse(AlertSettings(sitAlert = false).sounds(AlarmType.SIT_ALERT))
        assertTrue(AlertSettings(sitAlert = false).sounds(AlarmType.TILT_ALERT))
        assertTrue(AlertSettings(tiltAlert = false, liftAlert = false, tamperAlert = false).sounds(AlarmType.SIT_ALERT))
        val order = AlarmType.entries
        assertTrue("Above leaving range", order.indexOf(AlarmType.SIT_ALERT) < order.indexOf(AlarmType.GEOFENCE_BREACH))
        assertEquals(AlarmType.SIT_ALERT, violationAlarm(SIT_ALERT_STATUS))
    }

    /**
     * ISSUE-NOV29.4-O173: the sit holds while the Sensor's rows say `seated`, so an acknowledged sit stays quiet
     * through the period; the row with the period's end ends it and gives the book the Sensor's length.
     */
    @Test
    fun `the sit holds through the sitting period and ends with the Sensor's end`() = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(AlertSettings())
        watch.ready()
        watch.telemetry.emit(row(SIT_ALERT_STATUS, timestamp = 1L).apply { isSeated = true })
        watch.awaitBook { it.needsSiren }
        watch.acks.emit(Unit)
        watch.awaitBook { !it.needsSiren }
        // Unplugged as well: its power alarm shows the row was evaluated.
        watch.telemetry.emit(row("VALID", timestamp = 2L).apply { isSeated = true; isCharging = false })
        val seated = watch.awaitBook { book -> book.alarms.any { it.type == AlarmType.POWER_DISCONNECTED } }
        val sit = seated.alarms.single { it.type == AlarmType.SIT_ALERT }
        assertTrue("Still held, acknowledged, not raised again", sit.isActive && sit.isAcknowledged)
        watch.telemetry.emit(row("VALID", timestamp = 3L).apply { sitForMs = 720_000L; sitAgoMs = 120_000L })
        val ended = watch.awaitBook { book -> book.alarms.none { it.type == AlarmType.SIT_ALERT } }
        assertEquals(SitEnd(lengthMs = 720_000L, atMs = 880_000L), ended.sitEnd)
        watch.job.cancel()
    }

    @Test
    fun `a vibration status raises the vibration alarm, not a GPS jump`() {
        assertEquals(listOf(AlarmType.VIBRATION_ALERT), pendingFor(VIBRATION_ALERT_STATUS))
        assertEquals("Tracker vibration detected", AlarmType.VIBRATION_ALERT.title)
    }

    @Test
    fun `a switched off vibration alarm is inhibited`() {
        assertRaisedInhibited(AlarmType.VIBRATION_ALERT, VIBRATION_ALERT_STATUS, AlertSettings(tamperAlert = false))
    }

    /**
     * A rough pickup: the Sensor sends the vibration and the lift on successive ticks; both alarms are raised, and the
     * two kinds together are a tamper suspicion (ISSUE-NOV25.9-O140).
     */
    @Test
    fun `a vibration and a lift are raised together`() = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(AlertSettings())
        watch.ready()
        watch.telemetry.emit(row(VIBRATION_ALERT_STATUS, timestamp = 1L))
        watch.awaitBook { book -> book.pending.any { it.type == AlarmType.VIBRATION_ALERT } }
        watch.telemetry.emit(row(LIFT_ALERT_STATUS, timestamp = 2L))
        val book = watch.awaitBook { book -> book.pending.any { it.type == AlarmType.LIFT_ALERT } }
        assertEquals(setOf(AlarmType.VIBRATION_ALERT, AlarmType.LIFT_ALERT, AlarmType.TAMPER_SUSPECTED), book.pending.map { it.type }.toSet())
        watch.job.cancel()
    }
}
