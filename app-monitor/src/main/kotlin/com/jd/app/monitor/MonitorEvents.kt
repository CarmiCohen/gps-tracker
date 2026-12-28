package com.jd.app.monitor

import com.jd.core.shared.AlertKind
import com.jd.core.shared.AlertSettings
import com.jd.core.shared.ChaseCommand
import com.jd.core.shared.USER_ACTION_LEVEL
import com.jd.core.shared.EventEntry
import com.jd.core.shared.EventLevel
import com.jd.core.shared.EventLog
import com.jd.core.shared.EventSource
import com.jd.core.shared.GeofenceConfig
import com.jd.core.shared.SETTINGS_EVENT_LEVEL
import com.jd.core.shared.UserText
import com.jd.core.shared.UserTextArg
import com.jd.core.shared.UserTextKey
import com.jd.core.shared.activePlacement
import com.jd.core.shared.durationText
import com.jd.core.shared.lightLimitLabel
import com.jd.core.shared.noiseLimitLabel
import com.jd.core.shared.spanText
import com.jd.core.shared.textArg
import com.jd.core.shared.tamperLimitText
import com.jd.core.shared.tiltLimitLabel
import com.jd.core.shared.userText
import com.jd.core.shared.vibrationLimitLabel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * An event to record: its level and text (ISSUE-NOV10.8-O84), its time if it happened before now (ISSUE-NOV29.4-O173),
 * and the [AlarmType.name] of an alarm's raise or end as its [EventEntry.kind] (ISSUE-DEC1.2-O185), so the code reads
 * the type and the wording stays free. Its [text] by key is shown in the phone's language and its English is the
 * [message] (ISSUE-NOV25.22-O152, every event by key since ISSUE-DEC23.2-O272).
 */
data class LoggedEvent(val level: EventLevel, val text: UserText, val atMs: Long? = null, val kind: String? = null) {
    val message: String get() = text.message()
}

/** An event by key, its English the message. */
fun loggedEvent(level: EventLevel, text: UserText, atMs: Long? = null, kind: String? = null): LoggedEvent =
    LoggedEvent(level, text, atMs, kind)

fun EventLog.record(event: LoggedEvent): String = record(event.level, event.text, event.kind, event.atMs)

/**
 * The events between two alarm books (ISSUE-NOV10.8-O84): each newly raised alarm, and each condition that no longer
 * holds; and the tracker going offline or returning (ISSUE-NOV15.4-O98 part 2). Acknowledgements are recorded where
 * the user gives them. An alarm line is its type's title alone, its colour marking it (ISSUE-DEC24.10-O301); one raised
 * with the Siren box unchecked reads `<type> (silent)`, so the list tells which alarms sounded (ISSUE-DEC4.0-O200). A
 * type with its On box cleared is no alarm (ISSUE-DEC23.12-O269): its detection is an info line,
 * `<type> (alarm off)`, with no end line.
 * An end is a detail (ISSUE-NOV23.4-O139): the list shows the alarm, and its end only under All. The end of a state
 * alarm at [nowMs] says how long its condition held (ISSUE-NOV25.22-O147): `Ended: <type>, for 3 min 5 s`; an event
 * alarm's condition holds only for its one telemetry row, so its end names no length. The sit's holds for the Sensor's
 * sitting period (ISSUE-NOV29.4-O173): its end, which the Sensor finds minutes later, gives the Sensor's length and is
 * dated to the stand-up or the last movement; a period without a reported end (a service restart) names no length.
 * An unheard tracker's end counts from the silence's start, also when a restarted Monitor raised it anew (O289).
 * A tamper suspicion raised or grown is followed by its evidence (ISSUE-NOV25.9-O140).
 * An acknowledged alarm raised again by its repeat is an alarm line with its cause (ISSUE-DEC2.11-O194):
 * `<type>, again: <cause>`.
 */
