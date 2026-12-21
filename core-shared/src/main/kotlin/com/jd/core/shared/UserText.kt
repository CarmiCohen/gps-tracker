package com.jd.core.shared

import kotlinx.serialization.Serializable
import java.util.Locale

/**
 * A text for the user by key and arguments, so a phone shows it in its own language (ISSUE-NOV25.22-O152): an event
 * keeps it beside its English message and the Sensor sends it to the Monitors, a toast is built from the same text.
 * [key] is a [UserTextKey]'s name; a key this version does not know (a newer phone's) shows the English message.
 */
@Serializable
data class UserText(val key: String, val args: List<UserTextArg> = emptyList()) {
    constructor(key: UserTextKey, vararg args: UserTextArg) : this(key.name, args.toList())

    /** The text in English, the event's message; null for a key this version does not know. */
    fun english(): String? {
        val known = UserTextKey.entries.find { it.name == key } ?: return null
        return String.format(Locale.US, known.english, *args.map { it.english() }.toTypedArray())
    }
}

/**
 * One argument: a [value] shown as it is (a number, a time, an ID, a file name), a [text] translated in its turn, or a
 * [list] of arguments joined by [LIST_SEPARATOR].
 */
@Serializable
data class UserTextArg(val value: String? = null, val text: UserText? = null, val list: List<UserTextArg>? = null) {
    fun english(): String = when {
        text != null -> text.english() ?: ""
        list != null -> list.joinToString(LIST_SEPARATOR) { it.english() }
        else -> value.orEmpty()
    }

    companion object {
        fun of(value: Any): UserTextArg = UserTextArg(value = value.toString())
        fun of(text: UserText): UserTextArg = UserTextArg(text = text)
        fun of(key: UserTextKey): UserTextArg = UserTextArg(text = UserText(key))
        fun list(items: List<UserTextArg>): UserTextArg = UserTextArg(list = items)
    }
}

const val LIST_SEPARATOR = ", "

/** Shorthand for a text of [key] with plain values or nested texts as its arguments. */
fun userText(key: UserTextKey, vararg args: Any): UserText = UserText(key.name, args.map {
    when (it) {
        is UserTextArg -> it
        is UserText -> UserTextArg.of(it)
        is UserTextKey -> UserTextArg.of(it)
        else -> UserTextArg.of(it)
    }
})

/**
 * The keys of the texts built by key, each with its English pattern (`%1$s` style, every argument a string). A phone
 * showing another language has the same key in its strings.xml; a unit test keeps the English of both the same.
 */
enum class UserTextKey(val english: String) {
    NONE("none"),

    FILE_NOT_THIS_FORMAT("Not a %1\$s file"),
    FILE_NEWER_VERSION("The file is from a newer app version; update the app first"),
    FILE_NOT_OPENED("The file could not be opened"),

    SETTINGS_EXPORTED("Settings exported: %1\$s home points, %2\$s trail points"),
    SETTINGS_EXPORTED_TO("Settings exported: %1\$s home points, %2\$s trail points to %3\$s"),
    SETTINGS_SAVED_IN("Settings saved in %1\$s"),
    EXPORT_FAILED("Export failed: %1\$s"),
    SETTINGS_IMPORTED("Settings imported: tracker %1\$s, %2\$s home points, %3\$s trail points"),
    IMPORT_FAILED("Import failed: %1\$s"),

    TRAILS_SAVED("Trails saved: %1\$s points"),
    TRAILS_SAVED_TO("Trails saved: %1\$s points to %2\$s"),
    TRAIL_POINTS_SAVED_IN("%1\$s trail points saved in %2\$s"),
    TRAIL_SAVE_FAILED("Trail save failed: %1\$s"),
    TRAILS_LOADED("Trails loaded: %1\$s points"),
    TRAILS_LOADED_OTHER_TRACKER("Trails loaded: %1\$s points, of tracker %2\$s, not shown on this map"),
    TRAIL_LOAD_FAILED("Trail load failed: %1\$s"),

