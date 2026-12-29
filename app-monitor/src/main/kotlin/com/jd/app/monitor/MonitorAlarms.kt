package com.jd.app.monitor

import com.jd.core.network.SensorSilence
import com.jd.core.shared.AlarmStyle
import com.jd.core.shared.AlertKind
import com.jd.core.shared.AlertSettings
import com.jd.core.shared.JAMMING_BEFORE_FROM_MS
import com.jd.core.shared.JammingJudge
import com.jd.core.shared.LevelCondition
import com.jd.core.shared.isHighTemperature
import com.jd.core.shared.isLowBattery
import com.jd.core.shared.RadioSample
import com.jd.core.shared.LocationUpdate
import com.jd.core.shared.SilenceCause
import com.jd.core.shared.TamperFinding
import com.jd.core.shared.TamperWatch
import com.jd.core.shared.UserText
import com.jd.core.shared.UserTextKey
import com.jd.core.shared.tamperLimitForSensitivity
import com.jd.core.shared.isKnownPosition
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.scan
import kotlin.time.Duration.Companion.seconds

/** The tracker counts as present while its newest update is younger than this. The TRK LED uses the same limit. */
const val TRACKER_PRESENT_MS = 35_000L

/**
 * Before the relay has been connected once, it counts as lost only this long after watching starts: longer than the
 * 20 s socket timeout and a relay cold start (ISSUE-NOV5.1-O9), so the first connection never sounds the siren (ISSUE-NOV7.17-O42).
 */
const val RELAY_FIRST_CONNECT_GRACE_MS = 30_000L

/**
 * Once the relay has been connected, a lost connection counts only after it has lasted this long: the socket reconnects
 * by itself within seconds, and such short drops filled the Events with alarms (ISSUE-NOV18.9-O121).
 */
const val RELAY_RECONNECT_GRACE_MS = 30_000L

/**
 * A silent loss of the tracker this soon after a Sensor alarm (motion, light, noise, geofence) was heard counts as a
 * forced disconnection, not a lost connection (ISSUE-NOV22.10-O137).
 */
const val FORCED_AFTER_ALARM_MS = 5 * 60_000L

/** The tracker's GPS counts as lost once it has reported no position this long, so the time to a first fix does not sound the siren. */
const val GPS_SIGNAL_LOSS_AFTER_MS = 30_000L

/**
 * The one repeat of every alarm: a pending alarm rings again this long after its last ring (ISSUE-DEC27.16-O358); an
 * acknowledged state alarm with a repeat this long after its acknowledgement while it holds (ISSUE-DEC2.11-O194, O232).
 */
const val ALARM_REPEAT_MS = 5 * 60_000L

/**
 * The Monitor-side alarms; the Alert Settings entry named in [AlertSettings.sounds] chooses whether one sounds the siren.
 * An event alarm ([isEvent]) reports something that happened in one row, so it stays until acknowledged; a state
 * alarm reports a condition that lasts, so it ends as soon as the condition clears (ISSUE-NOV17.10-O110).
 * A state alarm that [repeatsAfterAcknowledged] is raised again [ALARM_REPEAT_MS] after each acknowledgement while it
 * holds, for [repeatCause], which the Events line of the repeat names. Title and cause are texts by key (ISSUE-NOV25.22-O152).
 */
enum class AlarmType(
    val titleKey: UserTextKey,
    val isEvent: Boolean = false,
    val repeatsAfterAcknowledged: Boolean = false,
    val repeatCause: UserTextKey = UserTextKey.REPEAT_STILL_ACTIVE
) {
    // First: the highest priority (ISSUE-NOV22.10-O137); next the combined evidence, above any one alarm (ISSUE-NOV25.9-O140).
    TRACKER_FORCED_OFFLINE(
        UserTextKey.ALARM_TRACKER_FORCED_OFFLINE, repeatsAfterAcknowledged = true, repeatCause = UserTextKey.REPEAT_STILL_DISCONNECTED
    ),
    TAMPER_SUSPECTED(UserTextKey.ALARM_TAMPER_SUSPECTED, isEvent = true),
    TRACKER_OFFLINE(UserTextKey.ALARM_TRACKER_OFFLINE, repeatsAfterAcknowledged = true, repeatCause = UserTextKey.REPEAT_STILL_NO_CONNECTION),
    POWER_DISCONNECTED(UserTextKey.ALARM_POWER_DISCONNECTED),
    LOW_BATTERY(UserTextKey.ALARM_LOW_BATTERY),
    HIGH_TEMPERATURE(UserTextKey.ALARM_HIGH_TEMPERATURE),
    RELAY_DISCONNECTED(UserTextKey.ALARM_RELAY_DISCONNECTED),
    LOCAL_INTERNET_OFFLINE(UserTextKey.ALARM_LOCAL_INTERNET_OFFLINE),
    GPS_SIGNAL_LOSS(UserTextKey.ALARM_GPS_SIGNAL_LOSS),
    JAMMING_SUSPECTED(UserTextKey.ALARM_JAMMING_SUSPECTED, isEvent = true), // ISSUE-DEC1.2-O184
    // The most important Sensor event, above leaving range (user 2026-11-25, ISSUE-NOV25.22-O150).
    SIT_ALERT(UserTextKey.ALARM_SIT_ALERT, isEvent = true),
    GPS_JUMP(UserTextKey.ALARM_GPS_JUMP, isEvent = true),
    // Held while the tracker is out of the home area, again every 5 min (ISSUE-DEC2.11-O194).
    GEOFENCE_BREACH(UserTextKey.ALARM_GEOFENCE_BREACH, repeatsAfterAcknowledged = true, repeatCause = UserTextKey.REPEAT_STILL_OUTSIDE_HOME),
    ACOUSTIC_ALERT(UserTextKey.ALARM_ACOUSTIC_ALERT, isEvent = true),
    LIGHT_ALERT(UserTextKey.ALARM_LIGHT_ALERT, isEvent = true),
    TILT_ALERT(UserTextKey.ALARM_TILT_ALERT, isEvent = true),
    LIFT_ALERT(UserTextKey.ALARM_LIFT_ALERT, isEvent = true),
    VIBRATION_ALERT(UserTextKey.ALARM_VIBRATION_ALERT, isEvent = true),
    NOISE_DETECTION_OFF(UserTextKey.ALARM_NOISE_DETECTION_OFF);

    /** The title in English: the notification, the alarm screen and the events' English messages. */
    val title: String get() = titleKey.english

    /**
     * Its condition lasts, so its end gives a length and its summary can read `still active`: every state alarm, and the
     * sit, held by the Sensor's sitting period (ISSUE-NOV29.4-O173).
     */
    val lasts: Boolean get() = !isEvent || this == SIT_ALERT
}