fun alarmEvents(previous: AlarmBook, current: AlarmBook, nowMs: Long): List<LoggedEvent> {
    val known = previous.alarms.mapTo(HashSet()) { it.type to it.raisedAtMs }
    val raised = current.alarms.filter { (it.type to it.raisedAtMs) !in known }
        .map { alarm ->
            if (alarm.isInhibited) loggedEvent(EventLevel.INFO, userText(UserTextKey.DETECTED_ALARM_OFF, alarm.type.titleKey), kind = alarm.type.name)
            else loggedEvent(EventLevel.ALARM, raisedText(alarm), kind = alarm.type.name)
        }
    val acknowledged = previous.alarms.filter { it.isAcknowledged }.mapTo(HashSet()) { it.type to it.raisedAtMs }
    val repeated = current.alarms.filter { !it.isInhibited && !it.isAcknowledged && (it.type to it.raisedAtMs) in acknowledged }
        .map { loggedEvent(EventLevel.ALARM, userText(UserTextKey.ALARM_REPEATED, raisedText(it), it.type.repeatCause), kind = it.type.name) }
    // A pending alarm rung again as a reminder (ISSUE-DEC27.16-O358).
    val waiting = previous.pending.associateBy { it.type to it.raisedAtMs }
    val reminded = current.pending.filter { alarm -> waiting[alarm.type to alarm.raisedAtMs]?.let { it.rungAtMs != alarm.rungAtMs } == true }
        .map { loggedEvent(EventLevel.ALARM, userText(UserTextKey.ALARM_REPEATED, raisedText(it), UserTextKey.REPEAT_NOT_ACKNOWLEDGED), kind = it.type.name) }
    val ended = previous.alarms.filter { !it.isInhibited && it.isActive && it.type !in current.conditions }.sortedBy { it.type.ordinal }
        .map { alarm ->
            val sitEnd = current.sitEnd?.takeIf { alarm.type == AlarmType.SIT_ALERT }
            val heldSinceMs = previous.heldSinceMs(alarm)
            // Ended by the Sensor's backlog: when its row was taken (ISSUE-DEC27.16-O353).
            val backlogEndMs = current.backlogAtMs?.coerceIn(heldSinceMs, nowMs)
            val length = when {
                sitEnd != null -> durationText(sitEnd.lengthMs)
                alarm.type.isEvent -> null
                else -> durationText((backlogEndMs ?: nowMs) - heldSinceMs)
            }
            val text = if (length == null) userText(UserTextKey.ALARM_ENDED, alarm.type.titleKey)
            else userText(UserTextKey.ALARM_ENDED_FOR, alarm.type.titleKey, length)
            val atMs = sitEnd?.atMs ?: backlogEndMs
            loggedEvent(EventLevel.DETAIL, text, atMs?.coerceIn(alarm.raisedAtMs, nowMs), kind = alarm.type.name)
        }
    val tamper = current.tamperFinding
        ?.takeIf { it != previous.tamperFinding && AlarmType.TAMPER_SUSPECTED in current.conditions }
        ?.let { loggedEvent(EventLevel.INFO, it.text) }
    return raised + repeated + reminded + listOfNotNull(tamper) + ended + listOfNotNull(trackerLinkEvent(previous.isTrackerOnline, current.isTrackerOnline))
}

/** A change of the tracker being heard; none before it is first heard, nor when a new pairing starts over. */
fun trackerLinkEvent(previous: Boolean?, current: Boolean?): LoggedEvent? = when {
    current == null || current == previous -> null
    current -> loggedEvent(EventLevel.INFO, userText(UserTextKey.SENSOR_ONLINE))
    else -> loggedEvent(EventLevel.WARNING, userText(UserTextKey.SENSOR_OFFLINE, TRACKER_PRESENT_MS / 1000))
}

/** A raised alarm's English message, as an event recorded before its text by key reads. */
fun alarmMessage(type: AlarmType): String = type.title

/** Marks a repeat's English alarm line. */
const val REPEAT_INFIX = ", again: "

/** An alarm raised again by its repeat; the map finds the breach reminders by it (ISSUE-DEC6.4-O209). */
fun EventEntry.isRepeat(): Boolean = text?.let { it.key == UserTextKey.ALARM_REPEATED.name } ?: (REPEAT_INFIX in message)

