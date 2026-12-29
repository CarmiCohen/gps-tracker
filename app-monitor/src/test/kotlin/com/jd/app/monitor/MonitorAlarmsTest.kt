package com.jd.app.monitor

import com.jd.core.shared.AlertSettings
import com.jd.core.shared.HIGH_TEMPERATURE_ABOVE
import com.jd.core.shared.LOW_BATTERY_BELOW
import com.jd.core.shared.LocationUpdate
import com.jd.core.shared.RowStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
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

/** Verifies Chapter 129.1 to 129.3: when the Monitor alarms are raised, kept, acknowledged, and dropped (ISSUE-NOV5.2-O11). */
class MonitorAlarmsTest {

    private val start = 1_000_000L
    /** Every alarm switched on, the Monitor's own link alarms too (off by default, ISSUE-DEC29.3-O369). */
    private val settings = AlertSettings(localInternet = true, relayConnection = true)

    private fun reading(
        at: Long = start,
        battery: Int? = 80,
        charging: Boolean = true,
        temp: Float? = 30f,
        sensorTime: Long = at,
        lat: Double = 37.7749,
        lng: Double = -122.4194,
        accuracy: Float = 10f,
        status: RowStatus = RowStatus.VALID
    ) = TrackerReading(
        receivedAtMs = at,
        sensorTimeMs = sensorTime,
        batteryLevel = battery,
        isCharging = charging,
        tempCelsius = temp,
        lat = lat,
        lng = lng,
        accuracy = accuracy,
        status = status
    )

    private fun conditions(reading: TrackerReading?, now: Long = start, active: Set<AlarmType> = emptySet()) =
        alarmConditions(reading, watchingSinceMs = start, nowMs = now, active = active)

    // 129.1 Conditions

    @Test
    fun aHealthyTrackerHoldsNoCondition() {
        assertEquals(emptySet<AlarmType>(), conditions(reading()))
    }

    @Test
    fun offlineCountsFromTheLastUpdateAndFromTheStartWhenNothingWasHeard() {
        assertEquals(emptySet<AlarmType>(), conditions(null, now = start + TRACKER_PRESENT_MS - 1))
        assertEquals(setOf(AlarmType.TRACKER_OFFLINE), conditions(null, now = start + TRACKER_PRESENT_MS))
        assertEquals(setOf(AlarmType.TRACKER_OFFLINE), conditions(reading(at = start), now = start + TRACKER_PRESENT_MS))
        assertEquals(emptySet<AlarmType>(), conditions(reading(at = start + 10_000), now = start + TRACKER_PRESENT_MS))
    }

    /** Chapter 214 (ISSUE-NOV17.15-O114): a held battery on a charger is not a cut cable; older rows still use charging. */
    @Test
    fun powerFollowsThePluggedInFlagAndFallsBackToCharging() {
        val power = setOf(AlarmType.POWER_DISCONNECTED)
        assertEquals(emptySet<AlarmType>(), conditions(reading(charging = false).copy(isPluggedIn = true)))
        assertEquals(power, conditions(reading(charging = false).copy(isPluggedIn = false)))
        assertEquals(power, conditions(reading(charging = true).copy(isPluggedIn = false)))
        assertEquals(power, conditions(reading(charging = false)))
        assertEquals(emptySet<AlarmType>(), conditions(reading(charging = true)))
    }

    @Test
    fun powerBatteryAndTemperatureFollowTheirLimits() {
        assertEquals(setOf(AlarmType.POWER_DISCONNECTED), conditions(reading(charging = false)))
        assertEquals(setOf(AlarmType.LOW_BATTERY), conditions(reading(battery = LOW_BATTERY_BELOW - 1)))
        assertEquals(emptySet<AlarmType>(), conditions(reading(battery = LOW_BATTERY_BELOW)))
        assertEquals(setOf(AlarmType.HIGH_TEMPERATURE), conditions(reading(temp = 46.1f)))
        assertEquals(emptySet<AlarmType>(), conditions(reading(temp = HIGH_TEMPERATURE_ABOVE)))
    }