/** The Alerts & Sensors row whose switch and style the type follows (ISSUE-DEC23.9-O278). */
val AlarmType.alertKind: AlertKind get() = when (this) {
    AlarmType.TAMPER_SUSPECTED -> AlertKind.TAMPER_SUSPICION // ISSUE-NOV25.9-O140
    AlarmType.TRACKER_FORCED_OFFLINE, AlarmType.TRACKER_OFFLINE -> AlertKind.PEER_CONNECTION
    AlarmType.POWER_DISCONNECTED -> AlertKind.POWER
    AlarmType.LOW_BATTERY -> AlertKind.LOW_BATTERY
    AlarmType.HIGH_TEMPERATURE -> AlertKind.HIGH_TEMPERATURE
    AlarmType.RELAY_DISCONNECTED -> AlertKind.RELAY_CONNECTION
    AlarmType.LOCAL_INTERNET_OFFLINE -> AlertKind.LOCAL_INTERNET
    AlarmType.GPS_SIGNAL_LOSS -> AlertKind.SIGNAL_LOSS
    AlarmType.GPS_JUMP, AlarmType.JAMMING_SUSPECTED -> AlertKind.JAMMER
    AlarmType.GEOFENCE_BREACH -> AlertKind.GEOFENCE
    // The Sensor always detects these; a switched-off one is silent, yet tamper evidence (ISSUE-NOV25.9-O140).
    AlarmType.ACOUSTIC_ALERT -> AlertKind.NOISE
    AlarmType.LIGHT_ALERT -> AlertKind.LIGHT
    AlarmType.TILT_ALERT -> AlertKind.TILT
    AlarmType.LIFT_ALERT -> AlertKind.LIFT
    AlarmType.SIT_ALERT -> AlertKind.SIT
    AlarmType.VIBRATION_ALERT -> AlertKind.VIBRATION
    AlarmType.NOISE_DETECTION_OFF -> AlertKind.NOISE // A noise alarm the Sensor cannot raise (ISSUE-NOV8.103-O60).
}

/**
 * The siren sounds for [type]: the Siren box is checked ([AlertSettings.globalMute] off, ISSUE-DEC4.0-O200), the type
 * is not inhibited ([allows]), and its own style sounds or vibrates (ISSUE-DEC23.9-O278); else the alarm is silent.
 */
fun AlertSettings.sounds(type: AlarmType): Boolean {
    val style = styleOf(type)
    return !globalMute && allows(type) && (style.sound || style.vibrate && vibrationEnabled)
}

/**
 * The type's switch is on. A switched-off type is inhibited (ISSUE-DEC6.1-O205): its alarm is recorded in Events,
 * but never pending, so it shows no red alert and sounds no siren.
 */
fun AlertSettings.allows(type: AlarmType): Boolean = isOn(type.alertKind)

fun AlertSettings.styleOf(type: AlarmType): AlarmStyle = styleOf(type.alertKind)

/**
 * The newest telemetry from the paired tracker. [receivedAtMs] is Monitor time, so the clocks of the two phones never
 * meet: the row's arrival, less its age for a row the Sensor held while the relay was away (ISSUE-DEC27.16-O353).
 */
data class TrackerReading(
    val receivedAtMs: Long,
    val sensorTimeMs: Long,
    /** Null when the Sensor did not know it (SIMP-NOV17.7-S1). */
    val batteryLevel: Int?,
    val isCharging: Boolean,
    val tempCelsius: Float?,
    val lat: Double = 0.0,
    val lng: Double = 0.0,
    val accuracy: Float = 0f,
    val status: String = "VALID",
    val isNoiseDetectionOff: Boolean = false,
    /** Null from a Sensor before Nov17.15 or a backfilled row (ISSUE-NOV17.15-O114). */
    val isPluggedIn: Boolean? = null,
    /** The Sensor's sitting period is open (ISSUE-NOV29.4-O173); false from a Sensor before Nov29.6. */
    val isSeated: Boolean = false,
    /** The sitting period's end this row reports, null on any other row (ISSUE-NOV29.4-O173). */
    val sitEnd: SitEnd? = null,
    /** Out of the home area since leaving it (ISSUE-DEC2.11-O194); null when the row does not tell. */
    val isHomeBreached: Boolean? = null,
    /** The jamming check's signals (ISSUE-DEC1.2-O184), live rows only; see [LocationUpdate]. */
    val gnssCn0DbHz: Float? = null,
    val cellDbm: Int? = null,
    val isCellNoService: Boolean = false,
    /** The Sensor runs only its location to save its battery during a breach (ISSUE-DEC22.7-O264). */
    val isChaseMode: Boolean = false,
    /** The relay's join replay of the last row (ISSUE-DEC23.20-O285): last known state, not the Sensor's report now. */
    val isRelayReplay: Boolean = false,
    /** What the Sensor measured for the alarm this row carries, such as a lift's height (ISSUE-DEC26.3-O332). */
    val alertDetail: UserText? = null,
    /** When the level alarms' conditions began on the Sensor, Monitor time (ISSUE-DEC27.12-O349). */
    val levelSince: Map<AlarmType, AlarmSince> = emptyMap(),
    /** The Sensor's backlog: taken [TRACKER_PRESENT_MS] or more before it arrived, history, not news (ISSUE-DEC27.16-O353). */
    val isBacklog: Boolean = false,
    /** The row's number on the Sensor, which orders its rows (ISSUE-DEC27.16-O357); 0 when it has none. */
    val sequenceId: Long = 0L
) {
    /** A charger is connected; without the plugged-in flag, charging is the best guess. */
    val hasPower: Boolean get() = isPluggedIn ?: isCharging
}

