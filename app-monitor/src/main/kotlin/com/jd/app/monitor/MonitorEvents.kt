package com.jd.app.monitor

import com.jd.core.shared.AlertSettings
import com.jd.core.shared.EventEntry
import com.jd.core.shared.EventLevel
import com.jd.core.shared.EventSource
import com.jd.core.shared.GeofenceConfig
import com.jd.core.shared.activePlacement
import com.jd.core.shared.durationText
import com.jd.core.shared.lightLimitLabel
import com.jd.core.shared.noiseLimitLabel
import com.jd.core.shared.tamperLimitLabel
import com.jd.core.shared.tiltLimitLabel
import com.jd.core.shared.vibrationLimitLabel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * An event to record: its level and text (ISSUE-NOV10.8-O84), its time if it happened before now (ISSUE-NOV29.4-O173),
 * and the [AlarmType.name] of an alarm's raise or end as its [EventEntry.kind] (ISSUE-DEC1.2-O185), so the code reads
 * the type and the wording stays free.
 */
data class LoggedEvent(val level: EventLevel, val message: String, val atMs: Long? = null, val kind: String? = null)

/**
 * The events between two alarm books (ISSUE-NOV10.8-O84): each newly raised alarm, and each condition that no longer
 * holds; and the tracker going offline or returning (ISSUE-NOV15.4-O98 part 2). Acknowledgements are recorded where
 * the user gives them. An alarm raised with the Siren box unchecked reads `Alarm: <type> (silent)`, so the list tells
 * which alarms sounded (ISSUE-DEC4.0-O200); one with its switch off `Alarm: <type> (inhibited)` (ISSUE-DEC6.1-O205).
 * An end is a detail (ISSUE-NOV23.4-O139): the list shows the alarm, and its end only under All. The end of a state
 * alarm at [nowMs] says how long its condition held (ISSUE-NOV25.22-O147): `Ended: <type>, for 3 min 5 s`; an event
 * alarm's condition holds only for its one telemetry row, so its end names no length. The sit's holds for the Sensor's
 * sitting period (ISSUE-NOV29.4-O173): its end, which the Sensor finds minutes later, gives the Sensor's length and is
 * dated to the stand-up or the last movement; a period without a reported end (a service restart) names no length.
 * A tamper suspicion raised or grown is followed by its evidence (ISSUE-NOV25.9-O140).
 * An acknowledged alarm raised again by its repeat is an alarm line with its cause (ISSUE-DEC2.11-O194):
 * `Alarm: <type>, again: <cause>`.
 */
fun alarmEvents(previous: AlarmBook, current: AlarmBook, nowMs: Long): List<LoggedEvent> {
    val known = previous.alarms.mapTo(HashSet()) { it.type to it.raisedAtMs }
    val raised = current.alarms.filter { (it.type to it.raisedAtMs) !in known }
        .map { LoggedEvent(EventLevel.ALARM, raisedMessage(it), kind = it.type.name) }
    val acknowledged = previous.alarms.filter { it.isAcknowledged }.mapTo(HashSet()) { it.type to it.raisedAtMs }
    val repeated = current.alarms.filter { !it.isAcknowledged && (it.type to it.raisedAtMs) in acknowledged }
        .map { LoggedEvent(EventLevel.ALARM, "${raisedMessage(it)}$REPEAT_INFIX${it.type.repeatCause}", kind = it.type.name) }
    val ended = previous.alarms.filter { it.isActive && it.type !in current.conditions }.sortedBy { it.type.ordinal }
        .map { alarm ->
            val sitEnd = current.sitEnd?.takeIf { alarm.type == AlarmType.SIT_ALERT }
            val length = when {
                sitEnd != null -> ", for ${durationText(sitEnd.lengthMs)}"
                alarm.type.isEvent -> ""
                else -> ", for ${durationText(nowMs - alarm.raisedAtMs)}"
            }
            LoggedEvent(
                EventLevel.DETAIL, "$ENDED_PREFIX${alarm.type.title}$length", sitEnd?.atMs?.coerceIn(alarm.raisedAtMs, nowMs),
                kind = alarm.type.name
            )
        }
    val tamper = current.tamperFinding
        ?.takeIf { it != previous.tamperFinding && AlarmType.TAMPER_SUSPECTED in current.conditions }
        ?.let { LoggedEvent(EventLevel.INFO, it.text) }
    return raised + repeated + listOfNotNull(tamper) + ended + listOfNotNull(trackerLinkEvent(previous.isTrackerOnline, current.isTrackerOnline))
}