    /** Chapter 249 (SIMP-NOV17.7-S1): a battery or temperature not known raises nothing; a freezing tracker is no alarm. */
    @Test
    fun unknownBatteryAndTemperatureRaiseNothing() {
        assertEquals(emptySet<AlarmType>(), conditions(reading(battery = null, temp = null)))
        assertEquals(emptySet<AlarmType>(), conditions(reading(temp = -1f)))
        assertEquals(setOf(AlarmType.LOW_BATTERY), conditions(reading(battery = 0, temp = -10f)))
    }

    @Test
    fun aRaisedConditionNeedsAMarginToClear() {
        val low = setOf(AlarmType.LOW_BATTERY)
        assertEquals(low, conditions(reading(battery = 21), active = low))
        assertEquals(emptySet<AlarmType>(), conditions(reading(battery = 22), active = low))

        val hot = setOf(AlarmType.HIGH_TEMPERATURE)
        assertEquals(hot, conditions(reading(temp = 45f), active = hot))
        assertEquals(emptySet<AlarmType>(), conditions(reading(temp = 44f), active = hot))
    }

    @Test
    fun aLateUpdateDoesNotReplaceANewerOne() {
        val newer = reading(sensorTime = 2_000, charging = true)
        val late = reading(sensorTime = 1_000, charging = false)

        assertEquals(newer, newerReading(newer, late))
        assertEquals(newer, newerReading(late, newer))
        assertEquals(late, newerReading(null, late))
    }

    // 129.2 The alarm book

    private val power = setOf(AlarmType.POWER_DISCONNECTED)

    @Test
    fun anAlarmIsRaisedOnceAndSoundsUntilAcknowledged() {
        val raised = AlarmBook().update(power, settings, start)
        val again = raised.update(power, settings, start + 1_000)

        assertEquals(1, again.alarms.size)
        assertEquals(start, again.alarms.single().raisedAtMs)
        assertTrue(again.needsSiren)

        val acknowledged = again.acknowledge()
        assertFalse(acknowledged.needsSiren)
        assertFalse(acknowledged.update(power, settings, start + 2_000).needsSiren)
    }

    @Test
    fun anUnacknowledgedEventAlarmStaysAfterItsConditionClears() {
        val tilt = setOf(AlarmType.TILT_ALERT)
        val cleared = AlarmBook().update(tilt, settings, start).update(emptySet(), settings, start + 1_000)

        assertTrue(cleared.needsSiren)
        assertFalse(cleared.alarms.single().isActive)
        assertEquals(emptyList<Alarm>(), cleared.acknowledge().alarms)
    }

    // 129.4 State alarms end when cleared (ISSUE-NOV17.10-O110)

    @Test
    fun anUnacknowledgedStateAlarmEndsWhenItsConditionClears() {
        val cleared = AlarmBook().update(power, settings, start).update(emptySet(), settings, start + 1_000)

        assertEquals(emptyList<Alarm>(), cleared.alarms)
        assertFalse(cleared.needsSiren)
    }

    @Test
    fun onlyTheEventAlarmsLatch() {
        val events = setOf(
            AlarmType.GPS_JUMP, AlarmType.ACOUSTIC_ALERT, AlarmType.LIGHT_ALERT, // The breach is a state (ISSUE-DEC2.11-O194).
            AlarmType.TILT_ALERT, AlarmType.LIFT_ALERT, AlarmType.VIBRATION_ALERT, AlarmType.SIT_ALERT,
            AlarmType.TAMPER_SUSPECTED, // ISSUE-NOV25.9-O140
            AlarmType.JAMMING_SUSPECTED // ISSUE-DEC1.2-O184
        )
        assertEquals(events, AlarmType.entries.filter { it.isEvent }.toSet())

        val all = AlarmType.entries.toSet()
        val cleared = AlarmBook().update(all, settings, start).update(emptySet(), settings, start + 1_000)
        assertEquals(events, cleared.pending.mapTo(mutableSetOf()) { it.type })
        assertTrue(cleared.pending.none { it.isActive })
    }