fun LocationUpdate.toTrackerReading(arrivedAtMs: Long): TrackerReading {
    val receivedAtMs = arrivedAtMs - ageMs
    return TrackerReading(
        receivedAtMs = receivedAtMs,
        sensorTimeMs = timestamp,
        sequenceId = sequenceId,
        batteryLevel = batteryLevel,
        isCharging = isCharging,
        tempCelsius = tempCelsius,
        lat = lat,
        lng = lng,
        accuracy = accuracy,
        status = status,
        isNoiseDetectionOff = isNoiseDetectionOff,
        isPluggedIn = isPluggedIn,
        isSeated = isSeated,
        sitEnd = sitForMs?.let { SitEnd(lengthMs = it, atMs = receivedAtMs - (sitAgoMs ?: 0L)) },
        isHomeBreached = isHomeBreached,
        gnssCn0DbHz = gnssCn0DbHz,
        cellDbm = cellDbm,
        isCellNoService = isCellNoService,
        isChaseMode = isChaseMode,
        isRelayReplay = isRelayReplay,
        alertDetail = alertDetail,
        levelSince = levelSinceOnMonitor(receivedAtMs),
        isBacklog = ageMs >= TRACKER_PRESENT_MS
    )
}

/**
 * When a level alarm's condition began on the Sensor (ISSUE-DEC27.12-O349), Monitor time. [isFromSensorStart]: it
 * already held when the Sensor's service started, its true start unknown. [isWhileOffline]: an event the Sensor
 * detected while the relay was away, raised when its backlog arrived (ISSUE-DEC27.16-O353).
 */
data class AlarmSince(val atMs: Long, val isFromSensorStart: Boolean = false, val isWhileOffline: Boolean = false)

private val LEVEL_ALARMS = mapOf(
    LevelCondition.POWER_OFF to AlarmType.POWER_DISCONNECTED,
    LevelCondition.NO_GPS_FIX to AlarmType.GPS_SIGNAL_LOSS,
    LevelCondition.LOW_BATTERY to AlarmType.LOW_BATTERY,
    LevelCondition.HIGH_TEMPERATURE to AlarmType.HIGH_TEMPERATURE
)

/**
 * The row's level starts on the Monitor's clock: as long before its receipt as before the row's own time, so the two
 * phones' clocks never meet; the relay's replay, received long after its row, keeps the Sensor's time.
 */
private fun LocationUpdate.levelSinceOnMonitor(receivedAtMs: Long): Map<AlarmType, AlarmSince> =
    levelSince.entries.associate { (condition, since) ->
        val atMs = if (isRelayReplay) since.atMs else receivedAtMs - (timestamp - since.atMs).coerceAtLeast(0L)
        LEVEL_ALARMS.getValue(condition) to AlarmSince(atMs, since.isFromStart)
    }

/** A sitting period's end as the Sensor measured it (ISSUE-NOV29.4-O173): how long the person sat, and when, Monitor time. */
data class SitEnd(val lengthMs: Long, val atMs: Long)

fun TrackerReading.hasGpsSignal(): Boolean =
    isKnownPosition(lat, lng) && accuracy > 0f && status != "NO_FIX" && status != "GPS_SIGNAL_LOSS"

/**
 * The Sensor's order of its rows (ISSUE-DEC27.16-O357): by their sequence numbers, which a step of the Sensor's clock
 * cannot turn back; by the Sensor's time only between copies of one row and for a row without a number.
 */
fun isLaterOnSensor(seq: Long, timeMs: Long, otherSeq: Long, otherTimeMs: Long): Boolean =
    if (seq > 0L && otherSeq > 0L && seq != otherSeq) seq > otherSeq else timeMs > otherTimeMs

fun TrackerReading.isLaterThan(other: TrackerReading): Boolean =
    isLaterOnSensor(sequenceId, sensorTimeMs, other.sequenceId, other.sensorTimeMs)

/** The notice is about rows up to this one or later. */
fun TrackerReading.isAfter(silence: SensorSilence): Boolean =
    isLaterOnSensor(sequenceId, sensorTimeMs, silence.lastSequenceId, silence.lastSensorTimeMs)

/** Keeps [current] unless [incoming] is at least as new on the Sensor, so a late queued update cannot undo a newer one. */
fun newerReading(current: TrackerReading?, incoming: TrackerReading): TrackerReading =
    if (current == null || !current.isLaterThan(incoming)) incoming else current

/**
 * The alarm conditions that hold at [nowMs]. With nothing heard yet, offline counts from [watchingSinceMs].
 * [active] holds the conditions of the previous evaluation, which decide the clearing margins.
 * [hasRelayConnected] tells whether the relay has been connected since [watchingSinceMs]; until then a relay that is
 * not connected counts as lost only after [RELAY_FIRST_CONNECT_GRACE_MS]. After that, [relayLostSinceMs] is when the
 * connection was lost; it counts after [RELAY_RECONNECT_GRACE_MS] (null: lost long ago).
 * [noGpsSignalSinceMs] is when the tracker started to report no position, or null while it reports one.
 * [silenceCause] is the cause of the relay's silence notice while it holds (ISSUE-NOV10.8-O86), null without one.
 * [lastSensorAlarmAtMs] is when the newest Sensor alarm was heard, Monitor time.
 * [linkBackAtMs] is when the Monitor's own link (relay and internet) last came back, or null if never lost.
 *
 * An unheard tracker (ISSUE-NOV22.10-O137): with the Monitor's own relay or internet down, only that path's alarm;
 * after an empty battery only the battery alarm; after a forced cause (STOP too, ISSUE-DEC24.20-O314), or a silence
 * within [FORCED_AFTER_ALARM_MS] of a Sensor alarm, the forced disconnection; otherwise the lost connection.
 * ISSUE-DEC2.6-O192: the tracker's silence counts only from [linkBackAtMs], since rows could not arrive while the
 * Monitor's own link was down; and a relay lost with the Monitor's internet gives only the internet alarm.
 * ISSUE-DEC13.0-O232: while the Monitor's own link is down or just back, the tracker's state is unknown, so an alarm
 * already raised for its silence ([active]) is kept until a row is heard: a blink of the Monitor's own link neither
 * ends it nor raises it again.
 * ISSUE-DEC29.3-O369: the silence is the Sensor's side only once the relay answered this phone after the Sensor's
 * last row ([relayAnsweredAtMs], see [isSensorSideSilence]) or told of the silence itself; until then the state is
 * unknown as above, so a stall of the Monitor's own link not yet found raises no Sensor alarm.
 */