    DAY_FILES_NOT_SHOWN("Not shown: %1\$s"),
    DAY_FILE_WITHOUT_POINTS("a file without trail points"),

    ARCHIVE_FOLDER_SET("Daily trail folder: %1\$s"),
    ARCHIVE_FOLDER_NOT_SET("Daily trail folder not set: %1\$s"),

    // The Monitor's alarm titles and repeat causes (app-monitor AlarmType).
    ALARM_TRACKER_FORCED_OFFLINE("Tracker disconnected by force"),
    ALARM_TAMPER_SUSPECTED("Tamper suspected"),
    ALARM_TRACKER_OFFLINE("Tracker no connection"),
    ALARM_POWER_DISCONNECTED("Tracker power disconnected"),
    ALARM_LOW_BATTERY("Tracker battery low"),
    ALARM_HIGH_TEMPERATURE("Tracker temperature high"),
    ALARM_RELAY_DISCONNECTED("Relay disconnected"),
    ALARM_LOCAL_INTERNET_OFFLINE("Monitor internet lost"),
    ALARM_GPS_SIGNAL_LOSS("Tracker GPS signal loss"),
    ALARM_JAMMING_SUSPECTED("Tracker jamming suspected"),
    ALARM_SIT_ALERT("Tracker sit detected"),
    ALARM_GPS_JUMP("Tracker GPS jump"),
    ALARM_GEOFENCE_BREACH("Geofence boundary breach"),
    ALARM_ACOUSTIC_ALERT("Tracker noise detected"),
    ALARM_LIGHT_ALERT("Tracker light detected"),
    ALARM_TILT_ALERT("Tracker tilted"),
    ALARM_LIFT_ALERT("Tracker lifted"),
    ALARM_VIBRATION_ALERT("Tracker vibration detected"),
    ALARM_NOISE_DETECTION_OFF("Tracker noise detection off"),
    REPEAT_STILL_ACTIVE("still active"),
    REPEAT_STILL_DISCONNECTED("still disconnected"),
    REPEAT_STILL_NO_CONNECTION("still no connection"),
    REPEAT_STILL_OUTSIDE_HOME("still outside the home area"),

    // The Monitor's alarm events and their one-line summaries; %1$s is an alarm title or a raised alarm's text.
    ALARM_RAISED("Alarm: %1\$s"),
    ALARM_RAISED_SILENT("Alarm: %1\$s (silent)"),
    ALARM_RAISED_INHIBITED("Alarm: %1\$s (inhibited)"),
    ALARM_REPEATED("%1\$s, again: %2\$s"),
    ALARM_ENDED("Ended: %1\$s"),
    ALARM_ENDED_FOR("Ended: %1\$s, for %2\$s"),
    ALARMS_ACKNOWLEDGED("Acknowledged: %1\$s"),
    SUMMARY_ENDED("%1\$s, ended %2\$s"),
    SUMMARY_ENDED_AFTER("%1\$s, ended %2\$s after %3\$s"),
    SUMMARY_STILL_ACTIVE("%1\$s, still active"),
    SUMMARY_ACKNOWLEDGED("%1\$s, acknowledged %2\$s"),

    // The Monitor's link and Home Points events.
    SENSOR_ONLINE("Sensor online"),
    SENSOR_OFFLINE("Sensor offline: nothing received for %1\$s s or the relay reported it silent"),
    RELAY_CONNECTED("Relay connected"),
    RELAY_CONNECTION_LOST("Relay connection lost"),
    HOME_POINTS_SHARED("Home points updated to the shared set: %1\$s, radius %2\$s m"),
    HOME_RADIUS_SET("Settings: Home radius %1\$s m"),

