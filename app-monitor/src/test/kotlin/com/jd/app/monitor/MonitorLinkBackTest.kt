package com.jd.app.monitor

import com.jd.core.shared.ACOUSTIC_ALERT_STATUS
import com.jd.core.shared.AlertSettings
import com.jd.core.shared.LocationUpdate
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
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

    private class Watch(scope: kotlinx.coroutines.CoroutineScope) {
        var now = 2_000_000L
        val relay = MutableSharedFlow<LocationUpdate>()
        val ticks = MutableSharedFlow<Unit>()
        val isRelayConnected = MutableStateFlow(true)
        val isLocalInternet = MutableStateFlow(true)
        val latest = MutableStateFlow<AlarmBook?>(null)
        val job = scope.launch {
            alarmBooks(
                target = MutableStateFlow<String?>("T"),
                telemetry = relay,
                settings = MutableStateFlow(AlertSettings()),
                ticks = ticks,
                acknowledgements = emptyFlow(),
                isRelayConnected = isRelayConnected,
                isLocalInternet = isLocalInternet,
                clock = { now }
            ).collect { latest.value = it }
        }

        suspend fun ready() = withTimeout(5.seconds) {
            listOf(relay, ticks).forEach { flow -> flow.subscriptionCount.first { it > 0 } }
        }

        /** Waits for the book an event leads to; [now] must not change meanwhile, so it is evaluated at that time. */
        suspend fun awaitBook(predicate: (AlarmBook) -> Boolean): AlarmBook =
            withTimeout(5.seconds) { latest.filterNotNull().first(predicate) }
    }

    private fun row(sentAtMs: Long, status: String = "VALID") = LocationUpdate(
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
        watch.relay.emit(row(sentAtMs = 1_000L, status = ACOUSTIC_ALERT_STATUS))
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
        assertEquals("No false online while no row came", false, back.isTrackerOnline)

        watch.now = t0 + 7 * 60_000L + 2_000L
        watch.relay.emit(row(sentAtMs = 422_000L))
        assertEquals(emptySet<AlarmType>(), watch.awaitBook { it.isTrackerOnline == true }.active())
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
