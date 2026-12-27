package com.jd.app.monitor

import com.jd.core.network.SensorSilence
import com.jd.core.shared.ACOUSTIC_ALERT_STATUS
import com.jd.core.shared.AlertSettings
import com.jd.core.shared.EventLevel
import com.jd.core.shared.GEOFENCE_BREACH_STATUS
import com.jd.core.shared.LIFT_ALERT_STATUS
import com.jd.core.shared.LocationUpdate
import com.jd.core.shared.UserTextKey
import com.jd.core.shared.userText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Chapter 180 (ISSUE-NOV10.8-O86): an alarm row that arrives by push raises its alarm at once, and the same row
 * arriving later by the relay connection, behind older rows, does not raise it again.
 * Chapter 181: the relay's pushed notice that the tracker went silent raises the tracker-offline alarm at once, and
 * holds it until a newer row than the notice's last one arrives.
 */
class PushedAlarmTest {

    /** The alarm book fed as [MonitorAlarmEngine] feeds it: the relay connection merged with the pushed rows. */
    private class Watch(scope: CoroutineScope, val pushed: PushedRows = PushedRows()) {
        val relay = MutableSharedFlow<LocationUpdate>(extraBufferCapacity = 16)
        val settings = MutableSharedFlow<AlertSettings>(replay = 1)
        val acks = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
        @Volatile var now = 1_000_000L
        val books = CopyOnWriteArrayList<AlarmBook>()
        val latest = MutableStateFlow<AlarmBook?>(null)
        val job = scope.launch {
            alarmBooks(
                target = MutableStateFlow<String?>("T"),
                telemetry = merge(relay, pushed.fresh { now }),
                silences = pushed.freshSilences { now },
                settings = settings,
                ticks = emptyFlow(),
                acknowledgements = acks,
                clock = { now }
            ).collect {
                books += it
                latest.value = it
            }
        }

        suspend fun ready() = withTimeout(5.seconds) {
            listOf(relay, acks).forEach { flow -> flow.subscriptionCount.first { it > 0 } }
        }

        fun push(row: LocationUpdate) = pushed.offer(row, now)

        /** The relay's notice that the tracker sent nothing after its row sent at [lastSentAtMs]. */
        fun pushSilence(lastSentAtMs: Long) = pushed.offerSilence(SensorSilence("T", lastSentAtMs, 1L, 35_000L), now)

        suspend fun awaitBook(predicate: (AlarmBook) -> Boolean): AlarmBook =
            withTimeout(5.seconds) { latest.filterNotNull().first(predicate) }

        /** How many times the book showed an unacknowledged noise alarm. */
        fun noiseAlarmBooks() = books.count { book -> book.pending.any { it.type == AlarmType.ACOUSTIC_ALERT } }

        /** How many times the book showed the tracker offline. */
        fun offlineBooks() = books.count { book -> book.alarms.any { it.type == AlarmType.TRACKER_OFFLINE } }
    }

    private fun AlarmBook.isOffline() = alarms.any { it.type in OFFLINE_ALARMS && it.isActive }

    private val OFFLINE_ALARMS = setOf(AlarmType.TRACKER_OFFLINE, AlarmType.TRACKER_FORCED_OFFLINE)

    private fun row(status: String, sentAtMs: Long) = LocationUpdate(
        deviceId = "T", lat = 32.0, lng = 34.0, accuracy = 5f, batteryLevel = 80, isCharging = true,
        tempCelsius = 30f, status = status, timestamp = sentAtMs
    )

    private val earlier = row("VALID", sentAtMs = 1_000L)
    private val alarm = row(ACOUSTIC_ALERT_STATUS, sentAtMs = 2_000L)
    private val later = row("VALID", sentAtMs = 3_000L)
    private val breach = row(GEOFENCE_BREACH_STATUS, sentAtMs = 4_000L)

    @Test
    fun `a pushed alarm row raises its alarm before the relay delivers it`() = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(AlertSettings())
        watch.ready()

        watch.push(alarm)

