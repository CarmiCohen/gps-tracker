package com.jd.app.monitor

import com.jd.core.shared.AlertSettings
import com.jd.core.shared.RowStatus
import com.jd.core.shared.LocationUpdate
import com.jd.core.shared.UserTextKey
import com.jd.core.shared.durationText
import com.jd.core.shared.userText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * ISSUE-DEC27.16-O353: the rows the Sensor held while the relay was away arrive in a burst when it is back. Each is
 * judged at the time it was taken, arrival less its age: a state that began and ended in the backlog raises nothing,
 * one still holding is raised by the first fresh row, the offline alarm stays as raised until then, an alarm a
 * backlog row ends ended at that row's time, and an event alarm in it is raised once, with the siren, at its own time.
 */
class BacklogAlarmTest {

    private val minute = 60_000L

    private class Watch(scope: CoroutineScope) {
        val target = MutableStateFlow<String?>("T")
        val telemetry = MutableSharedFlow<LocationUpdate>(extraBufferCapacity = 64)
        val settings = MutableSharedFlow<AlertSettings>(replay = 1)
        val ticks = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
        val acks = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
        @Volatile var now = 100 * 60_000L
        val books = MutableStateFlow(listOf<AlarmBook>())
        val job = scope.launch {
            alarmBooks(target, telemetry, settings, ticks, acks, MutableStateFlow(true), MutableStateFlow(true)) { now }
                .collect { book -> books.update { it + book } }
        }

        suspend fun ready() = withTimeout(5.seconds) {
            settings.emit(AlertSettings())
            listOf(telemetry, ticks, acks).forEach { flow -> flow.subscriptionCount.first { it > 0 } }
        }

        suspend fun awaitBook(predicate: (AlarmBook) -> Boolean): AlarmBook =
            withTimeout(5.seconds) { books.first { it.any(predicate) }.last(predicate) }

        suspend fun booksAfter(send: suspend () -> Unit): List<AlarmBook> {
            val from = books.value.size
            send()
            delay(200.milliseconds)
            return books.value.drop(from)
        }

        /** A row taken at [takenAtMs] on a Sensor clock equal to this Monitor's, arriving now. */
        fun row(takenAtMs: Long, plugged: Boolean = true, status: RowStatus = RowStatus.VALID) = LocationUpdate(
            deviceId = "T", lat = 32.0, lng = 34.0, accuracy = 5f, batteryLevel = 80, isCharging = plugged,
            isPluggedIn = plugged, tempCelsius = 30f, timestamp = takenAtMs, status = status, ageMs = now - takenAtMs
        )

        /** The Sensor heard live, then silent until the offline alarm holds. */
        suspend fun goOffline(plugged: Boolean = true): Long {
            val lastLiveMs = now
            telemetry.emit(row(now, plugged))
            delay(100.milliseconds)
            now += 10 * 60_000L
            ticks.emit(Unit)
            awaitBook { AlarmType.TRACKER_OFFLINE in it.conditions }
            return lastLiveMs
        }
    }

    private fun events(books: List<AlarmBook>, nowMs: Long) = books.zipWithNext().flatMap { (a, b) -> alarmEvents(a, b, nowMs) }

    @Test
    fun aRowIsPlacedAtItsArrivalLessItsAge() {
        val reading = LocationUpdate(deviceId = "T", timestamp = 5L, ageMs = 60_000L).toTrackerReading(1_000_000L)
        assertEquals(940_000L, reading.receivedAtMs)
        assertTrue(reading.isBacklog)
        assertFalse(LocationUpdate(ageMs = TRACKER_PRESENT_MS - 1).toTrackerReading(1_000_000L).isBacklog)
        assertFalse(LocationUpdate().toTrackerReading(1_000_000L).isBacklog)
    }

    @Test
    fun aPowerLossThatBeganAndEndedInTheBacklogRaisesNothing() = runBlocking {
        val watch = Watch(this)
        watch.ready()
        val wentOfflineMs = watch.goOffline()

        val books = watch.booksAfter {
            watch.telemetry.emit(watch.row(wentOfflineMs + 2 * minute, plugged = false))
            watch.telemetry.emit(watch.row(wentOfflineMs + 5 * minute, plugged = true))
        }
        assertTrue(books.none { book -> book.alarms.any { it.type == AlarmType.POWER_DISCONNECTED } })
        assertTrue("No siren start for it", books.zipWithNext().none { (a, b) -> b.newlySoundingTypes(a).isNotEmpty() })
        watch.job.cancel()
    }

