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
    HOME_RADIUS_SET("Settings: Home radius %1\$s m")
}

/** The user's text for a failure: a refused file by its problem, any other by its own message or class name. */
fun Exception.userTextArg(): UserTextArg =
    if (this is SettingsFileException) UserTextArg.of(userText()) else UserTextArg.of(message ?: javaClass.simpleName)