/** A change of the tracker being heard; none before it is first heard, nor when a new pairing starts over. */
fun trackerLinkEvent(previous: Boolean?, current: Boolean?): LoggedEvent? = when {
    current == null || current == previous -> null
    current -> LoggedEvent(EventLevel.INFO, "Sensor online")
    else -> LoggedEvent(EventLevel.WARNING, "Sensor offline: nothing received for ${TRACKER_PRESENT_MS / 1000} s or the relay reported it silent")
}

fun alarmMessage(type: AlarmType): String = "$ALARM_PREFIX${type.title}"

/** Marks a repeat's alarm line; the map finds the breach reminders by it (ISSUE-DEC6.4-O209). */
const val REPEAT_INFIX = ", again: "

private fun raisedMessage(alarm: Alarm): String = alarmMessage(alarm.type) + when {
    alarm.isInhibited -> INHIBITED_SUFFIX
    alarm.isSilent -> SILENT_SUFFIX
    else -> ""
}

/**
 * The type of a Monitor alarm's raise (an ALARM event) or end (a DETAIL event) by its kind (ISSUE-DEC1.2-O185); an
 * event recorded before the kind is read by its text. Null for any other event.
 */
fun EventEntry.alarmType(): AlarmType? {
    if (source != EventSource.MONITOR) return null
    kind?.let { kind -> return AlarmType.entries.firstOrNull { it.name == kind } }
    return when (level) {
        EventLevel.ALARM -> AlarmType.entries.firstOrNull { alarmMessage(it) == message }
        EventLevel.DETAIL -> AlarmType.entries.firstOrNull { isEndOf(message, it.title) }
        else -> null
    }
}

/** The event of an acknowledgement, a detail (ISSUE-NOV23.4-O139), or null when no alarm was waiting for one. */
fun acknowledgementEvent(book: AlarmBook): LoggedEvent? =
    book.pending.takeIf { it.isNotEmpty() }
        ?.let { pending -> LoggedEvent(EventLevel.DETAIL, "$ACKNOWLEDGED_PREFIX${pending.joinToString { it.type.title }}") }

/** A Monitor alarm answers a Sensor alarm raised up to this long before it, on the Sensor's clock... */
const val ECHO_AFTER_MS = 5 * 60_000L

/** ...or this long after it, for the difference of the two phones' clocks. */
const val ECHO_BEFORE_MS = 60_000L

/**
 * The Sensor alarms the Monitor answered with its own alarm of the same kind (ISSUE-NOV23.4-O139), listed only under
 * All, so an alarm shows as one line, the Monitor's. A Sensor alarm the Monitor did not answer (learned after the
 * alarm window) stays listed, and so does one from a Sensor before Nov23.4, which names no kind.
 */
fun echoedSensorAlarms(events: List<EventEntry>): Set<String> {
    val raised = events.filter { it.source == EventSource.MONITOR && it.level == EventLevel.ALARM }
    if (raised.isEmpty()) return emptySet()
    return events.filter { sensor ->
        val kind = sensor.kind
        sensor.source == EventSource.SENSOR && sensor.level == EventLevel.ALARM && kind != null &&
            violationAlarm(kind).let { type ->
                raised.any { it.alarmType() == type && it.timestampMs - sensor.timestampMs in -ECHO_BEFORE_MS..ECHO_AFTER_MS }
            }
    }.mapTo(HashSet()) { it.id }
}