fun alarmConditions(
    reading: TrackerReading?,
    watchingSinceMs: Long,
    nowMs: Long,
    active: Set<AlarmType>,
    isRelayConnected: Boolean = true,
    hasRelayConnected: Boolean = true,
    relayLostSinceMs: Long? = null,
    isLocalInternet: Boolean = true,
    noGpsSignalSinceMs: Long? = null,
    silenceCause: SilenceCause? = null,
    lastSensorAlarmAtMs: Long? = null,
    linkBackAtMs: Long? = null,
    isOldBreachHeld: Boolean = false,
    relayAnsweredAtMs: Long? = null
): Set<AlarmType> = buildSet {
    val isLinkUp = isRelayConnected && isLocalInternet
    val unheardRaised = active intersect TRACKER_UNHEARD_ALARMS
    if (!isTrackerHeard(reading, watchingSinceMs, nowMs, silenceCause, linkBackAtMs) &&
        isLinkUp && isSensorSideSilence(reading, watchingSinceMs, silenceCause, relayAnsweredAtMs)
    ) {
        val lastHeardMs = reading?.receivedAtMs ?: watchingSinceMs
        val isSoonAfterAlarm = lastSensorAlarmAtMs != null && lastHeardMs - lastSensorAlarmAtMs <= FORCED_AFTER_ALARM_MS
        when {
            // ISSUE-DEC27.16-O353: the backlog tells the silence's past, not its cause: the alarm raised stays as it is.
            reading?.isBacklog == true && unheardRaised.isNotEmpty() -> addAll(unheardRaised)
            silenceCause == SilenceCause.BATTERY_EMPTY -> add(AlarmType.LOW_BATTERY)
            silenceCause?.isForced == true || isSoonAfterAlarm -> add(AlarmType.TRACKER_FORCED_OFFLINE)
            else -> add(AlarmType.TRACKER_OFFLINE)
        }
    } else if (!isTrackerHeard(reading, watchingSinceMs, nowMs, silenceCause)) {
        addAll(unheardRaised)
    }
    if (!isRelayConnected && isLocalInternet) {
        val isLost = if (hasRelayConnected) relayLostSinceMs == null || nowMs - relayLostSinceMs >= RELAY_RECONNECT_GRACE_MS
        else nowMs - watchingSinceMs >= RELAY_FIRST_CONNECT_GRACE_MS
        if (isLost) add(AlarmType.RELAY_DISCONNECTED)
    }
    if (!isLocalInternet) add(AlarmType.LOCAL_INTERNET_OFFLINE)
    if (reading == null) return@buildSet
    val fromRow = rowAlarms(reading, nowMs, active, noGpsSignalSinceMs, isOldBreachHeld)
    // ISSUE-DEC23.20-O285: the relay's replay may be old, so it keeps or ends the alarms its row tells, never raises one;
    // so does the Sensor's backlog (ISSUE-DEC27.16-O353), whose event alarms are raised once as late alarms.
    addAll(if (reading.isRelayReplay || reading.isBacklog) fromRow intersect active else fromRow)
}

/** The alarms [reading] itself tells; see [alarmConditions]. */
private fun rowAlarms(
    reading: TrackerReading,
    nowMs: Long,
    active: Set<AlarmType>,
    noGpsSignalSinceMs: Long?,
    isOldBreachHeld: Boolean
): Set<AlarmType> = buildSet {
    if (nowMs - reading.receivedAtMs < TRACKER_PRESENT_MS && !reading.hasGpsSignal() &&
        noGpsSignalSinceMs != null && nowMs - noGpsSignalSinceMs >= GPS_SIGNAL_LOSS_AFTER_MS
    ) {
        add(AlarmType.GPS_SIGNAL_LOSS)
    }
    // A Sensor violation arrives only as the status of its critical telemetry row (SIMP-NOV8.13-S2).
    SENSOR_VIOLATION_ALARMS[reading.status]?.let(::add)
    if (reading.isSeated) add(AlarmType.SIT_ALERT) // The sit holds while the person sits (ISSUE-NOV29.4-O173).
    // Held until home again; from a Sensor that does not tell it, until acknowledged (ISSUE-DEC2.11-O194).
    if (reading.isHomeBreached == true || isOldBreachHeld) add(AlarmType.GEOFENCE_BREACH)
    // Plugged in, not charging: a held battery is not a cut cable (ISSUE-NOV17.15-O114).
    if (!reading.hasPower) add(AlarmType.POWER_DISCONNECTED)
    if (reading.isNoiseDetectionOff) add(AlarmType.NOISE_DETECTION_OFF)
    if (isLowBattery(reading.batteryLevel, AlarmType.LOW_BATTERY in active)) add(AlarmType.LOW_BATTERY)
    if (isHighTemperature(reading.tempCelsius, AlarmType.HIGH_TEMPERATURE in active)) add(AlarmType.HIGH_TEMPERATURE)
}

/**
 * The tracker is heard: its newest row, or the Monitor's own link coming back ([linkBackAtMs], ISSUE-DEC2.6-O192),
 * is fresh, and no silence notice holds.
 */
fun isTrackerHeard(
    reading: TrackerReading?,
    watchingSinceMs: Long,
    nowMs: Long,
    silenceCause: SilenceCause?,
    linkBackAtMs: Long? = null
): Boolean {
    val heardMs = maxOf(reading?.receivedAtMs ?: watchingSinceMs, linkBackAtMs ?: Long.MIN_VALUE)
    return silenceCause == null && nowMs - heardMs < TRACKER_PRESENT_MS
}

/**
 * The Sensor's silence is on its side (ISSUE-DEC29.3-O369): the relay told of it, or answered this phone at or after
 * the Sensor was last heard, so this phone's own link works. Null [relayAnsweredAtMs]: not tracked, taken as answered.
 */
fun isSensorSideSilence(
    reading: TrackerReading?,
    watchingSinceMs: Long,
    silenceCause: SilenceCause?,
    relayAnsweredAtMs: Long?
): Boolean = silenceCause != null || relayAnsweredAtMs == null ||
    relayAnsweredAtMs >= (reading?.receivedAtMs ?: watchingSinceMs)

