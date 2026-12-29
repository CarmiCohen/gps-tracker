package com.jd.app.monitor

import com.jd.core.shared.AlertSettings
import com.jd.core.shared.RowStatus
import com.jd.core.shared.LocationUpdate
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
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Chapter 155 (ISSUE-NOV5.2-O11 Group 2): Geofence Breach Alarm Verification.
 * Chapter 156 (ISSUE-NOV8.13-O51): the relay client delivers the breach as the status of a telemetry row, its only
 * path since SIMP-NOV8.13-S2; the Monitor raises AlarmType.GEOFENCE_BREACH and sounds the siren.
 */
class GeofenceBreachAlarmTest {

    private class Watch(scope: CoroutineScope) {
        val target = MutableStateFlow<String?>("T")
        val telemetry = MutableSharedFlow<LocationUpdate>(extraBufferCapacity = 16)
        val settings = MutableSharedFlow<AlertSettings>(replay = 1)
        val ticks = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
        val acks = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
        val isRelayConnected = MutableStateFlow(true)
        val isLocalInternet = MutableStateFlow(true)
        @Volatile var now = 1_000_000L
        val latest = MutableStateFlow<AlarmBook?>(null)
        val job = scope.launch {
            alarmBooks(target, telemetry, settings, ticks, acks, isRelayConnected, isLocalInternet) { now }.collect { latest.value = it }
        }

        suspend fun ready() = withTimeout(5.seconds) {
            listOf(telemetry, ticks, acks).forEach { flow -> flow.subscriptionCount.first { it > 0 } }
        }

        suspend fun awaitBook(predicate: (AlarmBook) -> Boolean): AlarmBook =
            withTimeout(5.seconds) { latest.filterNotNull().first(predicate) }
    }

    private fun row(status: RowStatus, timestamp: Long, breached: Boolean? = null) = LocationUpdate(
        deviceId = "T", lat = 32.003, lng = 34.0, accuracy = 5f, batteryLevel = 80, isCharging = true,
        tempCelsius = 30f, status = status, timestamp = timestamp, isHomeBreached = breached
    )

    private fun AlarmBook.breach(): Alarm? = alarms.firstOrNull { it.type == AlarmType.GEOFENCE_BREACH }

    /** ISSUE-DEC2.11-O194: a state alarm, held while the tracker is out, not "(cleared)" by the next row. */
    @Test
    fun `breach is held while outside and ends home again`() = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(AlertSettings())
        watch.ready()

        watch.telemetry.emit(row(RowStatus.GEOFENCE_BREACH, timestamp = 1L, breached = true))
        watch.awaitBook { it.needsSiren }
        watch.telemetry.emit(row(RowStatus.VALID, timestamp = 2L, breached = true))
        watch.now += 60_000L
        watch.ticks.emit(Unit)
        val held = watch.awaitBook { book -> book.breach()?.isActive == true }
        assertEquals(listOf(AlarmType.GEOFENCE_BREACH), held.pending.map { it.type })