    @Test
    fun aClearedStateAlarmLeavesTheLatchedEventSounding() {
        val both = setOf(AlarmType.POWER_DISCONNECTED, AlarmType.LIFT_ALERT)
        val cleared = AlarmBook().update(both, settings, start).update(emptySet(), settings, start + 1_000)

        assertEquals(listOf(AlarmType.LIFT_ALERT), cleared.pending.map { it.type })
        assertTrue(cleared.needsSiren)
    }

    @Test
    fun anAcknowledgedAlarmIsRaisedAgainOnlyAfterItsConditionCleared() {
        val acknowledged = AlarmBook().update(power, settings, start).acknowledge()
        val cleared = acknowledged.update(emptySet(), settings, start + 1_000)
        val back = cleared.update(power, settings, start + 2_000)

        assertEquals(emptyList<Alarm>(), cleared.alarms)
        assertTrue(back.needsSiren)
        assertEquals(start + 2_000, back.alarms.single().raisedAtMs)
    }

    /**
     * ISSUE-DEC6.1-O205: a switched-off alarm is inhibited: kept and recorded, but never pending, so no red alert and
     * no siren; switched on again while it holds, it stays quiet, and is raised normally after it clears.
     */
    @Test
    fun aSwitchedOffAlarmIsKeptButInhibited() {
        val off = settings.copy(power = false)
        val inhibited = AlarmBook().update(power, settings, start).update(power, off, start + 1_000)

        assertEquals("The same alarm, kept", start, inhibited.alarms.single().raisedAtMs)
        assertTrue(inhibited.alarms.single().isInhibited && inhibited.alarms.single().isSilent)
        assertEquals("No red alert", emptyList<Alarm>(), inhibited.pending)
        assertFalse("No siren", inhibited.needsSiren)

        val raisedInhibited = AlarmBook().update(power, off, start)
        assertTrue(raisedInhibited.alarms.single().isInhibited)
        assertEquals(emptyList<Alarm>(), raisedInhibited.pending)
        assertFalse("Inhibited: no repeat", raisedInhibited.alarms.single().isDueAgain(start + 60 * 60_000L))
        val switchedOn = raisedInhibited.update(power, settings, start + 1_000)
        assertEquals("Switched on while it holds: still quiet", emptyList<AlarmType>(), switchedOn.newlyPendingTypes(raisedInhibited).toList())
        val again = switchedOn.update(emptySet(), settings, start + 2_000).update(power, settings, start + 3_000)
        assertTrue("Raised again after it cleared", again.needsSiren)
    }

    /** ISSUE-DEC4.0-O200: the Siren box unchecked raises every alarm, without the siren. */
    @Test
    fun silentRaisesEveryAlarmWithoutTheSiren() {
        val silent = settings.copy(globalMute = true)
        val all = AlarmType.entries.toSet()
        val book = AlarmBook().update(all, settings, start).update(all, silent, start + 1_000)

        assertEquals(all, book.pending.mapTo(mutableSetOf()) { it.type })
        assertTrue(book.alarms.all { it.isSilent })
        assertFalse(book.needsSiren)
        assertEquals(emptyList<Alarm>(), book.sounding)
        AlarmType.entries.forEach { assertFalse(silent.sounds(it)) }
    }

