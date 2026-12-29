package com.jd.app.monitor

import com.jd.core.shared.RowStatus
import com.jd.core.shared.AlertSettings
import com.jd.core.shared.LocationUpdate
import com.jd.core.shared.SilenceCause
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

/**
 * ISSUE-DEC2.6-O192: the Monitor's own outage (its internet and the relay) raises only its own alarm, and on its
 * return the tracker's silence counts from the link's return, not from the last row heard before the outage.
 */
class MonitorLinkBackTest {

    private val start = 1_000_000L

    private fun reading(at: Long) = TrackerReading(
        receivedAtMs = at, sensorTimeMs = at, batteryLevel = 80, isCharging = true, tempCelsius = 30f,
        lat = 32.0, lng = 34.0, accuracy = 5f
    )

    @Test
    fun aLostInternetHidesTheRelayAlarmItCauses() {
        val later = start + 10 * RELAY_RECONNECT_GRACE_MS
        val bothDown = alarmConditions(
            reading(later), watchingSinceMs = start, nowMs = later, active = emptySet(),
            isRelayConnected = false, relayLostSinceMs = start, isLocalInternet = false
        )
        assertEquals(setOf(AlarmType.LOCAL_INTERNET_OFFLINE), bothDown)
        val relayOnly = alarmConditions(
            reading(later), watchingSinceMs = start, nowMs = later, active = emptySet(),
            isRelayConnected = false, relayLostSinceMs = start, isLocalInternet = true
        )
        assertEquals(setOf(AlarmType.RELAY_DISCONNECTED), relayOnly)
    }

    @Test
    fun theTrackersSilenceCountsFromTheLinksReturn() {
        val lastRow = start
        val linkBack = start + 3 * 60_000L
        fun at(now: Long) = alarmConditions(
            reading(lastRow), watchingSinceMs = start, nowMs = now, active = emptySet(),
            lastSensorAlarmAtMs = lastRow - 60_000L, linkBackAtMs = linkBack
        )
        assertEquals(emptySet<AlarmType>(), at(linkBack))
        assertEquals(emptySet<AlarmType>(), at(linkBack + TRACKER_PRESENT_MS - 1))
        assertEquals(setOf(AlarmType.TRACKER_FORCED_OFFLINE), at(linkBack + TRACKER_PRESENT_MS))
        assertFalse(isTrackerHeard(reading(lastRow), start, linkBack, null))
        assertTrue(isTrackerHeard(reading(lastRow), start, linkBack, null, linkBack))
    }

    /** ISSUE-DEC13.0-O232: the overnight case of 2026-12-12, a forced silence and the Monitor's own link blinking. */
    @Test
    fun aRaisedTrackerAlarmOutlastsABlinkOfTheMonitorsOwnLink() {
        val lastRow = start
        val now = start + 10 * 60 * 60_000L
        val forced = setOf(AlarmType.TRACKER_FORCED_OFFLINE)
        fun at(nowMs: Long, relay: Boolean = true, internet: Boolean = true, linkBack: Long? = null, active: Set<AlarmType> = forced) =
            alarmConditions(
                reading(lastRow), watchingSinceMs = start, nowMs = nowMs, active = active,
                isRelayConnected = relay, hasRelayConnected = true, relayLostSinceMs = nowMs, isLocalInternet = internet,
                silenceCause = SilenceCause.AIRPLANE_MODE, linkBackAtMs = linkBack
            )
        assertEquals("Relay lost, inside its grace", forced, at(now, relay = false))
        assertEquals("Internet lost", forced + AlarmType.LOCAL_INTERNET_OFFLINE, at(now, internet = false))
        assertEquals("Link just back", forced, at(now, linkBack = now))
        assertEquals("Not raised by a blink", emptySet<AlarmType>(), at(now, relay = false, active = emptySet()))

        val plain = setOf(AlarmType.TRACKER_OFFLINE)
        val withoutNotice = alarmConditions(
            reading(lastRow), watchingSinceMs = start, nowMs = now, active = plain, linkBackAtMs = now
        )
        assertEquals("Kept through the link's grace without a notice too", plain, withoutNotice)
        val rowHeard = alarmConditions(
            reading(now), watchingSinceMs = start, nowMs = now, active = plain, linkBackAtMs = now
        )
        assertEquals("A row ends it", emptySet<AlarmType>(), rowHeard)
    }