    @Test
    fun aStateStillHoldingIsRaisedByTheFirstFreshRow() = runBlocking {
        val watch = Watch(this)
        watch.ready()
        val wentOfflineMs = watch.goOffline()

        val backlog = watch.booksAfter { watch.telemetry.emit(watch.row(wentOfflineMs + 2 * minute, plugged = false)) }
        assertTrue(backlog.none { book -> book.alarms.any { it.type == AlarmType.POWER_DISCONNECTED } })

        watch.telemetry.emit(watch.row(watch.now, plugged = false))
        val book = watch.awaitBook { AlarmType.POWER_DISCONNECTED in it.conditions }
        assertTrue(book.needsSiren)
        assertFalse("Heard again", AlarmType.TRACKER_OFFLINE in book.conditions)
        watch.job.cancel()
    }

    @Test
    fun aLiftInTheBacklogSoundsOnceAtItsOwnTimeAndTheOfflineAlarmStaysAsRaised() = runBlocking {
        val watch = Watch(this)
        watch.ready()
        val wentOfflineMs = watch.goOffline()
        val offline = watch.books.value.last().alarms.single { it.type == AlarmType.TRACKER_OFFLINE }
        val liftAtMs = wentOfflineMs + 6 * minute

        val books = watch.booksAfter {
            watch.telemetry.emit(watch.row(wentOfflineMs + 5 * minute))
            watch.telemetry.emit(watch.row(liftAtMs, status = RowStatus.LIFT_ALERT))
            watch.telemetry.emit(watch.row(liftAtMs + 30_000L))
            watch.telemetry.emit(watch.row(liftAtMs + minute, status = RowStatus.LIFT_ALERT)) // A second incident.
            watch.telemetry.emit(watch.row(liftAtMs + 2 * minute))
        }
        val lifts = books.flatMap { book -> book.alarms.filter { it.type == AlarmType.LIFT_ALERT } }.distinctBy { it.raisedAtMs }
        assertEquals("Raised once", 1, lifts.size)
        val lift = lifts.single()
        assertEquals(AlarmSince(liftAtMs, isWhileOffline = true), lift.since)
        assertEquals(liftAtMs, lift.sinceMs)
        assertTrue(books.last().sounding.any { it.type == AlarmType.LIFT_ALERT })
        books.forEach { book ->
            assertEquals("Neither flipped to forced nor raised anew", offline, book.alarms.single { it.type in TRACKER_UNHEARD_ALARMS })
        }

        val raisedLine = events(watch.books.value, watch.now)
            .single { it.kind == AlarmType.LIFT_ALERT.name && it.level == com.jd.core.shared.EventLevel.ALARM }
        val time = clockSecondsText(liftAtMs)
        assertEquals("Sensor lifted at $time, while the Sensor was offline", raisedLine.message)
        val screen = lift.descriptionText("T")
        assertEquals(UserTextKey.ALARM_WHILE_OFFLINE.name, screen.key)
        assertTrue(screen.message(), screen.message().endsWith("at $time, while the Sensor was offline"))

        val heard = watch.booksAfter { watch.telemetry.emit(watch.row(watch.now)) }.last()
        assertFalse(AlarmType.TRACKER_OFFLINE in heard.conditions)
        assertTrue(heard.pending.any { it.type == AlarmType.LIFT_ALERT })
        watch.job.cancel()
    }

    @Test
    fun aPowerLossEndedInTheBacklogEndsAtItsRowsTime() = runBlocking {
        val watch = Watch(this)
        watch.ready()
        val unpluggedAtMs = watch.goOffline(plugged = false)
        assertTrue(AlarmType.POWER_DISCONNECTED in watch.books.value.last().conditions)

        val books = watch.booksAfter { watch.telemetry.emit(watch.row(unpluggedAtMs + 2 * minute, plugged = true)) }
        assertFalse(AlarmType.POWER_DISCONNECTED in books.last().conditions)
        assertTrue("Still offline until a fresh row", AlarmType.TRACKER_OFFLINE in books.last().conditions)
        val ended = events(watch.books.value, watch.now).single { it.kind == AlarmType.POWER_DISCONNECTED.name && it.level == com.jd.core.shared.EventLevel.DETAIL }
        assertEquals(userText(UserTextKey.ALARM_ENDED_FOR, AlarmType.POWER_DISCONNECTED.titleKey, durationText(2 * minute)), ended.text)
        assertEquals(unpluggedAtMs + 2 * minute, ended.atMs)
        watch.job.cancel()
    }
}