/**
 * The one-line text of a Monitor alarm (SIMP-NOV25.0-S1), by event id: one both ended and acknowledged reads
 * `Alarm: <type>, ended hh:mm, acknowledged hh:mm`, a lasting alarm's end with its length (ISSUE-NOV25.22-O147:
 * `ended hh:mm after 3 min 5 s`, the recorded end's length, the sit's since ISSUE-NOV29.4-O173); the newest lasting
 * alarm ([AlarmType.lasts]) of its type whose condition is among [activeTypes] reads
 * `Alarm: <type>, still active`, with its acknowledgement if given. Its end and acknowledgement are the first of each,
 * for its type, after it and before the next alarm of that type; any other alarm keeps its own text. Display only:
 * under Alarms and Main the list shows this text, under All the separate events as recorded.
 */
fun finishedAlarmTexts(
    events: List<EventEntry>,
    activeTypes: Set<AlarmType> = emptySet(),
    formatTime: (Long) -> String = ::shortTime
): Map<String, String> {
    val monitor = events.filter { it.source == EventSource.MONITOR }.sortedBy { it.timestampMs }
    val result = HashMap<String, String>()
    monitor.forEachIndexed { index, alarm ->
        if (alarm.level != EventLevel.ALARM) return@forEachIndexed
        val type = alarm.alarmType() ?: return@forEachIndexed
        val later = monitor.drop(index + 1)
        val after = later.takeWhile { it.level != EventLevel.ALARM || it.alarmType() != type }
        val ended = after.firstOrNull { it.level == EventLevel.DETAIL && it.alarmType() == type }
        val acknowledged = after.firstOrNull {
            it.level == EventLevel.DETAIL && it.message.startsWith(ACKNOWLEDGED_PREFIX) &&
                type.title in it.message.removePrefix(ACKNOWLEDGED_PREFIX).split(", ")
        }
        val acknowledgedText = acknowledged?.let { ", acknowledged ${formatTime(it.timestampMs)}" }
        when {
            ended != null && acknowledged != null -> {
                val length = recordedLength(ended.message)
                    ?: durationText(ended.timestampMs - alarm.timestampMs).takeIf { !type.isEvent } // Before O147.
                val lengthText = length?.let { " after $it" }.orEmpty()
                result[alarm.id] = "${alarm.message}, ended ${formatTime(ended.timestampMs)}$lengthText${acknowledgedText.orEmpty()}"
            }
            ended == null && type.lasts && type in activeTypes && after.size == later.size ->
                result[alarm.id] = "${alarm.message}, still active${acknowledgedText.orEmpty()}"
        }
    }
    return result
}

/** An end as recorded since ISSUE-NOV25.22-O147 (`Ended: <type>, for ...`) or before it (`Ended: <type>`). */
private fun isEndOf(message: String, title: String): Boolean =
    message == "$ENDED_PREFIX$title" || message.startsWith("$ENDED_PREFIX$title, ")

/** The length an end names (`Ended: <type>, for 3 min 5 s`), or null for an end recorded without one. */
private fun recordedLength(message: String): String? =
    message.takeIf { it.startsWith(ENDED_PREFIX) }?.substringAfter(LENGTH_PREFIX, "")?.takeIf { it.isNotEmpty() }

private fun shortTime(timeMs: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timeMs))

private const val ALARM_PREFIX = "Alarm: "
private const val SILENT_SUFFIX = " (silent)"
private const val INHIBITED_SUFFIX = " (inhibited)"
private const val ENDED_PREFIX = "Ended: "
private const val ACKNOWLEDGED_PREFIX = "Acknowledged: "
private const val LENGTH_PREFIX = ", for "

/**
 * One line naming what a save changed in the alert and siren settings, or null when nothing listed changed
 * (ISSUE-DEC4.0-O201): `Settings: Siren off, Tilt Angle Detection Sensor off`, so the Events tell why alarms went
 * silent or loud. The volumes and the traffic plan, saved at each slider step or typed digit, are left out.
 */
fun settingsChangeEvent(before: AlertSettings, after: AlertSettings): LoggedEvent? {
    val changes = SETTING_TEXTS.mapNotNull { (label, text) -> text(after).takeIf { it != text(before) }?.let { "$label $it" } }
    return changes.takeIf { it.isNotEmpty() }?.let { LoggedEvent(EventLevel.INFO, "$SETTINGS_PREFIX${it.joinToString()}") }
}