private fun raisedText(alarm: Alarm): UserText {
    // What the Sensor measured, such as a lift's height (ISSUE-DEC26.3-O332).
    val told: Any = alarm.detail?.let { userText(UserTextKey.ALARM_WITH_DETAIL, alarm.type.titleKey, it) } ?: alarm.type.titleKey
    // Detected while the Sensor was offline, raised when its backlog came: its own time (ISSUE-DEC27.16-O353).
    val timed: Any = if (alarm.since?.isWhileOffline == true) userText(UserTextKey.ALARM_WHILE_OFFLINE, told, clockSecondsText(alarm.sinceMs))
    else told
    return userText(if (alarm.isSilent) UserTextKey.ALARM_RAISED_SILENT else UserTextKey.ALARM_RAISED, timed)
}

/** A time of day to the second, as the alarm screen shows it. */
internal fun clockSecondsText(timeMs: Long): String = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(timeMs))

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
        ?.let { pending ->
            val titles = UserTextArg.list(pending.map { UserTextArg.of(it.type.titleKey) })
            loggedEvent(EventLevel.DETAIL, userText(UserTextKey.ALARMS_ACKNOWLEDGED, titles))
        }

/** A Monitor alarm answers a Sensor alarm raised up to this long before it, on the Sensor's clock... */
const val ECHO_AFTER_MS = 5 * 60_000L

/** ...or this long after it, for the difference of the two phones' clocks. */
const val ECHO_BEFORE_MS = 60_000L

/**
 * Every event received from the Sensor, alarms included: listed only under All, so Main and Alarms show the Monitor's
 * own lines, which already tell what the Sensor's data raised (ISSUE-DEC23.18-O283).
 */
fun sensorEventIds(events: List<EventEntry>): Set<String> =
    events.filter { it.source == EventSource.SENSOR }.mapTo(HashSet()) { it.id }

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
 * The one-line text of a Monitor alarm (SIMP-NOV25.0-S1), by event id: a lasting alarm that ended reads as a span
 * (ISSUE-DEC23.19-O284, [spanText]): `<type>, for 3 min 5 s` (the recorded end's length, the sit's since
 * ISSUE-NOV29.4-O173) or `, until hh:mm`, acknowledged or not; any other ([AlarmType.lasts] false) has no length
 * and keeps its text. Either adds `, acknowledged hh:mm` when acknowledged. The newest lasting alarm
 * ([AlarmType.lasts]) of its type whose condition is among [activeTypes] reads `<type>, still active`, with its
 * acknowledgement if given. Its end and acknowledgement are the first of each, for its type, after it and before the
 * next alarm of that type. Display only: under Alarms and Main the list shows this text, under All the separate events
 * as recorded. The parts are read from the events' texts by key (ISSUE-NOV25.22-O152), else the English message.
 */
fun finishedAlarmTexts(
    events: List<EventEntry>,
    activeTypes: Set<AlarmType> = emptySet(),
    formatTime: (Long) -> String = ::shortTime
): Map<String, UserText> {
    val monitor = events.filter { it.source == EventSource.MONITOR }.sortedBy { it.timestampMs }
    val result = HashMap<String, UserText>()
    monitor.forEachIndexed { index, alarm ->
        if (alarm.level != EventLevel.ALARM) return@forEachIndexed
        val type = alarm.alarmType() ?: return@forEachIndexed
        val later = monitor.drop(index + 1)
        val after = later.takeWhile { it.level != EventLevel.ALARM || it.alarmType() != type }
        val ended = after.firstOrNull { it.level == EventLevel.DETAIL && it.alarmType() == type }
        val acknowledged = after.firstOrNull { it.level == EventLevel.DETAIL && type in it.acknowledgedTypes() }
        val alarmText = alarm.textArg()
        fun withAcknowledgement(text: UserText): UserText =
            acknowledged?.let { userText(UserTextKey.SUMMARY_ACKNOWLEDGED, text, formatTime(it.timestampMs)) } ?: text
        when {
            ended != null && type.lasts -> result[alarm.id] = withAcknowledgement(
                spanText(
                    alarmText, ended.timestampMs - alarm.timestampMs, formatTime(ended.timestampMs),
                    length = ended.recordedLength()
                )
            )
            ended == null && type.lasts && type in activeTypes && after.size == later.size ->
                result[alarm.id] = withAcknowledgement(userText(UserTextKey.SUMMARY_STILL_ACTIVE, alarmText))
            acknowledged != null ->
                result[alarm.id] = userText(UserTextKey.SUMMARY_ACKNOWLEDGED, alarmText, formatTime(acknowledged.timestampMs))
        }
    }
    return result
}