    @Test
    fun anAcknowledgedTrackerAlarmIsNeitherEndedNorRaisedAgainByARelayBlink() = runBlocking {
        val watch = Watch(this)
        watch.ready()
        val t0 = watch.now
        watch.relay.emit(row(sentAtMs = 1_000L))
        watch.awaitBook { it.isTrackerOnline == true }
        watch.now = t0 + TRACKER_PRESENT_MS
        watch.ticks.emit(Unit)
        watch.awaitBook { AlarmType.TRACKER_OFFLINE in it.active() }
        watch.acknowledge.emit(Unit)
        val acknowledged = watch.awaitBook { it.pending.isEmpty() && it.alarms.isNotEmpty() }
        val alarms = acknowledged.alarms
        val since = watch.history.size

        // The relay drops for 5 s, inside its grace, then the Monitor waits the link's grace and past it; all before
        // the alarm's 5 min repeat.
        val blink = t0 + 2 * 60_000L
        watch.now = blink
        watch.isRelayConnected.value = false
        watch.settle()
        watch.ticks.emit(Unit)
        watch.settle()
        watch.now = blink + 5_000L
        watch.isRelayConnected.value = true
        watch.settle()
        for (afterMs in listOf(1_000L, TRACKER_PRESENT_MS, TRACKER_PRESENT_MS + 1_000L)) {
            watch.now = blink + 5_000L + afterMs
            watch.ticks.emit(Unit)
            watch.settle()
        }

        val books = listOf(acknowledged) + watch.history.drop(since)
        books.forEach { assertEquals("The same alarm, still acknowledged", alarms, it.alarms) }
        books.zipWithNext().forEach { (before, after) ->
            assertEquals("No end, no new raise", emptyList<LoggedEvent>(), alarmEvents(before, after, watch.now))
        }
        watch.job.cancel()
    }

    private class Watch(scope: kotlinx.coroutines.CoroutineScope) {
        var now = 2_000_000L
        val relay = MutableSharedFlow<LocationUpdate>()
        val ticks = MutableSharedFlow<Unit>()
        val acknowledge = MutableSharedFlow<Unit>()
        val isRelayConnected = MutableStateFlow(true)
        val isLocalInternet = MutableStateFlow(true)
        val latest = MutableStateFlow<AlarmBook?>(null)
        val history = mutableListOf<AlarmBook>()
        val job = scope.launch {
            alarmBooks(
                target = MutableStateFlow<String?>("T"),
                telemetry = relay,
                settings = MutableStateFlow(AlertSettings()),
                ticks = ticks,
                acknowledgements = acknowledge,
                isRelayConnected = isRelayConnected,
                isLocalInternet = isLocalInternet,
                clock = { now }
            ).collect { history += it; latest.value = it }
        }

        /** Lets the single test thread evaluate everything sent so far. */
        suspend fun settle() = kotlinx.coroutines.delay(100)

        suspend fun ready() = withTimeout(5.seconds) {
            listOf(relay, ticks, acknowledge).forEach { flow -> flow.subscriptionCount.first { it > 0 } }
        }

        /** Waits for the book an event leads to; [now] must not change meanwhile, so it is evaluated at that time. */
        suspend fun awaitBook(predicate: (AlarmBook) -> Boolean): AlarmBook =
            withTimeout(5.seconds) { latest.filterNotNull().first(predicate) }
    }

    private fun row(sentAtMs: Long, status: RowStatus = RowStatus.VALID) = LocationUpdate(
        deviceId = "T", lat = 32.0, lng = 34.0, accuracy = 5f, batteryLevel = 80, isCharging = true,
        tempCelsius = 30f, status = status, timestamp = sentAtMs
    )

    private fun AlarmBook.active() = alarms.filter { it.isActive }.mapTo(HashSet()) { it.type }