        val book = watch.awaitBook { it.needsSiren }
        assertEquals(listOf(AlarmType.ACOUSTIC_ALERT), book.pending.map { it.type })
        watch.job.cancel()
    }

    @Test
    fun `the late relay rows do not raise an acknowledged pushed alarm again`() = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(AlertSettings())
        watch.ready()

        watch.push(alarm)
        watch.awaitBook { it.needsSiren }
        watch.acks.emit(Unit)
        watch.awaitBook { book -> book.alarms.any { it.isAcknowledged && it.isActive } }

        // The delayed connection now delivers what it held back: an older row, the alarm row itself, then newer rows.
        watch.now += 2_000L
        watch.relay.emit(earlier)
        watch.relay.emit(alarm.copy())
        watch.relay.emit(later)
        watch.relay.emit(breach)

        val book = watch.awaitBook { it.needsSiren }
        assertEquals("The newer row cleared the acknowledged noise alarm", listOf(AlarmType.GEOFENCE_BREACH), book.alarms.map { it.type })
        assertEquals("The noise alarm was raised once, by the push", 1, watch.noiseAlarmBooks())
        watch.job.cancel()
    }

    /**
     * ISSUE-DEC26.3-O333: the relay connection lost the alarm row and delivered the next one; the alarm's pushed copy,
     * older than the row already read, still raises it, with its Events line and its detail.
     */
    @Test
    fun `an alarm row read after a newer row still raises its alarm`() = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(AlertSettings())
        watch.ready()
        watch.relay.emit(earlier)
        watch.relay.emit(later)
        val before = watch.awaitBook { it.trackerHeardAtMs != null }

        val detail = userText(UserTextKey.LIFT_DETAIL_ACCELEROMETER, 39, 1.0)
        watch.push(row(LIFT_ALERT_STATUS, sentAtMs = 2_000L).apply { alertDetail = detail })

        val book = watch.awaitBook { it.needsSiren }
        val lift = book.pending.single()
        assertEquals(AlarmType.LIFT_ALERT, lift.type)
        assertEquals(detail, lift.detail)
        val line = alarmEvents(before, book, watch.now).single { it.kind == AlarmType.LIFT_ALERT.name }
        assertEquals(EventLevel.ALARM, line.level)

        // The next row ends the row's condition; the event alarm waits for its acknowledgement as usual.
        watch.relay.emit(breach)
        val after = watch.awaitBook { book -> book.pending.any { it.type == AlarmType.GEOFENCE_BREACH } }
        assertTrue(after.pending.any { it.type == AlarmType.LIFT_ALERT && !it.isActive })
        watch.job.cancel()
    }

    /** ISSUE-DEC26.3-O333: a late copy of an alarm row the Monitor already read raises nothing again. */
    @Test
    fun `a late copy of an alarm row already read raises nothing`() = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(AlertSettings())
        watch.ready()
        val lift = row(LIFT_ALERT_STATUS, sentAtMs = 2_000L)
        watch.relay.emit(lift)
        watch.awaitBook { it.needsSiren }
        watch.acks.emit(Unit)
        watch.relay.emit(later)
        watch.awaitBook { book -> book.alarms.isEmpty() }
        val seen = watch.books.size

        watch.push(lift.copy())
        watch.relay.emit(breach)
        watch.awaitBook { book -> book.pending.any { it.type == AlarmType.GEOFENCE_BREACH } }

        assertFalse(watch.books.drop(seen).any { book -> book.alarms.any { it.type == AlarmType.LIFT_ALERT } })
        watch.job.cancel()
    }

    /** ISSUE-DEC26.3-O333: a late row of a state alarm raises nothing; the newer row tells that state. */
    @Test
    fun `a late breach row raises nothing once a newer row is home`() = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(AlertSettings())
        watch.ready()
        watch.relay.emit(later.copy(isHomeBreached = false))
        watch.awaitBook { it.trackerHeardAtMs != null }

        watch.push(row(GEOFENCE_BREACH_STATUS, sentAtMs = 2_000L).apply { isHomeBreached = true })
        watch.relay.emit(row("VALID", sentAtMs = 5_000L).apply { isCharging = false })
        watch.awaitBook { book -> book.pending.any { it.type == AlarmType.POWER_DISCONNECTED } }

        assertFalse(watch.books.any { book -> book.alarms.any { it.type == AlarmType.GEOFENCE_BREACH } })
        watch.job.cancel()
    }

    @Test
    fun `a push that found the session dead is raised once the engine starts`() = runBlocking {
        val pushed = PushedRows()
        pushed.offer(alarm, receivedAtMs = 1_000_000L)

        val watch = Watch(this, pushed)
        watch.now = 1_003_000L // The service and the engine took three seconds to start.
        watch.settings.emit(AlertSettings())

        val book = watch.awaitBook { it.needsSiren }
        assertEquals(listOf(AlarmType.ACOUSTIC_ALERT), book.pending.map { it.type })
        watch.job.cancel()
    }

    @Test
    fun `the relay's silence notice raises the tracker offline at once`() = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(AlertSettings())
        watch.ready()
        watch.relay.emit(earlier)

        watch.pushSilence(lastSentAtMs = earlier.timestamp)

        val book = watch.awaitBook { it.needsSiren }
        assertEquals("Well before the Monitor's own 35 s", listOf(AlarmType.TRACKER_OFFLINE), book.pending.map { it.type })
        watch.job.cancel()
    }

    @Test
    fun `the silence holds through the relay's replay of the last row and ends with a newer row`() = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(AlertSettings())
        watch.ready()
        watch.relay.emit(earlier)
        watch.pushSilence(lastSentAtMs = earlier.timestamp)
        watch.awaitBook { it.needsSiren }
        watch.acks.emit(Unit)
        watch.awaitBook { book -> book.alarms.any { it.isAcknowledged && it.isActive } }

        // On joining, the relay replays the last row it had; here it carries an alarm, to show it was taken.
        watch.relay.emit(earlier.copy(status = ACOUSTIC_ALERT_STATUS))
        val replayed = watch.awaitBook { it.needsSiren }
        // The tracker's last row was an alarm, so its silence is now a forced disconnection (ISSUE-NOV22.10-O137).
        assertEquals(listOf(AlarmType.TRACKER_FORCED_OFFLINE, AlarmType.ACOUSTIC_ALERT), replayed.pending.map { it.type })
        assertTrue("The replayed row is not news from the tracker", replayed.isOffline())

        watch.relay.emit(later)
        watch.awaitBook { !it.isOffline() }
        watch.job.cancel()
    }

    @Test
    fun `a silence notice about rows the Monitor has already outrun is ignored`() = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(AlertSettings())
        watch.ready()
        watch.relay.emit(later.copy(status = ACOUSTIC_ALERT_STATUS))
        watch.awaitBook { it.needsSiren }

        watch.pushSilence(lastSentAtMs = earlier.timestamp) // Late: the tracker was heard again since.
        watch.relay.emit(breach)
        watch.awaitBook { book -> book.pending.any { it.type == AlarmType.GEOFENCE_BREACH } }
        delay(200.milliseconds) // Gives a wrongly taken notice the time to show.

        assertEquals(0, watch.offlineBooks())
        watch.job.cancel()
    }

    @Test
    fun `a push that waited too long for the engine is not raised`() = runBlocking {
        val pushed = PushedRows()
        pushed.offer(alarm, receivedAtMs = 1_000_000L)

        val watch = Watch(this, pushed)
        watch.now = 1_000_000L + PUSHED_ROW_FRESH_MS + 1
        watch.settings.emit(AlertSettings())
        watch.ready()
        watch.relay.emit(breach)

        val book = watch.awaitBook { it.needsSiren }
        assertEquals(listOf(AlarmType.GEOFENCE_BREACH), book.pending.map { it.type })
        assertEquals(0, watch.noiseAlarmBooks())
        watch.job.cancel()
    }
}