    /** ISSUE-DEC23.9-O278: an alarm with neither siren nor vibration is silent, still pending; the others sound. */
    @Test
    fun anAlarmWithNeitherSirenNorVibrationIsSilent() {
        val quietTilt = settings.withStyle(com.jd.core.shared.AlertKind.TILT, com.jd.core.shared.AlarmStyle(sound = false, vibrate = false))
        val book = AlarmBook().update(setOf(AlarmType.TILT_ALERT, AlarmType.LIFT_ALERT), quietTilt, start)

        assertEquals(setOf(AlarmType.TILT_ALERT, AlarmType.LIFT_ALERT), book.pending.mapTo(mutableSetOf()) { it.type })
        assertTrue(book.alarms.single { it.type == AlarmType.TILT_ALERT }.isSilent)
        assertEquals(listOf(AlarmType.LIFT_ALERT), book.sounding.map { it.type })
        assertEquals(setOf(AlarmType.LIFT_ALERT), book.newlySoundingTypes(AlarmBook()))

        val vibrateOnly = settings.withStyle(com.jd.core.shared.AlertKind.TILT, com.jd.core.shared.AlarmStyle(sound = false))
        assertTrue("vibration alone sounds", vibrateOnly.sounds(AlarmType.TILT_ALERT))
        assertFalse("unless the phone may not vibrate", vibrateOnly.copy(vibrationEnabled = false).sounds(AlarmType.TILT_ALERT))
    }

    /** ISSUE-DEC4.0-O200: only a newly pending alarm that sounds starts a siren; Silent turned off starts none. */
    @Test
    fun onlyANewSoundingAlarmIsNewlySounding() {
        val silent = settings.copy(globalMute = true)
        val silentPower = AlarmBook().update(power, silent, start)
        assertEquals(setOf(AlarmType.POWER_DISCONNECTED), silentPower.newlyPendingTypes(AlarmBook()))
        assertEquals(emptySet<AlarmType>(), silentPower.newlySoundingTypes(AlarmBook()))

        val silentOff = silentPower.update(power, settings, start + 1_000)
        assertTrue("It sounds now...", silentOff.needsSiren)
        assertEquals("...but is not newly pending", emptySet<AlarmType>(), silentOff.newlySoundingTypes(silentPower))

        val tilt = silentOff.update(power + AlarmType.TILT_ALERT, settings, start + 2_000)
        assertEquals(setOf(AlarmType.TILT_ALERT), tilt.newlySoundingTypes(silentOff))
    }

    /**
     * ISSUE-DEC26.2-O329: a new incident of an event alarm still waiting for its acknowledgement is raised anew: its own
     * raise time, an alarm line, a siren episode and the notification posted anew. Within one incident nothing new.
     */
    @Test
    fun aNewIncidentOfAWaitingEventAlarmIsRaisedAnew() {
        val tamper = setOf(AlarmType.TAMPER_SUSPECTED)
        val first = AlarmBook().update(tamper, settings, start)
        val held = first.update(tamper, settings, start + 1_000)
        assertEquals("One incident: the same alarm", start, held.alarms.single().raisedAtMs)
        assertEquals(emptySet<AlarmType>(), held.newlyPendingTypes(first))

        val ended = held.update(emptySet(), settings, start + 2_000)
        assertFalse("Ended, still waiting", ended.alarms.single().isActive)
        assertEquals(tamper, ended.pending.mapTo(mutableSetOf()) { it.type })

        val nowMs = start + 60_000
        val again = ended.update(tamper, settings, nowMs)
        val alarm = again.alarms.single()
        assertEquals("Raised anew", nowMs, alarm.raisedAtMs)
        assertTrue(alarm.isActive && !alarm.isAcknowledged)
        assertEquals(tamper, again.newlyPendingTypes(ended))
        assertEquals(SirenEpisodeChange.START, sirenEpisodeChange(ended, again))
        assertTrue("Posted anew, so a locked phone shows its screen", notificationPostedAnew(ended, again))
        val line = alarmEvents(ended, again, nowMs).single { it.kind == AlarmType.TAMPER_SUSPECTED.name }
        assertEquals("An alarm line, red in the list", com.jd.core.shared.EventLevel.ALARM, line.level)
    }