    // The Monitor's settings-change event: a list of label and value pairs; the labels follow the settings screens.
    SETTINGS_CHANGED("Settings: %1\$s"),
    SETTING_CHANGED("%1\$s %2\$s"),
    SETTING_ON("on"),
    SETTING_OFF("off"),
    VOLUME_CUSTOM("custom"),
    VOLUME_SYSTEM("system"),
    SIREN_WAVE_SIREN("Siren"),
    SIREN_WAVE_CHIMES("Chimes"),
    SIREN_WAVE_PULSE("Pulse"),
    TAMPER_LIMIT_ONE_POINT("1 point"),
    TAMPER_LIMIT_POINTS("%1\$s points"),
    SEAT_CHAIR("Chair"),
    SEAT_SOFA("Sofa"),
    SEAT_CAR_SEAT("Car seat"),
    SEAT_KIND_CHAIR("chair"),
    SEAT_KIND_SOFA("sofa"),
    SEAT_KIND_CAR_SEAT("car seat"),
    SEAT_PLACEMENT_NAMED("%1\$s (%2\$s)"),
    SETTING_SIREN("Siren"),
    SETTING_ALERT_SCREEN("Red alert screen"),
    SETTING_LOCAL_INTERNET("Local Internet Offline"),
    SETTING_RELAY_CONNECTION("Relay Server Disconnected"),
    SETTING_SERVER_CONNECTION("Peer Connection Offline"),
    SETTING_SIGNAL_LOSS("GNSS Signal Loss"),
    SETTING_JAMMER_DETECTION("Jammer / GPS Jump Detection"),
    SETTING_DISTANCE("Geofence Boundary Breach"),
    SETTING_GPS_STALLING("GPS Telemetry Stall"),
    SETTING_LONG_TIME_GAP("Long Telemetry Time Gap"),
    SETTING_POWER("Power Disconnected"),
    SETTING_LOW_BATTERY("Low Battery Level"),
    SETTING_BATTERY_HEALTH("Steep Battery Discharge"),
    SETTING_HIGH_TEMPERATURE("High Device Temperature"),
    SETTING_SYSTEM_STORAGE_LOW("System Storage Space Low"),
    SETTING_TAMPER_SUSPICION("Tamper Suspected"),
    SETTING_TAMPER_LIMIT("Tamper score limit"),
    SETTING_SIT_ALERT("Sit / Seat Occupied Sensor"),
    SETTING_PLACEMENT("Placement"),
    SETTING_TAMPER_ALERT("Tamper / Vibration Sensor"),
    SETTING_VIBRATION_LIMIT("Vibration limit"),
    SETTING_TILT_ALERT("Tilt Angle Detection Sensor"),
    SETTING_TILT_LIMIT("Tilt limit"),
    SETTING_USE_MICROPHONE("Use Microphone"),
    SETTING_ACOUSTIC_ALERT("Acoustic / Microphone Noise Sensor"),
    SETTING_NOISE_LIMIT("Noise limit"),
    SETTING_LIGHT_ALERT("Ambient Light Sensor"),
    SETTING_LIGHT_LIMIT("Light limit"),
    SETTING_LIFT_ALERT("Lift / Height Change Sensor"),
    SETTING_SIREN_WAVE("Siren wave"),
    SETTING_HAPTIC_VIBRATION("Haptic vibration"),
    SETTING_OVERRIDE_SILENCE("Override Do Not Disturb"),
    SETTING_MAX_VOLUME("Maximum volume"),
    SETTING_VOLUME("Volume"),
    SETTING_STATE_SOUND("State alarms sound"),
    SETTING_STATE_VIBRATION("State alarms vibration"),
    SETTING_EVENT_SOUND("Event alarms sound"),
    SETTING_EVENT_VIBRATION("Event alarms vibration"),

    // The Monitor's tamper evidence line (TamperFinding).
    TAMPER_EVIDENCE("Tamper evidence within %1\$s min: %2\$s"),
    EVIDENCE_SIT("sit"),
    EVIDENCE_VIBRATION("vibration"),
    EVIDENCE_TILT("tilt"),
    EVIDENCE_LIFT("lift"),
    EVIDENCE_NOISE("noise"),
    EVIDENCE_LIGHT("light"),
    EVIDENCE_REPEATS("repeated alerts"),
    EVIDENCE_OFFLINE("offline right after"),