/** The alarms of a tracker not heard, kept while the Monitor's own link hides its state (ISSUE-DEC13.0-O232). */
internal val TRACKER_UNHEARD_ALARMS = setOf(AlarmType.TRACKER_FORCED_OFFLINE, AlarmType.TRACKER_OFFLINE)

/** Violation types with an alarm of their own; any other violation is a GPS jump. */
private val SENSOR_VIOLATION_ALARMS = mapOf(
    com.jd.core.shared.GEOFENCE_BREACH_STATUS to AlarmType.GEOFENCE_BREACH,
    com.jd.core.shared.ACOUSTIC_ALERT_STATUS to AlarmType.ACOUSTIC_ALERT,
    com.jd.core.shared.LIGHT_ALERT_STATUS to AlarmType.LIGHT_ALERT,
    com.jd.core.shared.TILT_ALERT_STATUS to AlarmType.TILT_ALERT,
    com.jd.core.shared.LIFT_ALERT_STATUS to AlarmType.LIFT_ALERT,
    com.jd.core.shared.SIT_ALERT_STATUS to AlarmType.SIT_ALERT,
    com.jd.core.shared.VIBRATION_ALERT_STATUS to AlarmType.VIBRATION_ALERT,
    com.jd.core.shared.JAMMING_ALERT_STATUS to AlarmType.JAMMING_SUSPECTED
)

/** The detail [reading] tells for the Sensor alarm it carries, by the alarm's type (ISSUE-DEC26.3-O332). */
internal fun sensorAlarmDetails(reading: TrackerReading?): Map<AlarmType, UserText> {
    val detail = reading?.alertDetail ?: return emptyMap()
    val type = SENSOR_VIOLATION_ALARMS[reading.status] ?: return emptyMap()
    return mapOf(type to detail)
}

/** The alarm a Sensor violation of [type] raises (ISSUE-NOV23.4-O139: the Events list matches the two). */
fun violationAlarm(type: String): AlarmType = SENSOR_VIOLATION_ALARMS[type] ?: AlarmType.GPS_JUMP

/**
 * One raised alarm. [isActive] is false once its condition has cleared, which only an event alarm outlives.
 * [acknowledgedAtMs] starts an acknowledged alarm's repeat ([AlarmType.repeatsAfterAcknowledged]). [isSilent]: the siren does not sound
 * for it, by the settings of the newest evaluation (ISSUE-DEC4.0-O200). [isInhibited]: its type's switch is off
 * (ISSUE-DEC6.1-O205).
 */
data class Alarm(
    val type: AlarmType,
    val raisedAtMs: Long,
    val isActive: Boolean,
    val isAcknowledged: Boolean,
    val acknowledgedAtMs: Long? = null,
    val isSilent: Boolean = false,
    val isInhibited: Boolean = false,
    /** What the Sensor measured for it, such as a lift's height; null when it told nothing (ISSUE-DEC26.3-O332). */
    val detail: UserText? = null,
    /** When its condition began on the Sensor, for a level alarm whose Sensor tells it (ISSUE-DEC27.12-O349). */
    val since: AlarmSince? = null,
    /** When it last rang: its raise, its repeat or its reminder (ISSUE-DEC27.16-O358). */
    val rungAtMs: Long = raisedAtMs
) {
    /** When its condition began: the Sensor's start of it, never after the raise, else the raise. */
    val sinceMs: Long get() = since?.atMs?.coerceAtMost(raisedAtMs) ?: raisedAtMs

    fun isDueAgain(nowMs: Long): Boolean =
        type.repeatsAfterAcknowledged && isAcknowledged && acknowledgedAtMs != null && nowMs - acknowledgedAtMs >= ALARM_REPEAT_MS

    /** A pending alarm, event or state, rings again until acknowledged (ISSUE-DEC27.16-O358). */
    fun isReminderDue(nowMs: Long): Boolean = !isAcknowledged && nowMs - rungAtMs >= ALARM_REPEAT_MS
}

/**
 * Every raised alarm. An alarm is raised when its condition starts to hold. An event alarm stays until it is
 * acknowledged, even if its condition clears first; a new incident while it waits replaces it, raised anew
 * (ISSUE-DEC26.2-O329); a state alarm ends as soon as its condition clears, acknowledged
 * or not (ISSUE-NOV17.10-O110). An acknowledged alarm is raised again only after its condition has cleared.
 * The settings never drop an alarm. The Siren box only makes it silent ([Alarm.isSilent], ISSUE-DEC4.0-O200); a
 * switched-off type is inhibited ([Alarm.isInhibited], ISSUE-DEC6.1-O205): recorded, yet counted as acknowledged without
 * a repeat, so it is never pending. [isAlertScreenOn]: the Red alert screen box (ISSUE-DEC6.1-O204).
 *
 * [isTrackerOnline] tells whether the tracker is heard, whatever the alarm settings, so the Events log records its
 * going offline and returning also with the alarm muted (ISSUE-NOV15.4-O98 part 2); null until it is first heard.
 * Unchanged while the Monitor's own link hides the tracker's state (ISSUE-DEC23.14-O281).
 * [sitEnd] is the sitting period's end the newest row reports, for the sit alarm's end (ISSUE-NOV29.4-O173).
 * [tamperFinding] is the evidence of the newest tamper suspicion raised or grown (ISSUE-NOV25.9-O140).
 * [isJammingSuspected]: the newest rows show the satellites and the cellular network fallen together (ISSUE-DEC1.2-O184),
 * so a silence or a GPS loss that follows reads `JAMMED?`.
 * [trackerHeardAtMs] is when the tracker was last heard (ISSUE-DEC24.0-O289): Monitor time for a live row; for the
 * relay's replay or silence notice, the only news after a Monitor restart, the Sensor's own time; null before either.
 * [backlogAtMs]: the newest row is the Sensor's backlog, taken then, Monitor time (ISSUE-DEC27.16-O353): an alarm it
 * ends ended then.
 */