/** An end as recorded since ISSUE-NOV25.22-O147 (`Ended: <type>, for ...`) or before it (`Ended: <type>`). */
private fun isEndOf(message: String, title: String): Boolean =
    message == "$ENDED_PREFIX$title" || message.startsWith("$ENDED_PREFIX$title, ")

/** The length an end names (`Ended: <type>, for 3 min 5 s`), or null for an end recorded without one. */
private fun EventEntry.recordedLength(): String? {
    text?.let { text -> return text.args.getOrNull(1)?.value?.takeIf { text.key == UserTextKey.ALARM_ENDED_FOR.name } }
    return message.takeIf { it.startsWith(ENDED_PREFIX) }?.substringAfter(LENGTH_PREFIX, "")?.takeIf { it.isNotEmpty() }
}

/** The alarm types an acknowledgement names; none for any other event. */
private fun EventEntry.acknowledgedTypes(): Set<AlarmType> {
    text?.let { text ->
        if (text.key != UserTextKey.ALARMS_ACKNOWLEDGED.name) return emptySet()
        val keys = text.args.firstOrNull()?.list.orEmpty().mapNotNullTo(HashSet()) { it.text?.key }
        return AlarmType.entries.filterTo(HashSet()) { it.titleKey.name in keys }
    }
    if (!message.startsWith(ACKNOWLEDGED_PREFIX)) return emptySet()
    val titles = message.removePrefix(ACKNOWLEDGED_PREFIX).split(", ")
    return AlarmType.entries.filterTo(HashSet()) { it.title in titles }
}

private fun shortTime(timeMs: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timeMs))

private const val ENDED_PREFIX = "Ended: "
private const val ACKNOWLEDGED_PREFIX = "Acknowledged: "
private const val LENGTH_PREFIX = ", for "

/**
 * One line naming what a save changed in the alert and siren settings, or null when nothing listed changed
 * (ISSUE-DEC4.0-O201): `Settings: Siren off, Tilt Angle Detection Sensor off`, so the Events tell why alarms went
 * silent or loud. The volumes and the traffic plan, saved at each slider step or typed digit, are left out. Labels and
 * values are keys (ISSUE-NOV25.22-O152); the limits in units and a placement name the user gave stay as they are.
 */
fun settingsChangeEvent(before: AlertSettings, after: AlertSettings): LoggedEvent? {
    val changes = SETTING_TEXTS.mapNotNull { (label, value) ->
        value(after).takeIf { it != value(before) }?.let { UserTextArg.of(userText(UserTextKey.SETTING_CHANGED, label, it)) }
    }
    return changes.takeIf { it.isNotEmpty() }
        ?.let { loggedEvent(SETTINGS_EVENT_LEVEL, userText(UserTextKey.SETTINGS_CHANGED, UserTextArg.list(it))) }
}

/** The home radius set on this Monitor, when it changed (ISSUE-DEC4.0-O201). */
fun radiusChangeEvent(before: GeofenceConfig, after: GeofenceConfig): LoggedEvent? =
    after.radiusMeters.toInt().takeIf { it != before.radiusMeters.toInt() }
        ?.let { loggedEvent(SETTINGS_EVENT_LEVEL, userText(UserTextKey.HOME_RADIUS_SET, it)) }

private fun onOff(isOn: Boolean): UserTextArg = UserTextArg.of(if (isOn) UserTextKey.SETTING_ON else UserTextKey.SETTING_OFF)

private fun asIs(value: String): UserTextArg = UserTextArg.of(value)