    /** The field case of 2026-12-02: a Sensor alarm, the Monitor's own outage, the relay back a minute after the internet. */
    @Test
    fun theMonitorsOwnOutageRaisesNoTrackerAlarmOnItsReturn() = runBlocking {
        val watch = Watch(this)
        watch.ready()
        val t0 = watch.now
        watch.relay.emit(row(sentAtMs = 1_000L, status = RowStatus.ACOUSTIC_ALERT))
        watch.now = t0 + 3 * 60_000L
        watch.relay.emit(row(sentAtMs = 181_000L))
        watch.awaitBook { it.isTrackerOnline == true && it.active().isEmpty() }
        watch.isLocalInternet.value = false
        watch.isRelayConnected.value = false
        assertEquals(
            "Both down: only the internet alarm",
            setOf(AlarmType.LOCAL_INTERNET_OFFLINE),
            watch.awaitBook { AlarmType.LOCAL_INTERNET_OFFLINE in it.active() }.active()
        )

        val internetBack = t0 + 6 * 60_000L
        watch.now = internetBack
        watch.isLocalInternet.value = true
        assertEquals(
            "The relay's grace starts when the internet returns",
            emptySet<AlarmType>(),
            watch.awaitBook { AlarmType.LOCAL_INTERNET_OFFLINE !in it.active() }.active()
        )
        watch.now = internetBack + RELAY_RECONNECT_GRACE_MS
        watch.ticks.emit(Unit)
        val relayLost = watch.awaitBook { AlarmType.RELAY_DISCONNECTED in it.active() }
        assertEquals(internetBack + RELAY_RECONNECT_GRACE_MS, relayLost.alarms.single { it.type == AlarmType.RELAY_DISCONNECTED }.raisedAtMs)
        watch.now = t0 + 7 * 60_000L
        watch.isRelayConnected.value = true
        val back = watch.awaitBook { AlarmType.RELAY_DISCONNECTED !in it.active() }
        assertEquals("No tracker alarm on the link's return", emptySet<AlarmType>(), back.active())
        // ISSUE-DEC23.14-O281: the tracker's state was hidden by the Monitor's own outage, so it is kept, not set offline.
        assertEquals("The last known state kept while no row came", true, back.isTrackerOnline)

        watch.now = t0 + 7 * 60_000L + 2_000L
        watch.relay.emit(row(sentAtMs = 422_000L))
        assertEquals(emptySet<AlarmType>(), watch.awaitBook { it.isTrackerOnline == true }.active())
        watch.job.cancel()
    }

    /**
     * ISSUE-DEC23.14-O281, the S21FE's airplane mode of 2026-12-23: 90 s with its own link down wrote "Sensor offline"
     * after 35 s, a state the Monitor could not know. Now the Events get no Sensor line at all while it holds, and the
     * line comes only for a silence counted after the link's return.
     */
    @Test
    fun theMonitorsOwnOutageWritesNoSensorOfflineLine() = runBlocking {
        val watch = Watch(this)
        watch.ready()
        val t0 = watch.now
        watch.relay.emit(row(sentAtMs = 1_000L))
        val online = watch.awaitBook { it.isTrackerOnline == true }
        val since = watch.history.size
        watch.isLocalInternet.value = false
        watch.isRelayConnected.value = false
        watch.settle()
        for (afterMs in listOf(TRACKER_PRESENT_MS, 90_000L)) {
            watch.now = t0 + afterMs
            watch.ticks.emit(Unit)
            watch.settle()
        }
        val linkBack = t0 + 90_000L
        watch.isLocalInternet.value = true
        watch.isRelayConnected.value = true
        watch.settle()
        watch.now = linkBack + TRACKER_PRESENT_MS - 1
        watch.ticks.emit(Unit)
        watch.settle()
        val books = listOf(online) + watch.history.drop(since)
        books.forEach { assertEquals("Kept online through the outage and the link's grace", true, it.isTrackerOnline) }
        val sensorLines = books.zipWithNext().flatMap { (before, after) -> alarmEvents(before, after, watch.now) }
            .filter { it.text?.key == com.jd.core.shared.UserTextKey.SENSOR_OFFLINE.name }
        assertEquals("No Sensor offline line", emptyList<LoggedEvent>(), sensorLines)

        watch.now = linkBack + TRACKER_PRESENT_MS
        watch.ticks.emit(Unit)
        val silent = watch.awaitBook { it.isTrackerOnline == false }
        assertTrue("Then the silence counts", AlarmType.TRACKER_OFFLINE in silent.active())
        watch.job.cancel()
    }

    @Test
    fun aTrackerStillSilentAfterTheLinksReturnIsAlarmedAfterTheUsualWait() = runBlocking {
        val watch = Watch(this)
        watch.ready()
        val t0 = watch.now
        watch.relay.emit(row(sentAtMs = 1_000L))
        watch.awaitBook { it.isTrackerOnline == true }
        watch.isLocalInternet.value = false
        watch.awaitBook { AlarmType.LOCAL_INTERNET_OFFLINE in it.active() }
        val linkBack = t0 + 5 * 60_000L
        watch.now = linkBack
        watch.isLocalInternet.value = true
        val back = watch.awaitBook { AlarmType.LOCAL_INTERNET_OFFLINE !in it.active() }
        assertEquals(emptySet<AlarmType>(), back.active())

        watch.now = linkBack + TRACKER_PRESENT_MS
        watch.ticks.emit(Unit)
        val silent = watch.awaitBook { AlarmType.TRACKER_OFFLINE in it.active() }
        assertEquals(linkBack + TRACKER_PRESENT_MS, silent.alarms.single { it.type == AlarmType.TRACKER_OFFLINE }.raisedAtMs)
        watch.job.cancel()
    }
}