data class AlarmBook(
    val alarms: List<Alarm> = emptyList(),
    val isTrackerOnline: Boolean? = null,
    val trackerHeardAtMs: Long? = null,
    val sitEnd: SitEnd? = null,
    val tamperFinding: TamperFinding? = null,
    val isAlertScreenOn: Boolean = true,
    val isJammingSuspected: Boolean = false,
    val backlogAtMs: Long? = null
) {
    val conditions: Set<AlarmType> get() = alarms.filter { it.isActive }.mapTo(mutableSetOf()) { it.type }
    val pending: List<Alarm> get() = alarms.filter { !it.isAcknowledged }

    /**
     * When [alarm]'s condition began: its raise, or for an unheard tracker the last thing received, [trackerHeardAtMs]:
     * its length is the whole time without a real-time connection, as the Events line tells it (ISSUE-DEC29.2-O368), and
     * a restarted Monitor that raises it anew keeps it (ISSUE-DEC24.0-O289).
     */
    fun heldSinceMs(alarm: Alarm): Long {
        val heardAtMs = trackerHeardAtMs ?: return alarm.sinceMs
        return if (alarm.type in TRACKER_UNHEARD_ALARMS) minOf(alarm.raisedAtMs, heardAtMs)
        else alarm.sinceMs
    }

    /** The pending alarms the siren sounds for (ISSUE-DEC4.0-O200). */
    val sounding: List<Alarm> get() = pending.filter { !it.isSilent }
    val needsSiren: Boolean get() = sounding.isNotEmpty()

    /**
     * Alarm types with an alarm pending here but not in [previous]: newly raised, raised again after an acknowledgement,
     * a new incident of an event alarm still waiting (ISSUE-DEC26.2-O329), or rung again as a reminder (ISSUE-DEC27.16-O358).
     */
    fun newlyPendingTypes(previous: AlarmBook): Set<AlarmType> {
        val before = previous.pending.mapTo(HashSet()) { Triple(it.type, it.raisedAtMs, it.rungAtMs) }
        return pending.filter { Triple(it.type, it.raisedAtMs, it.rungAtMs) !in before }.mapTo(mutableSetOf()) { it.type }
    }

    /**
     * The [newlyPendingTypes] the siren sounds for. A pending alarm that only stops being silent (Silent turned off)
     * is not among them, so it starts no siren (ISSUE-DEC4.0-O200).
     */
    fun newlySoundingTypes(previous: AlarmBook): Set<AlarmType> =
        newlyPendingTypes(previous).filterTo(mutableSetOf()) { type -> sounding.any { it.type == type } }

    /**
     * [details]: what the Sensor measured for an alarm raised now, by type (ISSUE-DEC26.3-O332). [since]: when the
     * level conditions began on the Sensor (ISSUE-DEC27.12-O349), the newest told kept on a held alarm.
     */
    fun update(
        holding: Set<AlarmType>,
        settings: AlertSettings,
        nowMs: Long,
        details: Map<AlarmType, UserText> = emptyMap(),
        since: Map<AlarmType, AlarmSince> = emptyMap()
    ): AlarmBook {
        val kept = alarms.mapNotNull { alarm ->
            when {
                alarm.type in holding && alarm.isDueAgain(nowMs) ->
                    alarm.copy(isActive = true, isAcknowledged = false, acknowledgedAtMs = null, rungAtMs = nowMs)
                // A new incident of an event alarm still waiting is raised anew below, so it is announced (ISSUE-DEC26.2-O329).
                alarm.type in holding && !alarm.isActive && !alarm.isAcknowledged -> null
                alarm.type in holding -> alarm.copy(isActive = true, since = since[alarm.type] ?: alarm.since)
                alarm.isAcknowledged || !alarm.type.isEvent -> null
                else -> alarm.copy(isActive = false)
            }
        }.map { it.following(settings) }
            .map { if (it.isReminderDue(nowMs)) it.copy(rungAtMs = nowMs) else it }
        val raised = (holding - kept.mapTo(mutableSetOf()) { it.type })
            .sortedBy { it.ordinal }
            .map { Alarm(it, nowMs, isActive = true, isAcknowledged = false, detail = details[it], since = since[it]).following(settings) }
        return copy(alarms = kept + raised, isAlertScreenOn = settings.alertScreen)
    }

    /** An inhibited alarm counts as acknowledged, with no time, so it is never pending and never repeats. */
    private fun Alarm.following(settings: AlertSettings): Alarm {
        val isInhibited = !settings.allows(type)
        return copy(
            isSilent = !settings.sounds(type),
            isInhibited = isInhibited,
            isAcknowledged = isAcknowledged || isInhibited,
            acknowledgedAtMs = if (isInhibited) null else acknowledgedAtMs
        )
    }

    /** [nowMs] starts the repeat of an alarm that has one; an alarm already acknowledged keeps its time. */
    fun acknowledge(nowMs: Long? = null): AlarmBook = copy(
        alarms = alarms.filter { it.isActive }
            .map { if (it.isAcknowledged) it else it.copy(isAcknowledged = true, acknowledgedAtMs = nowMs) }
    )
}

/** Emits once a second, so a tracker that goes silent is noticed without new telemetry. */
fun secondTicks(): Flow<Unit> = flow {
    while (true) {
        emit(Unit)
        delay(1.seconds)
    }
}