/** The home radius set on this Monitor, when it changed (ISSUE-DEC4.0-O201). */
fun radiusChangeEvent(before: GeofenceConfig, after: GeofenceConfig): LoggedEvent? =
    after.radiusMeters.toInt().takeIf { it != before.radiusMeters.toInt() }
        ?.let { LoggedEvent(EventLevel.INFO, "${SETTINGS_PREFIX}Home radius $it m") }

private fun onOff(isOn: Boolean): String = if (isOn) "on" else "off"

/** Each listed setting as the Events name it, and its value as text; the labels follow the settings screens. */
private val SETTING_TEXTS: List<Pair<String, (AlertSettings) -> String>> = listOf(
    "Siren" to { onOff(!it.globalMute) },
    "Red alert screen" to { onOff(it.alertScreen) },
    "Local Internet Offline" to { onOff(it.localInternet) },
    "Relay Server Disconnected" to { onOff(it.relayConnection) },
    "Peer Connection Offline" to { onOff(it.serverConnection) },
    "GNSS Signal Loss" to { onOff(it.signalLoss) },
    "Jammer / GPS Jump Detection" to { onOff(it.jammerDetection) },
    "Geofence Boundary Breach" to { onOff(it.distance) },
    "GPS Telemetry Stall" to { onOff(it.gpsStalling) },
    "Long Telemetry Time Gap" to { onOff(it.longTimeGap) },
    "Power Disconnected" to { onOff(it.power) },
    "Low Battery Level" to { onOff(it.lowBattery) },
    "Steep Battery Discharge" to { onOff(it.batteryHealth) },
    "High Device Temperature" to { onOff(it.highTemperature) },
    "System Storage Space Low" to { onOff(it.systemStorageLow) },
    "Tamper Suspected" to { onOff(it.tamperSuspicion) },
    "Tamper score limit" to { tamperLimitLabel(it.tamperSensitivity) },
    "Sit / Seat Occupied Sensor" to { onOff(it.sitAlert) },
    "Placement" to { it.activePlacement().label },
    "Tamper / Vibration Sensor" to { onOff(it.tamperAlert) },
    "Vibration limit" to { vibrationLimitLabel(it.vibrationSensitivity) },
    "Tilt Angle Detection Sensor" to { onOff(it.tiltAlert) },
    "Tilt limit" to { tiltLimitLabel(it.tiltSensitivity) },
    "Use Microphone" to { onOff(it.useMicrophone) },
    "Acoustic / Microphone Noise Sensor" to { onOff(it.acousticAlert) },
    "Noise limit" to { noiseLimitLabel(it.noiseSensitivity) },
    "Ambient Light Sensor" to { onOff(it.lightAlert) },
    "Light limit" to { lightLimitLabel(it.lightSensitivity) },
    "Lift / Height Change Sensor" to { onOff(it.liftAlert) },
    "Siren wave" to { it.sirenType },
    "Haptic vibration" to { onOff(it.vibrationEnabled) },
    "Override Do Not Disturb" to { onOff(it.overrideSilence) },
    "Maximum volume" to { onOff(it.useMaxVolume) },
    "Volume" to { if (it.useCustomVolume) "custom" else "system" },
    "State alarms sound" to { onOff(it.stateStyle.sound) },
    "State alarms vibration" to { onOff(it.stateStyle.vibrate) },
    "Event alarms sound" to { onOff(it.eventStyle.sound) },
    "Event alarms vibration" to { onOff(it.eventStyle.vibrate) }
)

private const val SETTINGS_PREFIX = "Settings: "

/** This Monitor took a newer shared set of Home Points from the Sensor or another Monitor (ISSUE-NOV22.7-O134). */
fun sharedHomePointsEvent(config: GeofenceConfig): LoggedEvent =
    LoggedEvent(EventLevel.INFO, "Home points updated to the shared set: ${config.points.size}, radius ${config.radiusMeters.toInt()} m")

fun relayLinkEvent(isConnected: Boolean): LoggedEvent =
    if (isConnected) LoggedEvent(EventLevel.INFO, "Relay connected") else LoggedEvent(EventLevel.WARNING, "Relay connection lost")