    // The Monitor's alarm screen: an alarm since its time; the tracker's titles with its ID.
    ALARM_SINCE("%1\$s since %2\$s"),
    ALARM_SINCE_CLEARED("%1\$s since %2\$s (cleared)"),
    NAMED_TRACKER_FORCED_OFFLINE("Tracker %1\$s disconnected by force"),
    NAMED_TRACKER_OFFLINE("Tracker %1\$s no connection"),
    NAMED_POWER_DISCONNECTED("Tracker %1\$s power disconnected"),
    NAMED_LOW_BATTERY("Tracker %1\$s battery low"),
    NAMED_HIGH_TEMPERATURE("Tracker %1\$s temperature high"),
    NAMED_GPS_SIGNAL_LOSS("Tracker %1\$s GPS signal loss"),
    NAMED_JAMMING_SUSPECTED("Tracker %1\$s jamming suspected"),
    NAMED_SIT_ALERT("Tracker %1\$s sit detected"),
    NAMED_GPS_JUMP("Tracker %1\$s GPS jump"),
    NAMED_ACOUSTIC_ALERT("Tracker %1\$s noise detected"),
    NAMED_LIGHT_ALERT("Tracker %1\$s light detected"),
    NAMED_TILT_ALERT("Tracker %1\$s tilted"),
    NAMED_LIFT_ALERT("Tracker %1\$s lifted"),
    NAMED_VIBRATION_ALERT("Tracker %1\$s vibration detected"),
    NAMED_NOISE_DETECTION_OFF("Tracker %1\$s noise detection off"),

    // The Monitor's siren, pairing, Home Points and trail events.
    SIREN_STOPPED_AFTER("Siren stopped after %1\$s s"),
    SIREN_SILENCED("Siren silenced"),
    ALARM_SCREEN_NOT_OPENED("Alarm screen not opened: 'Appear on top' is off (Phone Setup)"),
    MONITOR_ID_CHANGED("Monitor ID changed from %1\$s to %2\$s"),
    HOME_POINT_ADDED("Home point added"),
    HOME_POINT_REMOVED("Home point %1\$s removed"),
    HOME_POINTS_ALL_REMOVED("All home points removed"),
    TRAIL_HISTORY_CLEARED("Trail history cleared"),
    FULL_REINITIALIZATION("Full re-initialization: unpaired from %1\$s, settings reset"),
    PAIRED_WITH("Paired with tracker %1\$s"),
    UNPAIRED_FROM("Unpaired from tracker %1\$s"),

    // The seat decoder's labels and seat states (MotionLabel, LiveSpan.seatText).
    LABEL_SIT("sit"),
    LABEL_STAND_UP("stand up"),
    LABEL_SHIFT("shift"),
    LABEL_STILL_SEATED("still seated"),
    LABEL_EMPTY("empty"),
    LABEL_KNOCK("knock"),
    LABEL_PHONE_HANDLED("phone handled"),
    LABEL_OBJECT_ON("object on"),
    LABEL_OBJECT_OFF("object off"),
    LABEL_SEATED_MOVE("seated move"),
    LABEL_CHAIR_MOVED("chair moved"),
    SEAT_STATE_OCCUPIED("occupied"),
    SEAT_STATE_EMPTY("empty"),
    SEAT_STATE_UNKNOWN("unknown"),