        watch.telemetry.emit(row(RowStatus.VALID, timestamp = 3L, breached = false))
        val home = watch.awaitBook { it.breach() == null }
        assertTrue("Ended, not left waiting as cleared", !home.needsSiren)
        watch.job.cancel()
    }

    /** ISSUE-DEC2.11-O194: a backfilled row does not tell the breach, so it does not end it. */
    @Test
    fun `a row without the breach flag keeps the breach`() = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(AlertSettings())
        watch.ready()

        watch.telemetry.emit(row(RowStatus.GEOFENCE_BREACH, timestamp = 1L, breached = true))
        watch.awaitBook { it.needsSiren }
        watch.telemetry.emit(row(RowStatus.VALID, timestamp = 2L, breached = null))
        watch.ticks.emit(Unit)
        watch.now += 1_000L
        watch.ticks.emit(Unit)
        val book = watch.awaitBook { it.breach() != null }
        assertTrue(book.breach()!!.isActive)
        watch.job.cancel()
    }

    /** ISSUE-DEC2.11-O194: acknowledged while still out, the breach sounds again 5 min after the acknowledgement. */
    @Test
    fun `an acknowledged breach is raised again every 5 minutes while outside`() = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(AlertSettings())
        watch.ready()

        watch.telemetry.emit(row(RowStatus.GEOFENCE_BREACH, timestamp = 1L, breached = true))
        watch.awaitBook { it.needsSiren }
        watch.now += 30_000L
        watch.acks.emit(Unit)
        watch.awaitBook { !it.needsSiren }

        watch.now += ALARM_REPEAT_MS
        watch.ticks.emit(Unit)
        val again = watch.awaitBook { it.needsSiren }
        assertEquals("The same breach, its start kept", 1_000_000L, again.breach()!!.raisedAtMs)

        watch.acks.emit(Unit)
        watch.awaitBook { !it.needsSiren }
        watch.telemetry.emit(row(RowStatus.VALID, timestamp = 2L, breached = false))
        watch.awaitBook { it.breach() == null }
        watch.job.cancel()
    }

    /** ISSUE-DEC2.11-O194: the repeat counts from the acknowledgement, and only while the breach holds. */
    @Test
    fun `the repeat counts from the acknowledgement`() {
        val settings = AlertSettings()
        val breach = setOf(AlarmType.GEOFENCE_BREACH)
        val acknowledged = AlarmBook().update(breach, settings, nowMs = 0L).acknowledge(nowMs = 240_000L)
        assertTrue("Not 5 min after the raise", !acknowledged.update(breach, settings, ALARM_REPEAT_MS).needsSiren)
        assertTrue("Not just before", !acknowledged.update(breach, settings, 240_000L + ALARM_REPEAT_MS - 1).needsSiren)
        val again = acknowledged.update(breach, settings, 240_000L + ALARM_REPEAT_MS)
        assertTrue(again.needsSiren)
        assertEquals(0L, again.alarms.single().raisedAtMs)
        assertTrue("Home again: ended", again.update(emptySet(), settings, 600_000L).alarms.isEmpty())
        val tilt = AlarmBook().update(setOf(AlarmType.POWER_DISCONNECTED), settings, 0L).acknowledge(0L)
        assertTrue("No repeat for other alarms", !tilt.update(setOf(AlarmType.POWER_DISCONNECTED), settings, 3_600_000L).needsSiren)
    }

    /** ISSUE-DEC2.11-O194: each repeat is an Events alarm line with its cause, and its acknowledgement is recorded. */
    @Test
    fun `a repeat records the siren with its cause and then its acknowledgement`() {
        val settings = AlertSettings()
        val breach = setOf(AlarmType.GEOFENCE_BREACH)
        val acknowledged = AlarmBook().update(breach, settings, nowMs = 0L).acknowledge(nowMs = 10_000L)
        val still = acknowledged.update(breach, settings, 20_000L)
        assertEquals("Nothing while it waits", emptyList<LoggedEvent>(), alarmEvents(acknowledged, still, 20_000L))
        val again = still.update(breach, settings, 10_000L + ALARM_REPEAT_MS)
        assertEquals(
            listOf(
                PlainEvent(
                    com.jd.core.shared.EventLevel.ALARM, "Geofence boundary breach, again: still outside the home area",
                    kind = AlarmType.GEOFENCE_BREACH.name
                )
            ),
            alarmEvents(still, again, 10_000L + ALARM_REPEAT_MS).map { it.plain() }
        )
        assertEquals("Acknowledged: Geofence boundary breach", acknowledgementEvent(again)?.message)
    }

    /** ISSUE-DEC2.11-O194: a Sensor before Dec2.12 tells no breach flag: its breach waits for the acknowledgement as before. */
    @Test
    fun `a breach from an older Sensor holds until acknowledged`() = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(AlertSettings())
        watch.ready()

        watch.telemetry.emit(row(RowStatus.GEOFENCE_BREACH, timestamp = 1L))
        watch.awaitBook { it.needsSiren }
        watch.now += 60_000L
        // The next row unplugs the charger: its power alarm shows the row was read.
        watch.telemetry.emit(row(RowStatus.VALID, timestamp = 2L).apply { isCharging = false })
        val held = watch.awaitBook { book -> book.alarms.any { it.type == AlarmType.POWER_DISCONNECTED } }
        assertTrue("Still sounding after the next row", held.breach()?.isAcknowledged == false)

        watch.acks.emit(Unit)
        watch.awaitBook { it.breach() == null }
        watch.now += ALARM_REPEAT_MS
        watch.telemetry.emit(row(RowStatus.VALID, timestamp = 3L))
        val after = watch.awaitBook { book -> book.alarms.none { it.type == AlarmType.POWER_DISCONNECTED } }
        assertTrue("No repeat: its end is not known", after.alarms.isEmpty())
        watch.job.cancel()
    }

    @Test
    fun `geofence breach telemetry status raises geofence breach alarm`() = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(AlertSettings())
        watch.ready()

        watch.telemetry.emit(
            LocationUpdate(
                deviceId = "T", lat = 32.003, lng = 34.0, accuracy = 5f, batteryLevel = 80, isCharging = true,
                tempCelsius = 30f, status = RowStatus.GEOFENCE_BREACH
            )
        )

        val book = watch.awaitBook { it.needsSiren }
        assertEquals(listOf(AlarmType.GEOFENCE_BREACH), book.pending.map { it.type })
        watch.job.cancel()
    }
}