    @Test
    fun communicationAlarmsFollowTheirLimitsAndToggles() {
        // Relay disconnected
        assertEquals(
            setOf(AlarmType.RELAY_DISCONNECTED),
            alarmConditions(reading(), watchingSinceMs = start, nowMs = start, active = emptySet(), isRelayConnected = false, isLocalInternet = true)
        )
        // Local internet lost
        assertEquals(
            setOf(AlarmType.LOCAL_INTERNET_OFFLINE),
            alarmConditions(reading(), watchingSinceMs = start, nowMs = start, active = emptySet(), isRelayConnected = true, isLocalInternet = false)
        )
        // Tracker GPS signal loss (lat/lng 0, zero accuracy, or NO_FIX status), reported for GPS_SIGNAL_LOSS_AFTER_MS
        val noFixReading = TrackerReading(receivedAtMs = start, sensorTimeMs = start, batteryLevel = 80, isCharging = true, tempCelsius = 30f, lat = 0.0, lng = 0.0, accuracy = 0f, status = RowStatus.NO_FIX)
        assertEquals(
            setOf(AlarmType.GPS_SIGNAL_LOSS),
            alarmConditions(noFixReading, watchingSinceMs = start, nowMs = start, active = emptySet(), isRelayConnected = true, isLocalInternet = true, noGpsSignalSinceMs = start - GPS_SIGNAL_LOSS_AFTER_MS)
        )
        // Valid position reading does not trigger GPS signal loss
        val validFixReading = TrackerReading(receivedAtMs = start, sensorTimeMs = start, batteryLevel = 80, isCharging = true, tempCelsius = 30f, lat = 37.7749, lng = -122.4194, accuracy = 10f, status = RowStatus.VALID)
        assertEquals(
            emptySet<AlarmType>(),
            alarmConditions(validFixReading, watchingSinceMs = start, nowMs = start, active = emptySet(), isRelayConnected = true, isLocalInternet = true)
        )
        // A GPS jump or outlier row is a map marker only, wherever the Sensor is (ISSUE-DEC26.5-O338).
        val jumpReading = TrackerReading(receivedAtMs = start, sensorTimeMs = start, batteryLevel = 80, isCharging = true, tempCelsius = 30f, lat = 37.7749, lng = -122.4194, accuracy = 10f, status = RowStatus.JUMP)
        listOf(RowStatus.JUMP, RowStatus.OUTLIER).forEach { status ->
            assertEquals(
                emptySet<AlarmType>(),
                alarmConditions(jumpReading.copy(status = status), watchingSinceMs = start, nowMs = start, active = emptySet())
            )
        }
    }

    // 139.1 ISSUE-NOV7.17-O42: no false alarm while the Monitor and the tracker start

    @Test
    fun aRelayNotYetConnectedIsLostOnlyAfterTheGracePeriod() {
        fun relay(now: Long, hasConnected: Boolean) = alarmConditions(
            reading(at = now), watchingSinceMs = start, nowMs = now, active = emptySet(),
            isRelayConnected = false, hasRelayConnected = hasConnected
        )

        assertEquals(emptySet<AlarmType>(), relay(start, hasConnected = false))
        assertEquals(emptySet<AlarmType>(), relay(start + RELAY_FIRST_CONNECT_GRACE_MS - 1, hasConnected = false))
        assertEquals(setOf(AlarmType.RELAY_DISCONNECTED), relay(start + RELAY_FIRST_CONNECT_GRACE_MS, hasConnected = false))
        assertEquals(setOf(AlarmType.RELAY_DISCONNECTED), relay(start + 1, hasConnected = true))
    }

    @Test
    fun aRelayLostAfterConnectingCountsOnlyAfterTheReconnectGrace() {
        fun lost(now: Long) = alarmConditions(
            reading(at = now), watchingSinceMs = start, nowMs = now, active = emptySet(),
            isRelayConnected = false, hasRelayConnected = true, relayLostSinceMs = start
        )

        assertEquals(emptySet<AlarmType>(), lost(start))
        assertEquals(emptySet<AlarmType>(), lost(start + RELAY_RECONNECT_GRACE_MS - 1))
        assertEquals(setOf(AlarmType.RELAY_DISCONNECTED), lost(start + RELAY_RECONNECT_GRACE_MS))
    }