/**
 * The alarm book of the paired tracker, re-evaluated at [clock] time on every reading, settings change, and tick.
 * A new pairing starts an empty book, and nothing is evaluated before the saved settings are known, so a
 * switched-off alarm cannot sound at start. Each [acknowledgements] event acknowledges the book as it stands.
 *
 * Each of [silences], the relay's notice that the tracker went silent, holds the tracker offline until a row newer
 * than the notice's last row arrives, in the Sensor's order, see [isLaterOnSensor] (ISSUE-NOV10.8-O86). So the relay's replay of that last
 * row on joining does not end it, and a notice about rows this Monitor has already outrun is ignored.
 *
 * Tamper suspicion (ISSUE-NOV25.9-O140): each new row's detection and held-back alerts, and the tracker going unheard,
 * are evidence of a [TamperWatch], also from silent alarms; its finding holds [AlarmType.TAMPER_SUSPECTED] for one
 * evaluation, like an event row, so the alarm stays until acknowledged and an acknowledged one returns only on growth.
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun alarmBooks(
    target: Flow<String?>,
    telemetry: Flow<LocationUpdate>,
    settings: Flow<AlertSettings>,
    ticks: Flow<Unit>,
    acknowledgements: Flow<Unit>,
    isRelayConnected: Flow<Boolean> = flowOf(true),
    isLocalInternet: Flow<Boolean> = flowOf(true),
    silences: Flow<SensorSilence> = flowOf(),
    relayAnsweredAtMs: Flow<Long>? = null,
    clock: () -> Long
): Flow<AlarmBook> = target.flatMapLatest { trackerId ->
    if (trackerId == null) return@flatMapLatest flowOf(AlarmBook())
    val watchingSinceMs = clock()
    merge(
        telemetry.filter { it.deviceId == trackerId }.map { BookEvent.Reading(it.toTrackerReading(clock())) },
        silences.filter { it.trackerId == trackerId }.map { BookEvent.Silence(it) },
        settings.map { BookEvent.Settings(it) },
        ticks.map { BookEvent.Tick },
        acknowledgements.map { BookEvent.Acknowledge },
        isRelayConnected.map { BookEvent.RelayConnection(it) },
        isLocalInternet.map { BookEvent.LocalInternet(it) },
        relayAnsweredAtMs?.map { BookEvent.RelayAnswered(it) } ?: flowOf()
    ).scan(WatchState(relayAnsweredAtMs = if (relayAnsweredAtMs == null) null else 0L)) { state, event ->
        val next = when (event) {
            is BookEvent.Reading -> {
                // A row that does not tell the breach (backfill) keeps the one known (ISSUE-DEC2.11-O194).
                val told = if (event.reading.isHomeBreached != null) event.reading
                else event.reading.copy(isHomeBreached = state.reading?.isHomeBreached)
                // A replay of a row already read must not turn the live row into a replay (ISSUE-DEC23.20-O285).
                if (told.isRelayReplay && state.reading != null && !told.isLaterThan(state.reading)) {
                    return@scan state
                }
                val reading = newerReading(state.reading, told)
                // A copy of a row already read (relay and push) is no new evidence, nor is the relay's replay (O285).
                val isNew = (state.reading == null || event.reading.isLaterThan(state.reading)) &&
                    !told.isRelayReplay
                // ISSUE-DEC26.3-O333: an alarm row read after a later row (its pushed copy after a lost socket copy, a
                // queued row after a live one) still raises its alarm, once; a copy of an alarm row already read does not.
                val isAlarmRow = told.status in SENSOR_VIOLATION_ALARMS && !told.isRelayReplay
                val isUnheardAlarm = isAlarmRow && told.sensorTimeMs !in state.heardAlarmTimes
                // ISSUE-DEC27.16-O353: a backlog alarm is raised as a late one, once while its type waits, so a long
                // backlog does not raise it anew for every incident; the Events list has each from the Sensor.
                val isBacklogAlarm = isUnheardAlarm && told.isBacklog &&
                    state.book.pending.none { it.type == SENSOR_VIOLATION_ALARMS[told.status] }
                val isLateAlarm = isUnheardAlarm && !told.isBacklog && !isNew && reading !== told || isBacklogAlarm
                val isEvidence = isNew || isLateAlarm
                // A breach from a Sensor that does not tell its end (before Dec2.12) holds until acknowledged.
                val isOldBreach = isNew && told.isHomeBreached == null && told.status == com.jd.core.shared.GEOFENCE_BREACH_STATUS
                state.copy(
                    reading = reading,
                    lateAlarm = if (isLateAlarm) told else null,
                    heardAlarmTimes = if (isUnheardAlarm) (state.heardAlarmTimes + told.sensorTimeMs).takeLast(HEARD_ALARMS_KEPT)
                    else state.heardAlarmTimes,
                    radio = if (isNew) state.radio.withRow(event.reading) else state.radio,
                    isOldBreachHeld = (state.isOldBreachHeld || isOldBreach) && reading.isHomeBreached == null,
                    tamper = if (isEvidence) state.tamper.onRow(event.reading.status, event.reading.receivedAtMs)
                    else state.tamper,
                    noGpsSignalSinceMs = if (reading.hasGpsSignal()) null else state.noGpsSignalSinceMs ?: reading.receivedAtMs,
                    silence = state.silence?.takeIf { !reading.isAfter(it) },
                    lastSensorAlarmAtMs = if (event.reading.status in SENSOR_VIOLATION_ALARMS) event.reading.receivedAtMs
                    else state.lastSensorAlarmAtMs
                )
            }
            is BookEvent.Silence -> {
                if (state.reading != null && state.reading.isAfter(event.silence)) state
                else state.copy(silence = event.silence)
            }
            is BookEvent.Settings -> state.copy(settings = event.settings)
            BookEvent.Tick -> state
            BookEvent.Acknowledge -> state.copy(
                book = state.book.acknowledge(clock()),
                isOldBreachHeld = state.isOldBreachHeld && state.book.pending.none { it.type == AlarmType.GEOFENCE_BREACH }
            )
            is BookEvent.RelayAnswered -> state.copy(relayAnsweredAtMs = event.atMs)
            is BookEvent.RelayConnection -> state.copy(
                isRelayConnected = event.isConnected,
                hasRelayConnected = state.hasRelayConnected || event.isConnected,
                relayLostSinceMs = if (event.isConnected) null else state.relayLostSinceMs ?: clock()
            )
            // The relay's reconnect grace starts again when the internet returns (ISSUE-DEC2.6-O192).
            is BookEvent.LocalInternet -> state.copy(
                isLocalInternet = event.isConnected,
                relayLostSinceMs = if (event.isConnected && !state.isLocalInternet && state.relayLostSinceMs != null) clock()
                else state.relayLostSinceMs
            )
        }.let {
            val wasLinked = state.isRelayConnected && state.isLocalInternet
            if (!wasLinked && it.isRelayConnected && it.isLocalInternet) it.copy(linkBackAtMs = clock()) else it
        }
        val alertSettings = next.settings ?: return@scan next
        val nowMs = clock()
        val holding = alarmConditions(
            next.reading,
            watchingSinceMs,
            nowMs,
            next.book.conditions,
            isRelayConnected = next.isRelayConnected,
            hasRelayConnected = next.hasRelayConnected,
            relayLostSinceMs = next.relayLostSinceMs,
            isLocalInternet = next.isLocalInternet,
            noGpsSignalSinceMs = next.noGpsSignalSinceMs,
            silenceCause = next.silence?.cause,
            lastSensorAlarmAtMs = next.lastSensorAlarmAtMs,
            linkBackAtMs = next.linkBackAtMs,
            isOldBreachHeld = next.isOldBreachHeld,
            relayAnsweredAtMs = next.relayAnsweredAtMs
        )
        // ISSUE-DEC23.14-O281: unheard only as the silence alarm counts it; while the Monitor's own link is down or
        // just back the tracker's state is unknown, so the last known state is kept and no Events line is written.
        val isHeard = isTrackerHeard(next.reading, watchingSinceMs, nowMs, next.silence?.cause)
        val isSilent = next.isRelayConnected && next.isLocalInternet &&
            !isTrackerHeard(next.reading, watchingSinceMs, nowMs, next.silence?.cause, next.linkBackAtMs) &&
            isSensorSideSilence(next.reading, watchingSinceMs, next.silence?.cause, next.relayAnsweredAtMs)
        // ISSUE-DEC23.20-O286: online only once the Sensor itself is heard: no row yet, or the relay's replay, is not it.
        val isOnline = when {
            isHeard && next.reading?.isRelayReplay == false -> true
            isSilent -> next.book.isTrackerOnline?.let { false }
            else -> next.book.isTrackerOnline
        }
        val isOffline = AlarmType.TRACKER_OFFLINE in holding || AlarmType.TRACKER_FORCED_OFFLINE in holding
        val (tamper, finding) = next.tamper.onLink(isOffline, nowMs)
            .evaluate(nowMs, tamperLimitForSensitivity(alertSettings.tamperSensitivity))
        // A late alarm row's event alarm holds for this evaluation only, like an alarm row's own (ISSUE-DEC26.3-O333).
        val lateAlarm = next.lateAlarm?.let { SENSOR_VIOLATION_ALARMS[it.status] }?.takeIf { it.isEvent }
        // A backlog alarm tells when the Sensor detected it (ISSUE-DEC27.16-O353).
        val offlineSince = next.lateAlarm?.takeIf { it.isBacklog && lateAlarm != null }
            ?.let { mapOf(lateAlarm!! to AlarmSince(it.receivedAtMs, isWhileOffline = true)) }.orEmpty()
        val withLate = if (lateAlarm != null) holding + lateAlarm else holding
        val withTamper = if (finding != null) withLate + AlarmType.TAMPER_SUSPECTED else withLate
        val reading = next.reading
        val heardAtMs = listOfNotNull(
            reading?.let { if (it.isRelayReplay) it.sensorTimeMs else it.receivedAtMs },
            next.silence?.lastSensorTimeMs
        ).maxOrNull()?.coerceAtMost(nowMs)
        next.copy(
            tamper = tamper,
            lateAlarm = null,
            book = next.book.update(
                withTamper, alertSettings, nowMs,
                sensorAlarmDetails(next.lateAlarm) + sensorAlarmDetails(next.reading), next.reading?.levelSince.orEmpty() + offlineSince
            )
                .copy(
                    isTrackerOnline = isOnline, trackerHeardAtMs = heardAtMs,
                    sitEnd = next.reading?.sitEnd, tamperFinding = finding ?: next.book.tamperFinding,
                    isJammingSuspected = JammingJudge.bothFell(next.radio) != null,
                    backlogAtMs = reading?.takeIf { it.isBacklog }?.receivedAtMs
                )
        )
    }.map { it.book }
}.distinctUntilChanged()

/** Alarm rows remembered by their Sensor time, so a late copy of one already read raises nothing (ISSUE-DEC26.3-O333). */
private const val HEARD_ALARMS_KEPT = 64