/** A siren wave by its key; one this version does not know as it is. */
private fun sirenWaveArg(type: String): UserTextArg = when (type) {
    "Siren" -> UserTextArg.of(UserTextKey.SIREN_WAVE_SIREN)
    "Chimes" -> UserTextArg.of(UserTextKey.SIREN_WAVE_CHIMES)
    "Pulse" -> UserTextArg.of(UserTextKey.SIREN_WAVE_PULSE)
    else -> asIs(type)
}

/**
 * Each listed setting as the Events name it, and its value; the labels follow the settings screens. Each alarm's own
 * siren and vibration read `Tilt Angle Detection Sensor siren off` (ISSUE-DEC23.9-O278).
 */
private val SETTING_TEXTS: List<Pair<UserTextArg, (AlertSettings) -> UserTextArg>> by lazy {
    SETTING_KEYS.map { (key, value) -> UserTextArg.of(key) to value } + AlertKind.entries.flatMap { kind ->
        listOf<Pair<UserTextArg, (AlertSettings) -> UserTextArg>>(
            UserTextArg.of(userText(UserTextKey.SETTING_ALARM_SIREN, kind.settingKey)) to { onOff(it.styleOf(kind).sound) },
            UserTextArg.of(userText(UserTextKey.SETTING_ALARM_VIBRATION, kind.settingKey)) to { onOff(it.styleOf(kind).vibrate) }
        )
    }
}

private val SETTING_KEYS: List<Pair<UserTextKey, (AlertSettings) -> UserTextArg>> = listOf(
    UserTextKey.SETTING_SIREN to { onOff(!it.globalMute) },
    UserTextKey.SETTING_ALERT_SCREEN to { onOff(it.alertScreen) },
    UserTextKey.SETTING_LOCAL_INTERNET to { onOff(it.localInternet) },
    UserTextKey.SETTING_RELAY_CONNECTION to { onOff(it.relayConnection) },
    UserTextKey.SETTING_SERVER_CONNECTION to { onOff(it.serverConnection) },
    UserTextKey.SETTING_SIGNAL_LOSS to { onOff(it.signalLoss) },
    UserTextKey.SETTING_JAMMER_DETECTION to { onOff(it.jammerDetection) },
    UserTextKey.SETTING_DISTANCE to { onOff(it.distance) },
    UserTextKey.SETTING_GPS_STALLING to { onOff(it.gpsStalling) },
    UserTextKey.SETTING_LONG_TIME_GAP to { onOff(it.longTimeGap) },
    UserTextKey.SETTING_POWER to { onOff(it.power) },
    UserTextKey.SETTING_LOW_BATTERY to { onOff(it.lowBattery) },
    UserTextKey.SETTING_BATTERY_HEALTH to { onOff(it.batteryHealth) },
    UserTextKey.SETTING_HIGH_TEMPERATURE to { onOff(it.highTemperature) },
    UserTextKey.SETTING_SYSTEM_STORAGE_LOW to { onOff(it.systemStorageLow) },
    UserTextKey.SETTING_TAMPER_SUSPICION to { onOff(it.tamperSuspicion) },
    UserTextKey.SETTING_TAMPER_LIMIT to { UserTextArg.of(tamperLimitText(it.tamperSensitivity)) },
    UserTextKey.SETTING_SIT_ALERT to { onOff(it.sitAlert) },
    UserTextKey.SETTING_PLACEMENT to { it.activePlacement().labelArg },
    UserTextKey.SETTING_TAMPER_ALERT to { onOff(it.tamperAlert) },
    UserTextKey.SETTING_VIBRATION_LIMIT to { asIs(vibrationLimitLabel(it.vibrationSensitivity)) },
    UserTextKey.SETTING_TILT_ALERT to { onOff(it.tiltAlert) },
    UserTextKey.SETTING_TILT_LIMIT to { asIs(tiltLimitLabel(it.tiltSensitivity)) },
    UserTextKey.SETTING_USE_MICROPHONE to { onOff(it.useMicrophone) },
    UserTextKey.SETTING_ACOUSTIC_ALERT to { onOff(it.acousticAlert) },
    UserTextKey.SETTING_NOISE_LIMIT to { asIs(noiseLimitLabel(it.noiseSensitivity)) },
    UserTextKey.SETTING_LIGHT_ALERT to { onOff(it.lightAlert) },
    UserTextKey.SETTING_LIGHT_LIMIT to { asIs(lightLimitLabel(it.lightSensitivity)) },
    UserTextKey.SETTING_LIFT_ALERT to { onOff(it.liftAlert) },
    UserTextKey.SETTING_SIREN_WAVE to { sirenWaveArg(it.sirenType) },
    UserTextKey.SETTING_HAPTIC_VIBRATION to { onOff(it.vibrationEnabled) },
    UserTextKey.SETTING_OVERRIDE_SILENCE to { onOff(it.overrideSilence) },
    UserTextKey.SETTING_MAX_VOLUME to { onOff(it.useMaxVolume) },
    UserTextKey.SETTING_VOLUME to { UserTextArg.of(if (it.useCustomVolume) UserTextKey.VOLUME_CUSTOM else UserTextKey.VOLUME_SYSTEM) }
)