    @Test
    fun gpsSignalLossNeedsNoPositionForTheWholeLimit() {
        val noPosition = reading(lat = 0.0, lng = 0.0, accuracy = 0f)
        fun gps(since: Long?) = alarmConditions(noPosition, watchingSinceMs = start, nowMs = start, active = emptySet(), noGpsSignalSinceMs = since)

        assertEquals(emptySet<AlarmType>(), gps(null))
        assertEquals(emptySet<AlarmType>(), gps(start - GPS_SIGNAL_LOSS_AFTER_MS + 1))
        assertEquals(setOf(AlarmType.GPS_SIGNAL_LOSS), gps(start - GPS_SIGNAL_LOSS_AFTER_MS))
    }

    @Test
    fun aColdStartRaisesNoAlarmWhileTheRelayConnectsAndTheTrackerFindsItsFirstFix() = runBlocking {
        val watch = Watch(this)
        watch.isRelayConnected.value = false // The socket's initial state, as SocketioSignalingClient starts.
        watch.settings.emit(settings)
        watch.ready()

        watch.now += 1_400 // 19:46:01.963 to 03.329 on the A15
        watch.ticks.emit(Unit); settle()
        watch.isRelayConnected.value = true; settle()
        watch.now += 4_000
        watch.telemetry.emit(charging("T", time = 1, lat = 0.0, lng = 0.0, accuracy = 0f)); settle() // no fix yet
        watch.now += 5_000
        watch.telemetry.emit(charging("T", time = 2)); settle()
        watch.ticks.emit(Unit)
        delay(200)

        assertEquals(emptyList<Alarm>(), watch.latest.value?.alarms.orEmpty())
        watch.job.cancel()
    }

    @Test
    fun aRelayThatNeverConnectsIsLostAfterTheGracePeriod() = runBlocking {
        val watch = Watch(this)
        watch.isRelayConnected.value = false
        watch.settings.emit(settings)
        watch.ready()
        watch.ticks.emit(Unit)
        delay(200)
        assertEquals(emptyList<Alarm>(), watch.latest.value?.alarms.orEmpty())

        watch.now += RELAY_FIRST_CONNECT_GRACE_MS
        watch.telemetry.emit(charging("T", time = 1)) // keeps the tracker present
        assertEquals(listOf(AlarmType.RELAY_DISCONNECTED), watch.awaitBook { it.needsSiren }.pending.map { it.type })
        watch.job.cancel()
    }

    @Test
    fun aTrackerWithoutAPositionForTheLimitRaisesGpsSignalLoss() = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(settings)
        watch.ready()
        watch.telemetry.emit(charging("T", time = 1, lat = 0.0, lng = 0.0, accuracy = 0f))
        delay(200)
        assertEquals(emptyList<Alarm>(), watch.latest.value?.alarms.orEmpty())