private data class WatchState(
    val reading: TrackerReading? = null,
    /** An alarm row read after a later row, held for the evaluation of its own event (ISSUE-DEC26.3-O333). */
    val lateAlarm: TrackerReading? = null,
    /** The Sensor times of the newest alarm rows read (ISSUE-DEC26.3-O333). */
    val heardAlarmTimes: List<Long> = emptyList(),
    val settings: AlertSettings? = null,
    val book: AlarmBook = AlarmBook(),
    val isRelayConnected: Boolean = true,
    val hasRelayConnected: Boolean = false,
    /** When the relay connection was lost, or null while it is connected. */
    val relayLostSinceMs: Long? = null,
    val isLocalInternet: Boolean = true,
    val noGpsSignalSinceMs: Long? = null,
    /** The relay's silence notice while it holds; a row newer than its last row, on the tracker's clock, ends it. */
    val silence: SensorSilence? = null,
    /** When the newest Sensor alarm was heard, Monitor time (ISSUE-NOV22.10-O137). */
    val lastSensorAlarmAtMs: Long? = null,
    /** When the Monitor's own link (relay and internet) last came back (ISSUE-DEC2.6-O192). */
    val linkBackAtMs: Long? = null,
    /** When the relay last answered this phone, null when not tracked (ISSUE-DEC29.3-O369). */
    val relayAnsweredAtMs: Long? = null,
    /** A breach from a Sensor before Dec2.12 waits for its acknowledgement (ISSUE-DEC2.11-O194). */
    val isOldBreachHeld: Boolean = false,
    val tamper: TamperWatch = TamperWatch(),
    /** The newest live rows' signals, Monitor time, for [AlarmBook.isJammingSuspected] (ISSUE-DEC1.2-O184). */
    val radio: List<RadioSample> = emptyList()
)

/**
 * These samples with [row]'s signals, the stillness unknown here, so taken as still; rows older than the jamming
 * check's span are dropped. A row without the satellites' signal (backfill, an older Sensor) adds nothing.
 */
internal fun List<RadioSample>.withRow(row: TrackerReading): List<RadioSample> {
    val cn0 = row.gnssCn0DbHz ?: return this
    val sample = RadioSample(row.receivedAtMs, cn0, row.cellDbm, row.isCellNoService)
    return filter { sample.atMs - it.atMs <= JAMMING_BEFORE_FROM_MS } + sample
}

private sealed interface BookEvent {
    data class Reading(val reading: TrackerReading) : BookEvent
    data class Silence(val silence: SensorSilence) : BookEvent
    data class Settings(val settings: AlertSettings) : BookEvent
    data object Tick : BookEvent
    data object Acknowledge : BookEvent
    data class RelayConnection(val isConnected: Boolean) : BookEvent
    data class RelayAnswered(val atMs: Long) : BookEvent
    data class LocalInternet(val isConnected: Boolean) : BookEvent
}