/** This Monitor took a newer shared set of Home Points from the Sensor or another Monitor (ISSUE-NOV22.7-O134). */
fun sharedHomePointsEvent(config: GeofenceConfig): LoggedEvent =
    loggedEvent(EventLevel.INFO, userText(UserTextKey.HOME_POINTS_SHARED, config.points.size, config.radiusMeters.toInt()))

/** A settings activity, so a detail (ISSUE-DEC23.17-O282): the one shared detection set taken (ISSUE-DEC23.20-O287). */
fun sharedSensorBehaviourEvent(): LoggedEvent = loggedEvent(EventLevel.DETAIL, userText(UserTextKey.SENSOR_BEHAVIOUR_SHARED))

/** A tap on the map's state strip and where it led (ISSUE-DEC27.10-O345), the chips named as shown. */
fun stripTapEvent(chips: List<StateChip>, target: StripTap): LoggedEvent = loggedEvent(
    USER_ACTION_LEVEL,
    userText(
        if (target == StripTap.ALARM_SCREEN) UserTextKey.CHIPS_TAPPED_ALARM_SCREEN else UserTextKey.CHIPS_TAPPED_EVENTS,
        UserTextArg.list(chips.map { UserTextArg.of(it.label) })
    )
)

/** A tap on the chase chip [label], which opens the chase command (ISSUE-DEC27.10-O345). */
fun chaseChipTapEvent(label: String): LoggedEvent = loggedEvent(USER_ACTION_LEVEL, userText(UserTextKey.CHASE_CHIP_TAPPED, label))

/** The chase [command] the user picked, and whether it went out (ISSUE-DEC27.10-O345). */
fun chaseCommandEvent(command: ChaseCommand, sent: Boolean): LoggedEvent {
    val choice = when (command) {
        ChaseCommand.AUTO -> UserTextKey.CHASE_CHOICE_AUTO
        ChaseCommand.ON -> UserTextKey.CHASE_CHOICE_ON
        ChaseCommand.OFF -> UserTextKey.CHASE_CHOICE_OFF
    }
    return loggedEvent(USER_ACTION_LEVEL, userText(if (sent) UserTextKey.CHASE_COMMAND_SENT else UserTextKey.CHASE_COMMAND_NOT_SENT, choice))
}

/**
 * The map span the SPAN dialog closed with, or null when it is the one it opened with (ISSUE-DEC27.10-O345): the dialog
 * applies each typed digit, so only its outcome is an event.
 */
fun mapSpanEvent(opened: MapSpanChoice, closed: MapSpanChoice): LoggedEvent? {
    if (closed == opened) return null
    val span = closed.spanHours?.let { userText(UserTextKey.MAP_SPAN_HOURS, it) } ?: userText(UserTextKey.MAP_SPAN_ALL)
    return loggedEvent(USER_ACTION_LEVEL, userText(UserTextKey.MAP_SPAN_SET, span, onOff(closed.showSensor), onOff(closed.showOwn)))
}

fun relayLinkEvent(isConnected: Boolean): LoggedEvent =
    if (isConnected) loggedEvent(EventLevel.INFO, userText(UserTextKey.RELAY_CONNECTED))
    else loggedEvent(EventLevel.WARNING, userText(UserTextKey.RELAY_CONNECTION_LOST))