        watch.now += GPS_SIGNAL_LOSS_AFTER_MS
        watch.telemetry.emit(charging("T", time = 2, lat = 0.0, lng = 0.0, accuracy = 0f))
        assertEquals(listOf(AlarmType.GPS_SIGNAL_LOSS), watch.awaitBook { it.needsSiren }.pending.map { it.type })
        watch.job.cancel()
    }

    @Test
    fun aPositionInBetweenRestartsTheGpsSignalLossLimit() = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(settings)
        watch.ready()
        watch.telemetry.emit(charging("T", time = 1, lat = 0.0, lng = 0.0, accuracy = 0f)); settle()
        watch.now += GPS_SIGNAL_LOSS_AFTER_MS - 1_000
        watch.telemetry.emit(charging("T", time = 2)); settle()
        watch.now += 1_000
        watch.telemetry.emit(charging("T", time = 3, lat = 0.0, lng = 0.0, accuracy = 0f)); settle()
        watch.now += GPS_SIGNAL_LOSS_AFTER_MS - 1
        watch.ticks.emit(Unit)
        delay(200)

        assertEquals(emptyList<Alarm>(), watch.latest.value?.alarms.orEmpty())
        watch.job.cancel()
    }

    @Test
    fun eachAlarmFollowsItsOwnSwitch() {
        assertFalse(settings.copy(serverConnection = false).sounds(AlarmType.TRACKER_OFFLINE))
        assertFalse(settings.copy(power = false).sounds(AlarmType.POWER_DISCONNECTED))
        assertFalse(settings.copy(lowBattery = false).sounds(AlarmType.LOW_BATTERY))
        assertFalse(settings.copy(highTemperature = false).sounds(AlarmType.HIGH_TEMPERATURE))
        assertFalse(settings.copy(relayConnection = false).sounds(AlarmType.RELAY_DISCONNECTED))
        assertFalse(settings.copy(localInternet = false).sounds(AlarmType.LOCAL_INTERNET_OFFLINE))
        assertFalse(settings.copy(signalLoss = false).sounds(AlarmType.GPS_SIGNAL_LOSS))
        AlarmType.entries.forEach { assertTrue(settings.sounds(it)) }
    }

    // 129.3 The book flow

    private fun unplugged(device: String, time: Long) = LocationUpdate().apply {
        deviceId = device
        isCharging = false
        batteryLevel = 80
        tempCelsius = 30f
        timestamp = time
        lat = 37.7749
        lng = -122.4194
        accuracy = 10f
        status = RowStatus.VALID
    }

    /** Lets the book flow evaluate the last emission before the test moves its clock; merged sources run in their own collectors. */
    private suspend fun settle() = delay(100)

    private fun charging(device: String, time: Long, lat: Double = 37.7749, lng: Double = -122.4194, accuracy: Float = 10f) =
        unplugged(device, time).apply {
            isCharging = true
            this.lat = lat
            this.lng = lng
            this.accuracy = accuracy
        }

    /** Collects the book flow into [latest]. Shared flows drop emissions without subscribers, so [ready] waits for them. */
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

    @Test
    fun nothingIsEvaluatedBeforeTheSettingsAreKnown() = runBlocking {
        val watch = Watch(this)
        watch.ready()
        watch.now += TRACKER_PRESENT_MS
        watch.ticks.emit(Unit)
        delay(200)

        assertEquals(emptyList<Alarm>(), watch.latest.value?.alarms.orEmpty())

        watch.settings.emit(settings)
        assertEquals(listOf(AlarmType.TRACKER_OFFLINE), watch.awaitBook { it.needsSiren }.pending.map { it.type })
        watch.job.cancel()
    }

    /** ISSUE-NOV15.4-O98 part 2: the book tells whether the tracker is heard also with every alarm muted. */
    @Test
    fun theTrackerIsKnownOnlineOrOfflineAlsoWhenMuted() = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(AlertSettings(globalMute = true))
        watch.ready()
        watch.ticks.emit(Unit)
        assertEquals("Not heard yet", null, watch.awaitBook { true }.isTrackerOnline)

        watch.telemetry.emit(charging("T", time = 2))
        watch.awaitBook { it.isTrackerOnline == true }

        watch.now += TRACKER_PRESENT_MS
        watch.ticks.emit(Unit)
        val offline = watch.awaitBook { it.isTrackerOnline == false }
        // Silent raises the alarm without the siren (ISSUE-DEC4.0-O200).
        assertTrue("Silent: raised", offline.pending.any { it.type == AlarmType.TRACKER_OFFLINE })
        assertTrue("Silent: no siren", offline.alarms.all { it.isSilent })

        watch.target.value = "NEW"
        assertEquals("A new pairing starts unheard", null, watch.awaitBook { it.isTrackerOnline == null }.isTrackerOnline)
        watch.job.cancel()
    }

    @Test
    fun onlyThePairedTrackerRaisesAlarms() = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(settings)
        watch.ready()
        watch.telemetry.emit(unplugged("OTHER", time = 1))
        delay(200)
        assertEquals(emptyList<Alarm>(), watch.latest.value?.alarms.orEmpty())

        watch.telemetry.emit(unplugged("T", time = 2))
        assertEquals(listOf(AlarmType.POWER_DISCONNECTED), watch.awaitBook { it.needsSiren }.pending.map { it.type })
        watch.job.cancel()
    }

    @Test
    fun relayDisconnectEmitsRelayDisconnectedAlarm() = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(settings)
        watch.ready()

        watch.isRelayConnected.value = false
        // A short drop the socket reconnects from raises nothing (ISSUE-NOV18.9-O121).
        watch.ticks.emit(Unit); settle()
        assertEquals(emptyList<Alarm>(), watch.latest.value?.alarms.orEmpty())
        watch.now += RELAY_RECONNECT_GRACE_MS
        watch.telemetry.emit(charging("T", time = 1)) // keeps the tracker present
        assertEquals(listOf(AlarmType.RELAY_DISCONNECTED), watch.awaitBook { it.needsSiren }.pending.map { it.type })
        watch.job.cancel()
    }

    @Test
    fun aRelayThatReconnectsWithinTheGraceRaisesNoAlarm() = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(settings)
        watch.ready()

        repeat(3) { round ->
            watch.isRelayConnected.value = false; settle()
            watch.now += RELAY_RECONNECT_GRACE_MS - 1_000
            watch.telemetry.emit(charging("T", time = round + 1L)); settle() // keeps the tracker present
            watch.isRelayConnected.value = true; settle()
        }
        watch.ticks.emit(Unit)
        delay(200)

        assertEquals(emptyList<Alarm>(), watch.latest.value?.alarms.orEmpty())
        watch.job.cancel()
    }

    @Test
    fun localInternetLossEmitsLocalInternetOfflineAlarm() = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(settings)
        watch.ready()

        watch.isLocalInternet.value = false
        assertEquals(listOf(AlarmType.LOCAL_INTERNET_OFFLINE), watch.awaitBook { it.needsSiren }.pending.map { it.type })
        watch.job.cancel()
    }

    @Test
    fun anAcknowledgementSilencesTheBook() = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(settings)
        watch.ready()
        watch.telemetry.emit(unplugged("T", time = 2))
        watch.awaitBook { it.needsSiren }

        watch.acks.emit(Unit)
        val silenced = watch.awaitBook { it.alarms.isNotEmpty() && !it.needsSiren }

        assertTrue(silenced.alarms.single().isAcknowledged)
        watch.job.cancel()
    }

    @Test
    fun aNewPairingStartsAnEmptyBook() = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(settings)
        watch.ready()
        watch.telemetry.emit(unplugged("T", time = 2))
        watch.awaitBook { it.needsSiren }

        watch.target.value = "U"

        assertEquals(emptyList<Alarm>(), watch.awaitBook { it.alarms.isEmpty() }.alarms)
        watch.job.cancel()
    }

    /** SIMP-NOV8.13-S2, ISSUE-DEC26.5-O338: a GPS jump reaches the Monitor as the status of its row, a marker, no alarm. */
    @Test
    fun outlierRowRaisesNoAlarm() = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(AlertSettings(jammerDetection = true))
        watch.ready()

        // Unplugged, so the row raises the power alarm: the book is read only after the row was judged.
        watch.telemetry.emit(unplugged("T", time = 2).apply { status = RowStatus.OUTLIER })
        assertEquals(listOf(AlarmType.POWER_DISCONNECTED), watch.awaitBook { it.needsSiren }.pending.map { it.type })
        watch.job.cancel()
    }
}