    // The Sensor's seat events and answers; a %n$s suffix is a nested optional part or empty.
    SEAT_SPAN("Seat decoder: %1\$s, %2\$s s, score %3\$s; seat %4\$s"),
    SUFFIX_DECODER("; decoder: %1\$s"),
    SUFFIX_DECODER_NOTHING("; decoder: nothing"),
    SUFFIX_SEAT_SET("; seat set %1\$s"),
    TAUGHT("Taught: %1\$s, %2\$s%3\$s%4\$s"),
    TAUGHT_QUIET("%1\$s s quiet before the tap"),
    TAUGHT_NOT_QUIET("not quiet before the tap"),
    TAUGHT_MOVEMENT_BEFORE("movement %1\$s s, starting %2\$s s before the tap"),
    TAUGHT_MOVEMENT_AFTER("movement %1\$s s, starting %2\$s s after the tap"),
    TAUGHT_NO_MOVEMENT("no movement within %1\$s s of the tap"),
    VERDICT_CONFIRMED("Confirmed: %1\$s at %2\$s; an example for the next retrain%3\$s"),
    VERDICT_CORRECTED("Corrected: %1\$s at %2\$s to %3\$s; an example for the next retrain%4\$s"),
    VERDICT_LABEL_UNKNOWN("Verdict not used: this Sensor does not know the label %1\$s"),
    VERDICT_NOT_KEPT("Verdict not used: the Sensor no longer keeps that span's rows"),
    NOTHING_REMOVED("Nothing removed: no example kept under that event"),
    EXAMPLES_CLEARED("Examples cleared: %1\$s deleted; the next retrain uses the recorded takes only"),
    EXAMPLE_REMOVED("Example removed: %1\$s at %2\$s; the next retrain leaves it out"),
    EXAMPLE_DROPPED("Example dropped: %1\$s at %2\$s; the oldest go when the store is full"),
    AN_EXAMPLE("an example"),
    RETRAIN_NO_TAKES("Retrain refused: no recorded takes on the Sensor to check a new model against"),
    RETRAIN_NO_TAUGHT("Retrain refused: no taught example with its movement found"),
    SEAT_CHANGES_RIGHT("seat changes right in %1\$s/%2\$s takes"),
    RETRAIN_RIGHT_BEFORE("%1\$s/%2\$s before"),
    RETRAIN_NO_MODEL_BEFORE("no model before"),
    TAUGHT_AGREEMENT("taught examples decoded as taught %1\$s/%2\$s"),
    TAUGHT_AGREEMENT_MISSED("taught examples decoded as taught %1\$s/%2\$s (not: %3\$s)"),
    RETRAIN_REJECTED("Retrain rejected: %1\$s, %2\$s/%3\$s with the current model, which is kept; new model: %4\$s"),
    RETRAINED_ONE("Retrained with 1 taught example: %1\$s (%2\$s); %3\$s"),
    RETRAINED("Retrained with %1\$s taught examples: %2\$s (%3\$s); %4\$s"),
    RETRAINED_UNDO("%1\$s; undo on the teach page"),
    RETRAIN_FAILED_KEPT("Retrain failed: %1\$s; the model in use is kept"),
    RETRAIN_FAILED("Retrain failed: %1\$s"),
    RETRAIN_BUSY("Retrain not started: one is running; its answer comes when it ends"),
    UNDO_NO_PREVIOUS("Undo refused: no previous model to go back to"),
    RETRAIN_UNDONE("Retrain undone: the model before it is in use again"),
    UNDO_FAILED("Retrain undo failed: %1\$s; the model in use is kept"),
    TEACH_HOLD_CAPPED("Seat teaching: sit and vibration alerts held for %1\$s min, now sent again; close and reopen the teach page to hold them again"),
    SEAT_PHONE_MOVED("Sit learning: phone moved from where the seat was recorded, seat decoding paused; put it back or record the seat again"),
    SEAT_PHONE_BACK("Sit learning: phone back where the seat was recorded, seat decoding resumed")
}

/** The user's text for a failure: a refused file by its problem, any other by its own message or class name. */
fun Exception.userTextArg(): UserTextArg =
    if (this is SettingsFileException) UserTextArg.of(userText()) else UserTextArg.of(message ?: javaClass.simpleName)
