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
        val known = UserTextKey.byName(key) ?: return null
        return String.format(Locale.US, known.english, *args.map { it.english() }.toTypedArray())
    }

    /** The English message of this phone's own text, whose key it always knows. */
    fun message(): String = english() ?: key
}

/**
 * One argument: a [value] shown as it is (a number, a time, an ID, a file name), a [text] translated in its turn, a
 * [list] of arguments joined by [separator], else [LIST_SEPARATOR], or a [setting]: a [SettingsName] shown in the
 * system [language] of the phone with that page, not in the showing app's.
 */
@Serializable
data class UserTextArg(
    val value: String? = null, val text: UserText? = null, val list: List<UserTextArg>? = null, val separator: String? = null,
    val setting: String? = null, val language: String? = null
) {
    fun english(): String = when {
        text != null -> text.english() ?: ""
        list != null -> list.joinToString(listSeparator) { it.english() }
        setting != null -> settingName()?.english ?: setting
        else -> value.orEmpty()
    }

    /** The [setting] name in its phone's language; the name itself for one this version does not know. */
    fun settingShown(): String = settingName()?.shown(language) ?: setting.orEmpty()

    private fun settingName(): SettingsName? = SettingsName.entries.find { it.name == setting }

    val listSeparator: String get() = separator ?: LIST_SEPARATOR

    companion object {
        fun of(value: Any): UserTextArg = UserTextArg(value = value.toString())
        fun of(text: UserText): UserTextArg = UserTextArg(text = text)
        fun of(key: UserTextKey): UserTextArg = UserTextArg(text = UserText(key))
        fun list(items: List<UserTextArg>, separator: String? = null): UserTextArg = UserTextArg(list = items, separator = separator)
        fun setting(name: SettingsName, language: String): UserTextArg = UserTextArg(setting = name.name, language = language)

        /** Texts joined by `; `, as a list of whole clauses. */
        fun clauses(items: List<UserText>): UserTextArg = list(items.map(::of), CLAUSE_SEPARATOR)
    }
}

const val LIST_SEPARATOR = ", "
const val CLAUSE_SEPARATOR = "; "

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
    SETTINGS_IMPORTED("Settings imported: Sensor %1\$s, %2\$s home points, %3\$s trail points"),
    IMPORT_FAILED("Import failed: %1\$s"),

    TRAILS_SAVED("Trails saved: %1\$s points"),
    TRAILS_SAVED_TO("Trails saved: %1\$s points to %2\$s"),
    TRAIL_POINTS_SAVED_IN("%1\$s trail points saved in %2\$s"),
    TRAIL_SAVE_FAILED("Trail save failed: %1\$s"),
    TRAILS_LOADED("Trails loaded: %1\$s points"),
    TRAILS_LOADED_OTHER_TRACKER("Trails loaded: %1\$s points, of Sensor %2\$s, not shown on this map"),
    TRAIL_LOAD_FAILED("Trail load failed: %1\$s"),

    DAY_FILES_NOT_SHOWN("Not shown: %1\$s"),
    DAY_FILE_WITHOUT_POINTS("a file without trail points"),

    ARCHIVE_FOLDER_SET("Daily trail folder: %1\$s"),
    ARCHIVE_FOLDER_NOT_SET("Daily trail folder not set: %1\$s"),
    TRAIL_ARCHIVE_FAILED("Trail archive failed: %1\$s"),

    // The Monitor's alarm titles and repeat causes (app-monitor AlarmType).
    ALARM_TRACKER_FORCED_OFFLINE("Sensor disconnected by force"),
    ALARM_TAMPER_SUSPECTED("Tamper suspected"),
    ALARM_TRACKER_OFFLINE("Sensor lost its connection"),
    ALARM_POWER_DISCONNECTED("Sensor power disconnected"),
    ALARM_LOW_BATTERY("Sensor battery low"),
    ALARM_HIGH_TEMPERATURE("Sensor temperature high"),
    ALARM_RELAY_DISCONNECTED("Monitor lost the relay"),
    ALARM_LOCAL_INTERNET_OFFLINE("Monitor internet lost"),
    ALARM_GPS_SIGNAL_LOSS("Sensor GPS signal loss"),
    ALARM_JAMMING_SUSPECTED("Sensor jamming suspected"),
    ALARM_SIT_ALERT("Sensor touch or sit"),
    ALARM_GPS_JUMP("Sensor GPS jump"),
    ALARM_GEOFENCE_BREACH("Geofence boundary breach"),
    ALARM_ACOUSTIC_ALERT("Sensor noise"),
    ALARM_LIGHT_ALERT("Sensor light"),
    ALARM_TILT_ALERT("Sensor tilted"),
    ALARM_LIFT_ALERT("Sensor lifted"),
    ALARM_VIBRATION_ALERT("Sensor vibration"),
    ALARM_NOISE_DETECTION_OFF("Sensor noise detection off"),
    REPEAT_STILL_ACTIVE("still active"),
    REPEAT_STILL_DISCONNECTED("still disconnected"),
    REPEAT_STILL_NO_CONNECTION("still no connection"),
    REPEAT_STILL_OUTSIDE_HOME("still outside the home area"),
    REPEAT_NOT_ACKNOWLEDGED("not acknowledged"), // ISSUE-DEC27.16-O358

    // The Monitor's alarm events and their one-line summaries; %1$s is an alarm title or a raised alarm's text.
    // An alarm line is its title alone: its colour marks it (ISSUE-DEC24.10-O301).
    ALARM_RAISED("%1\$s"),
    ALARM_RAISED_SILENT("%1\$s (silent)"),
    // An alarm with what the Sensor measured for it, such as a lift's height (ISSUE-DEC26.3-O332).
    ALARM_WITH_DETAIL("%1\$s: %2\$s"),
    DETECTED_ALARM_OFF("%1\$s (alarm off)"),
    ALARM_REPEATED("%1\$s, again: %2\$s"),
    ALARM_ENDED("Ended: %1\$s"),
    ALARM_ENDED_FOR("Ended: %1\$s, for %2\$s"),
    ALARMS_ACKNOWLEDGED("Acknowledged: %1\$s"),
    SUMMARY_STILL_ACTIVE("%1\$s, still active"),
    SUMMARY_ACKNOWLEDGED("%1\$s, acknowledged %2\$s"),

    // A start and its end merged into one line (ISSUE-DEC23.19-O284): %1$s is the start's text.
    SPAN_FOR("%1\$s, for %2\$s"),
    SPAN_UNTIL("%1\$s, until %2\$s"),
    SPAN_FOR_THEN("%1\$s, for %2\$s; %3\$s"),
    SPAN_UNTIL_THEN("%1\$s, until %2\$s; %3\$s"),

    // The Monitor's link and Home Points events.
    SENSOR_ONLINE("Sensor online"),
    // ISSUE-DEC29.2-O368: dated at the last thing received; an older event's argument (35) is ignored.
    SENSOR_OFFLINE("No real-time connection with the Sensor"),
    RELAY_CONNECTED("Relay connected"),
    // ISSUE-JAN1.7-O387: the reconnect's cause, from the relay's start time at the join.
    RELAY_CONNECTED_RESTARTED("Relay connected: the relay had restarted"),
    RELAY_CONNECTED_KEPT_RUNNING("Relay connected: the relay kept running"),
    RELAY_CONNECTION_LOST("Relay connection lost"),
    HOME_POINTS_SHARED("Home points updated to the shared set: %1\$s, radius %2\$s m"),
    SENSOR_BEHAVIOUR_SHARED("Sensor detection settings updated to the shared set"),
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
    SETTING_LOCAL_INTERNET("Monitor Internet Lost"),
    SETTING_RELAY_CONNECTION("Monitor Lost the Relay"),
    SETTING_SERVER_CONNECTION("Sensor Lost Its Connection"),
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
    SETTING_USE_MICROPHONE("Turn On Microphone"),
    SETTING_ACOUSTIC_ALERT("Noise Alert"),
    SETTING_NOISE_LIMIT("Noise limit"),
    SETTING_LIGHT_ALERT("Ambient Light Sensor"),
    SETTING_LIGHT_LIMIT("Light limit"),
    SETTING_LIFT_ALERT("Lift / Height Change Sensor"),
    SETTING_SIREN_WAVE("Siren wave"),
    SETTING_HAPTIC_VIBRATION("Haptic vibration"),
    SETTING_OVERRIDE_SILENCE("Override Do Not Disturb"),
    SETTING_MAX_VOLUME("Maximum volume"),
    SETTING_VOLUME("Volume"),
    SETTING_ALARM_SIREN("%1\$s siren"),
    SETTING_ALARM_VIBRATION("%1\$s vibration"),

    // The Monitor's tamper evidence line (TamperFinding).
    TAMPER_EVIDENCE("Tamper evidence within %1\$s min: %2\$s"),
    EVIDENCE_SIT("sit"),
    EVIDENCE_VIBRATION("vibration"),
    EVIDENCE_TILT("tilt"),
    EVIDENCE_LIFT("lift"),
    EVIDENCE_NOISE("noise"),
    EVIDENCE_LIGHT("light"),
    EVIDENCE_OFFLINE("offline right after"),

    // The Monitor's alarm screen: an alarm since its time, or at it once ended (ISSUE-DEC22.6-O262); the Sensor's titles with its ID.
    ALARM_SINCE("%1\$s since %2\$s"),
    // Its condition held when the Sensor started, its start unknown (ISSUE-DEC27.12-O349).
    ALARM_SINCE_SENSOR_START("%1\$s since the Sensor's restart at %2\$s"),
    ALARM_AT_ENDED("%1\$s at %2\$s (event ended)"),
    // An event detected while the Sensor was offline, raised when its backlog came (ISSUE-DEC27.16-O353); also in Events.
    ALARM_WHILE_OFFLINE("%1\$s at %2\$s, while the Sensor was offline"),
    NAMED_TRACKER_FORCED_OFFLINE("Sensor %1\$s disconnected by force"),
    NAMED_TRACKER_OFFLINE("Sensor %1\$s lost its connection"),
    NAMED_POWER_DISCONNECTED("Sensor %1\$s power disconnected"),
    NAMED_LOW_BATTERY("Sensor %1\$s battery low"),
    NAMED_HIGH_TEMPERATURE("Sensor %1\$s temperature high"),
    NAMED_GPS_SIGNAL_LOSS("Sensor %1\$s GPS signal loss"),
    NAMED_JAMMING_SUSPECTED("Sensor %1\$s jamming suspected"),
    NAMED_SIT_ALERT("Sensor %1\$s touch or sit on the %2\$s"),
    NAMED_GPS_JUMP("Sensor %1\$s GPS jump"),
    NAMED_ACOUSTIC_ALERT("Sensor %1\$s noise"),
    NAMED_LIGHT_ALERT("Sensor %1\$s light"),
    NAMED_TILT_ALERT("Sensor %1\$s tilted"),
    NAMED_LIFT_ALERT("Sensor %1\$s lifted"),
    NAMED_VIBRATION_ALERT("Sensor %1\$s vibration"),
    NAMED_NOISE_DETECTION_OFF("Sensor %1\$s noise detection off"),

    // The Monitor's siren, pairing, Home Points and trail events.
    SIREN_STOPPED_AFTER("Siren stopped after %1\$s s"),
    SIREN_SILENCED("Siren silenced"),
    TEST_SIREN_QUIET_FOR("Test: siren quiet for %1\$s min"),
    TEST_SIREN_QUIET_ENDED("Test: siren quiet ended"),
    ALARM_SCREEN_NOT_OPENED("Alarm screen not opened: 'Appear on top' is off (Phone Setup)"),
    ALARM_SCREEN_AFTER_CALL("Alarm screen shown again after a call"),
    MONITOR_ID_CHANGED("Monitor ID changed from %1\$s to %2\$s"),
    SENSOR_ID_CHANGED("Sensor ID changed from %1\$s to %2\$s"), // ISSUE-JAN1.2-O386
    SENSOR_RENAMED_FOLLOWED("Sensor %1\$s renamed to %2\$s: following it"), // ISSUE-JAN1.2-O386
    HOME_POINT_ADDED("Home point added"),
    HOME_POINT_REMOVED("Home point %1\$s removed"),
    HOME_POINTS_ALL_REMOVED("All home points removed"),
    TRAIL_HISTORY_CLEARED("Trail history cleared"),
    TRAILS_CLEARED("%1\$s cleared (%2\$s rows)"),
    TRAILS_CLEARED_OLDER("%1\$s older than %2\$s cleared (%3\$s rows)"),
    TRAIL_SCOPE_BOTH("Trails"),
    TRAIL_SCOPE_SENSOR("Sensor trail"),
    TRAIL_SCOPE_OWN("This phone's trail"),
    FULL_REINITIALIZATION("Full re-initialization: unpaired from %1\$s, settings reset"),
    PAIRED_WITH("Paired with Sensor %1\$s"),
    UNPAIRED_FROM("Unpaired from Sensor %1\$s"),

    // The user's actions, details listed under All (ISSUE-DEC27.10-O345).
    CHIPS_TAPPED_ALARM_SCREEN("Chips tapped (%1\$s): alarm screen opened"),
    CHIPS_TAPPED_EVENTS("Chips tapped (%1\$s): Events opened"),
    CHASE_CHIP_TAPPED("Chase chip tapped (%1\$s)"),
    CHASE_COMMAND_SENT("Chase command sent: %1\$s"),
    CHASE_COMMAND_NOT_SENT("Chase command not sent: %1\$s"),
    CHASE_CHOICE_AUTO("automatic"),
    CHASE_CHOICE_ON("on"),
    CHASE_CHOICE_OFF("off"),
    MAP_SPAN_SET("Map span: %1\$s, Sensor trail %2\$s, this phone's trail %3\$s"),
    MAP_SPAN_HOURS("last %1\$s h"),
    MAP_SPAN_ALL("all"),
    RELAY_URL_SET("Relay address set: %1\$s"),
    EVENTS_CLEARED("Events cleared"),
    DAY_FILES_SHOWN("Saved days shown: %1\$s files"),
    DAY_VIEW_CLOSED("Saved days closed"),
    SIREN_TEST_STARTED("Siren test started"),
    SIREN_TEST_STOPPED("Siren test stopped"),
    STATISTICS_RESET("Statistics reset"),
    SENSOR_REINITIALIZATION("Full re-initialization: relay address reset"),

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
    SEAT_PHONE_BACK("Sit learning: phone back where the seat was recorded, seat decoding resumed"),

    // The Sensor's Phone Setup items and faults (SensorSetupItem, SensorFault) and its setup events.
    SETUP_ITEM_PRECISE_LOCATION("Precise Location"),
    SETUP_ITEM_BACKGROUND_LOCATION("Location '%1\$s'"),
    SETUP_ITEM_MICROPHONE("Microphone"),
    SETUP_ITEM_NOTIFICATIONS("Notifications"),
    SETUP_ITEM_BATTERY_UNRESTRICTED("Battery '%1\$s'"),
    SETUP_ITEM_KEEP_WHEN_UNUSED("Keep the Sensor When Unused"),
    SETUP_ITEM_SAMSUNG_NEVER_SLEEPING("Samsung '%1\$s'"),
    SETUP_ITEM_XIAOMI_AUTOSTART("Xiaomi '%1\$s'"),
    SETUP_ITEM_NOTIFICATION_ACCESS("Notification Access (optional)"),
    SETUP_ITEM_CAMERA("Camera for the Light Check (optional)"),
    FAULT_LOCATION_NEEDS_TAP("Location is off since the Sensor phone restarted: tap its notification or open the Sensor app"),
    FAULT_MICROPHONE_NEEDS_TAP("The microphone is off since the Sensor phone restarted: tap its notification or open the Sensor app"),
    FAULT_MICROPHONE_SILENCED("The microphone is silenced by the Sensor phone"),
    FAULT_MICROPHONE_UNAVAILABLE("The Sensor phone's microphone is not available"),
    FAULT_NO_LIGHT_SENSOR("The Sensor phone has no light sensor"),
    FAULT_CAMERA_NEEDS_TAP("The light check by camera is off since the Sensor phone restarted: tap its notification or open the Sensor app"),
    SETUP_ITEM_MISSING("%1\$s missing"),
    SETUP_COMPLETE("Phone setup complete"),
    SETUP_NEEDS_ATTENTION("Phone setup needs attention: %1\$s"),

    // The Sensor's link, service and file events.
    MONITOR_CONNECTED("A Monitor is connected"),
    NO_MONITOR_CONNECTED("No Monitor connected"),
    HEARD_FROM_MONITOR("Heard from Monitor %1\$s"),
    SERVICE_STARTED_VERSION("$SERVICE_STARTED (version %1\$s)"),
    SERVICE_STOPPED_EVENT(SERVICE_STOPPED),
    SERVICE_STOPPED_BECAUSE("$SERVICE_STOPPED: %1\$s"),
    STOP_TIME_UNKNOWN("%1\$s (after this, exact time unknown)"),
    STOP_PHONE_RESTARTED("phone shut down or restarted"),
    STOP_REASON_UNKNOWN("reason unknown"),
    EXIT_LOW_MEMORY("killed by Android for memory"),
    EXIT_CRASH("app crashed"),
    EXIT_ANR("app not responding, closed"),
    EXIT_USER_REQUESTED("force-stopped or app reinstalled"),
    EXIT_USER_STOPPED("phone user profile stopped"),
    EXIT_PACKAGE_UPDATED("app updated"),
    EXIT_PACKAGE_STATE_CHANGE("app disabled or changed"),
    EXIT_PERMISSION_CHANGE("a permission was withdrawn"),
    EXIT_EXCESSIVE_RESOURCE_USAGE("killed by Android for resource use"),
    EXIT_SIGNALED("killed by the system"),
    EXIT_FREEZER("killed while frozen"),
    EXIT_PROCESS_ENDED("process ended (Android reason %1\$s)"),
    EXIT_OTHER("killed by Android (reason %1\$s)"),
    GOING_SILENT("Going silent: %1\$s"),
    THERMAL_STATUS_CHANGED("Thermal status changed: %1\$s"),
    HOME_POINTS_RECEIVED_EVENT("$HOME_POINTS_RECEIVED: %1\$s, radius %2\$s m"),
    STARTED_WITHOUT_LOCATION("Started in the background without location: tracking resumes after a notification tap or opening the Sensor app"),
    SEQUENCE_CONTINUES("Sequence numbering continues at %1\$s (imported settings)"),
    LOOP_STALLED("Sensing loop stalled for %1\$s s: restarted"),
    RELAY_TRAFFIC_MONTH("Relay traffic this month: %1\$s of %2\$s (%3\$s%%)"),
    DUPLICATE_SENSOR(
        "%1\$s phones are connected as the Sensor '%2\$s': their rows mix. " +
            "Give each Sensor phone its own ID (Sensor app: Setup, Settings, Manual Device ID Setup)."
    ),
    DUPLICATE_SENSOR_CLEARED("Only one phone is connected as the Sensor '%1\$s' again"),
    SENSOR_SETTINGS_EXPORTED("Settings exported: ID %1\$s, next sequence %2\$s"),
    SENSOR_SETTINGS_EXPORTED_TO("Settings exported: ID %1\$s, next sequence %2\$s to %3\$s"),
    SENSOR_SETTINGS_IMPORTED("Settings imported: ID %1\$s, %2\$s home points"),
    UNKNOWN("unknown"),

    // The Sensor's detection settings (sensorBehaviourLines).
    DETECTION_SETTINGS_APPLIED("Detection settings applied (%1\$s): %2\$s"),
    BEHAVIOUR_SIT("Sit: %1\$s, placement %2\$s"),
    BEHAVIOUR_LIMIT("%1\$s: %2\$s, alert above %3\$s"),
    BEHAVIOUR_LIFT("Lift: %1\$s"),
    BEHAVIOUR_NO_MICROPHONE("Noise: Microphone not used"),
    BEHAVIOUR_ALARM("Alarm"),
    BEHAVIOUR_INHIBITED("Inhibited"),
    BEHAVIOUR_VIBRATION("Vibration"),
    BEHAVIOUR_TILT("Tilt"),
    BEHAVIOUR_NOISE("Noise"),
    BEHAVIOUR_LIGHT("Light"),
    BEHAVIOUR_OVER_BACKGROUND("%1\$s over the background"),
    BEHAVIOUR_TIMES_BACKGROUND("%1\$s the background"),

    // The Sensor's motion, sitting period, GPS and home area events.
    TILT_LIFT_SIT_ARMED("Tilt, lift and sit armed"),
    TILT_LIFT_SIT_WAITING("Tilt, lift and sit waiting for the phone to rest"),
    VIBRATION_ARMED("Vibration armed"),
    VIBRATION_WAITING("Vibration waiting for the phone to rest"),
    SIT_CONFIRMED("Sit confirmed: the sitter moved %1\$s s after sitting down"),
    SIT_UNCONFIRMED("Sit unconfirmed: no movement within %1\$s min (an empty seat or a still sitter)"),
    SIT_ENDED("Sit ended: seated %1\$s (%2\$s to %3\$s)"),
    SIT_ENDED_QUIET("Sit ended: no movement for %1\$s min; seated %2\$s (%3\$s to %4\$s, the last movement)"),
    SEATED_UNDER_A_MINUTE("under 1 min"),
    SEATED_MINUTES("%1\$s min"),
    NO_GPS_FIX("No current GPS fix (none, or older than %1\$s s)"),
    GPS_FIX_AGAIN("GPS fix current again"),
    // The satellite status withheld by the phone (ISSUE-DEC26.5-O335).
    GNSS_STATUS_LOST("Satellite status lost while the chip measures %1\$s satellites: no satellite count and no satellite jamming check"),
    GNSS_STATUS_BACK("Satellite status back: %1\$s satellites"),
    // The Monitor's own (ISSUE-DEC26.5-O341): it has no jamming check, only its GNSS graphs.
    GNSS_STATUS_LOST_MONITOR("Satellite status lost while the chip measures %1\$s satellites: no satellite count in the GNSS graphs of this Monitor"),
    HOME_AGAIN("Home again: %1\$s m from the nearest home point"),
    BREACH_ENDED_NO_HOME("Geofence breach ended: no home area set"),
    // Chase mode (ISSUE-DEC22.7-O264).
    CHASE_MODE_ON("Chase mode on: battery %1\$s %%, only the location runs, a fix every %2\$s s"),
    CHASE_MODE_STEP("Chase mode: battery %1\$s %%, a fix every %2\$s s"),
    CHASE_MODE_OFF_HOME("Chase mode off: home again, all detection runs"),
    CHASE_MODE_OFF_POWER("Chase mode off: on outside power, all detection runs"),
    CHASE_MODE_OFF_MONITOR("Chase mode off: the Monitor's command, all detection runs"),
    CHASE_COMMAND_AUTO("The Monitor's chase command: automatic"),
    CHASE_COMMAND_ON("The Monitor's chase command: on until home again"),
    CHASE_COMMAND_OFF("The Monitor's chase command: off until home again"),
    CHASE_COMMAND_AT_HOME("The Monitor's chase command ignored: the Sensor is in its home area"),

    // The Sensor's alarms; a %1$s detail is the detector's own measurement line.
    GEOFENCE_BREACH("Geofence breach: %1\$s m from the nearest home point (radius %2\$s m, accuracy %3\$s m)"),
    QUIET_JUMP("GPS %1\$s, no alarm - %2\$s"),
    OUTSIDE_AT_REST("GPS outside the home area, %1\$s m from the nearest home point (accuracy %2\$s m), but the phone has not moved: no breach until it moves"),
    JAMMING_SUSPECTED("Jamming suspected: %1\$s"),
    TILT_ALERT("Tilt alert: %1\$s"),
    LIFT_ALERT("Lift alert: %1\$s"),
    VIBRATION_ALERT("Vibration alert: %1\$s"),
    SIT_ALERT_CHECKING("Sit alert (checking): %1\$s"),
    ACOUSTIC_ALERT("Acoustic alert: level %1\$s dBFS, background %2\$s dBFS, jump %3\$s dB"),
    LIGHT_ALERT("Light alert: %1\$s lx, background %2\$s lx"),
    LIGHT_ALERT_FACTOR("Light alert: %1\$s lx, background %2\$s lx, %3\$s×"),
    LIGHT_ALERT_SATURATED("Light alert: over %1\$s lx (sensor saturated), background %2\$s lx"),
    INHIBITED_ON_MONITOR("%1\$s (inhibited on the Monitor)"),
    ALERT_COOLED_DOWN("%1\$s: not sent, the same kind alerted less than %2\$s s ago"),

    // The motion detectors' measurement lines (MotionSentinel, SeatedRest) and the seat decoder's say on a sit (SeatAlarmJudge).
    TILT_DETAIL("tilted %1\$s deg (limit %2\$s deg)"),
    SEATED_REST_OFF_POSITION("new resting position, %1\$s deg from the seat's recorded position (limit %2\$s deg)"),
    SEATED_REST_LEARNED("new resting position, %1\$s deg from before the sit (limit %2\$s deg, learned from %3\$s taught examples)"),
    SEATED_REST_FIXED("new resting position, %1\$s deg from before the sit (limit %2\$s deg, while seated)"),
    LIFT_DETAIL_ACCELEROMETER("accelerometer, about %1\$s cm up for %2\$s s"),
    LIFT_DETAIL_BAROMETER("barometer, height change %1\$s m"),
    LIFT_BARO_STILL_STEP("Barometer: height change %1\$s m with the phone at rest, no lift alarm"),
    VIBRATION_DETAIL("%1\$s hits in %2\$s s, strongest %3\$s g (limit %4\$s g)"),
    VIBRATION_DETAIL_SEATED("%1\$s hits in %2\$s s, strongest %3\$s g (limit %4\$s g while seated)"),
    SIT_FIRST_MOVE_DOWN("first move down %1\$s m/s²"),
    SIT_FIRST_MOVE_UP("first move up %1\$s m/s²"),
    SIT_JOLT("jolt %1\$s g"),
    SIT_TILT("tilt %1\$s deg"),
    SIT_BAROMETER_DROP("barometer drop %1\$s cm"),
    SIT_BAROMETER_RISE("barometer rise %1\$s cm"),
    SEAT_SIT_WAITS("Sit alert waits for the seat decoder: %1\$s"),
    SEAT_SIT_IN_PERIOD("Sit inside the sitting period, no new alert: %1\$s"),
    SEAT_DECODER_SIT("seat decoder: sit %1\$s s, score %2\$s"),
    SEAT_DECODER_STATE_UNKNOWN("%1\$s with the seat's state unknown: the fixed rules decide"),
    SEAT_DECODER_STOPPED("%1\$s; the seat decoder stopped judging the seat"),
    SEAT_DECODER_AGREES("%1\$s; the seat decoder agrees"),
    SEAT_DECODER_LATE("%1\$s; the seat decoder did not settle it within %2\$s s"),
    SEAT_DECODER_FOUND_SIT("%1\$s; the seat decoder: sit"),
    SEAT_DECODER_UNKNOWN_MOVEMENT("%1\$s; the seat decoder: unknown movement"),
    SEAT_SENT_EARLY("Sit alert sent early; the seat decoder settled the movement as %1\$s: %2\$s"),
    SEAT_NOT_ALARMED("Sit not alarmed: the seat decoder found %1\$s: %2\$s"),
    TEACH_ALERT_NOT_SENT("Seat teaching: %1\$s alert not sent: %2\$s"),

    // The Monitor's question after a drive and its event.
    DRIVE_QUESTION_TITLE("Sensor seems to be in a car: switch placement?"),
    DRIVE_QUESTION("It was driven and has been parked since %1\$s. In use: %2\$s. %3\$s"),
    DRIVE_NO_CAR_SEAT("There is no car seat placement yet: add one on the SEAT PLACEMENT screen."),
    DRIVE_PLACEMENT_TELLS("The chosen placement tells the Sensor which seat it is in."),
    DRIVE_PARKED("Sensor seems to be in a car: parked since %1\$s, placement %2\$s"),

    // A value shown as it is (a number with its unit, an ID, a version); a list ending in "and".
    VALUE("%1\$s"),
    LIST_AND("%1\$s and %2\$s"),

    // The Info screens' section titles and notes (InfoSections, the Info screens).
    INFO_SERVICE("SERVICE"),
    INFO_CONNECTION("CONNECTION"),
    INFO_POSITION("POSITION"),
    INFO_SENSORS("SENSORS"),
    INFO_PHONE("PHONE"),
    INFO_THIS_PHONE("THIS PHONE (MONITOR)"),
    INFO_NEWEST_ROW("SENSOR'S NEWEST ROW"),
    INFO_SENSOR_SECTION("SENSOR - %1\$s"),
    INFO_NOTE_SENSOR_INFO_OLD("No Info from the Sensor for %1\$s: the gray values are from then."),
    INFO_NOTE_WAITING("Waiting for the Sensor's Info: it answers while it is online."),
    INFO_NOTE_NO_SENSOR_DATA("Nothing from the Sensor yet: it answers while it is online."),
    INFO_NOTE_SERVICE_STOPPED("The Sensor service is stopped: start it to see its Info."),

    // The Info screens' labels.
    INFO_RUNNING_FOR("Running for"),
    INFO_SERVICE_LABEL("Service"),
    INFO_MOTION("Motion"),
    INFO_MICROPHONE("Microphone"),
    INFO_DETECTION_SETTINGS("Detection settings"),
    INFO_MONITOR_ONLINE("Monitor online"),
    INFO_LAST_MONITOR_ID("Last Monitor ID"),
    INFO_ROWS_OFFLINE("Rows held offline"),
    INFO_RELAY_TRAFFIC("Relay traffic this month"),
    INFO_HEAVIEST_KINDS("Heaviest kinds"),
    INFO_RELAY("Relay"),
    INFO_CONNECTED_FOR("Connected for"),
    INFO_DISCONNECTED_FOR("Disconnected for"),
    INFO_DROPOUTS("Dropouts"),
    INFO_COUNTING_SINCE("Counting since"),
    INFO_LATENCY("Latency"),
    INFO_SATELLITES("Satellites"),
    INFO_SIGNAL("Signal (mean)"),
    INFO_FIX("Fix"),
    INFO_POSITION_LABEL("Position"),
    INFO_ACCURACY("Accuracy"),
    INFO_SPEED("Speed"),
    INFO_FIX_AGE("Fix age"),
    INFO_HOME("Home"),
    INFO_VIBRATION("Vibration"),
    INFO_TILT("Tilt"),
    INFO_AIR_PRESSURE("Air pressure"),
    INFO_NOISE("Noise"),
    INFO_LIGHT("Light"),
    INFO_NETWORK("Network"),
    INFO_POWER_SAVING("Power saving"),
    INFO_STANDBY_BUCKET("Standby bucket"),
    INFO_BATTERY_OPTIMIZATION("Battery optimization"),
    INFO_FREE_STORAGE("Free storage"),
    INFO_BATTERY("Battery"),
    INFO_TEMPERATURE("Temperature"),
    INFO_GPS("GPS"),
    INFO_DISTANCE_TO_SENSOR("Distance to Sensor"),
    INFO_VERSION("Version"),
    INFO_MONITOR_ID("Monitor ID"),
    INFO_SENSOR_ID("Sensor ID"),
    INFO_SENT("Sent"),
    INFO_STATUS("Status"),

    // The Info screens' values; units and numbers are plain values.
    INFO_STOPPED("Stopped"),
    INFO_YES("Yes"),
    INFO_NO("No"),
    INFO_ON("On"),
    INFO_OFF("Off"),
    INFO_NONE("None"),
    INFO_SETTINGS_SAVED("saved %1\$s"),
    INFO_SETTINGS_DEFAULTS("defaults, never saved"),
    INFO_TRAFFIC_OF("%1\$s of %2\$s (%3\$s%%)"),
    INFO_CONNECTED("Connected"),
    INFO_DISCONNECTED("Disconnected"),
    INFO_DROPS("%1\$s (longest %2\$s, total %3\$s)"),
    INFO_SATELLITES_USED("%1\$s used / %2\$s in view"),
    INFO_NO_HOME_POINTS("No home points"),
    INFO_HOME_INSIDE("Inside: %1\$s from the nearest point (radius %2\$s m)"),
    INFO_HOME_OUTSIDE("Outside: %1\$s from the nearest point (radius %2\$s m)"),
    INFO_VIBRATION_VALUE("%1\$s (1 min peak %2\$s, limit %3\$s)"),
    INFO_NO_ACCELEROMETER("No accelerometer"),
    INFO_TILT_VALUE("%1\$s° (limit %2\$s°)"),
    INFO_NOT_ARMED("Not armed"),
    INFO_NO_BAROMETER("No barometer"),
    INFO_NOISE_VALUE("%1\$s dBFS (background %2\$s)"),
    INFO_NOT_LISTENING("Not listening"),
    INFO_LIGHT_VALUE("%1\$s lx (background %2\$s lx)"),
    INFO_NO_LIGHT_SENSOR("No light sensor"),
    INFO_NOT_MEASURING("Not measuring"),
    INFO_NOT_OPTIMIZED("Not optimized (exempt)"),
    INFO_OPTIMIZED("Optimized (may be stopped)"),
    INFO_BATTERY_CHARGING("%1\$s %%, charging"),
    INFO_NO_FIX("No fix"),
    INFO_GPS_VALUE("%1\$s, %2\$s old"),
    INFO_AGO("%1\$s ago"),
    BUCKET_EXEMPTED("Exempted"),
    BUCKET_ACTIVE("Active"),
    BUCKET_WORKING_SET("Working set"),
    BUCKET_FREQUENT("Frequent"),
    BUCKET_RARE("Rare"),
    BUCKET_RESTRICTED("Restricted"),
    BUCKET_OTHER("Bucket %1\$s"),
    NETWORK_WIFI("Wi-Fi"),
    NETWORK_MOBILE("Mobile"),
    NETWORK_ETHERNET("Ethernet"),
    NETWORK_OTHER("Other"),
    NETWORK_SWITCHED("Network: %1\$s to %2\$s"),
    NETWORK_LOST("Network lost: %1\$s"),
    NETWORK_BACK("Network back: %1\$s"),

    // The Sensor's motion and microphone states on the Info screens.
    MOTION_ARMED("Armed (accelerometer)"),
    MOTION_ARMED_BAROMETER("Armed (accelerometer + barometer)"),
    MOTION_TILT_ARMED("Tilt, lift and sit armed, vibration after the phone rests %1\$s s"),
    MOTION_VIBRATION_ARMED("Vibration armed, tilt, lift and sit after the phone rests %1\$s s"),
    MOTION_ARMS("Arms after the phone rests %1\$s s"),
    MOTION_INHIBITED("%1\$s; %2\$s inhibited on the Monitor"),
    MICROPHONE_DENIED("Audio Denied"),
    MICROPHONE_NEEDS_APP_OPEN("Off after a restart: tap its notification or open the Sensor app"),
    MICROPHONE_LISTENING("Listening"),
    MICROPHONE_SILENCED("Silenced by the system"),
    MICROPHONE_UNAVAILABLE("Not available"),
    MICROPHONE_TURNED_OFF("Off (not used by the Monitor)"),
    INFO_CHASE_PAUSED("Paused (chase mode)"),

    // The Graphs screens: section and panel titles, line labels, summaries and notes; units stay symbols.
    GRAPHS_MOTION("MOTION"),
    GRAPHS_GNSS("GNSS"),
    GRAPHS_CONNECTION("CONNECTION"),
    GRAPHS_PHONE_HEALTH("PHONE HEALTH"),
    GRAPHS_OTHER("OTHER"),
    GRAPHS_SENSOR_SECTION("SENSOR - %1\$s"),
    GRAPHS_SENSOR_LINE("Sensor"),
    GRAPHS_MONITOR_LINE("Monitor"),
    GRAPHS_PHONE_SUMMARIES("Sensor: %1\$s\nMonitor: %2\$s"),
    GRAPHS_VIBRATION("Vibration"),
    GRAPHS_TILT("Tilt"),
    GRAPHS_LIFT("Lift"),
    GRAPHS_BAROMETER("Barometer height"),
    GRAPHS_NOISE("Noise"),
    GRAPHS_LIGHT("Light"),
    GRAPHS_ACCURACY("Accuracy"),
    GRAPHS_SATELLITES("Satellites"),
    GRAPHS_SENSOR_SATELLITES("Sensor satellites"),
    GRAPHS_MONITOR_SATELLITES("Monitor satellites"),
    GRAPHS_MEAN_SIGNAL("Mean signal"),
    GRAPHS_RELAY_LINK_UP("Relay link up"),
    GRAPHS_LATENCY("Latency"),
    GRAPHS_ROWS_OFFLINE("Rows held offline"),
    GRAPHS_BATTERY("Battery"),
    GRAPHS_TEMPERATURE("Temperature"),
    GRAPHS_SENSOR_ROWS("Sensor rows"),
    GRAPHS_SITTING("Sitting"),
    GRAPHS_HOME_DISTANCE("Distance from home points"),
    GRAPHS_PEAK("Peak"),
    GRAPHS_LIMIT("Limit"),
    GRAPHS_USED("Used"),
    GRAPHS_IN_VIEW("In view"),
    GRAPHS_USED_SATELLITES("Used satellites"),
    GRAPHS_UP("Up"),
    GRAPHS_ROUND_TRIP("Round trip"),
    GRAPHS_HELD("Held"),
    GRAPHS_LEVEL("Level"),
    GRAPHS_CHARGING("Charging"),
    GRAPHS_LIFT_ALERT("Lift alert"),
    GRAPHS_LIVE_A_MINUTE("Live a minute"),
    GRAPHS_BACKFILLED_A_MINUTE("Backfilled a minute"),
    GRAPHS_MISSING("Missing"),
    GRAPHS_BREATHING_BAND("Breathing band across"),
    GRAPHS_MOVEMENT_LIMIT("Movement limit"),
    GRAPHS_FARTHEST_FIX("Farthest fix"),
    GRAPHS_BREACH_LIMIT("Breach limit"),
    GRAPHS_NO_DATA_IN_PERIOD("No data in this period"),
    GRAPHS_NEWEST("Newest %1\$s · range %2\$s"),
    GRAPHS_RANGE("%1\$s to %2\$s"),
    GRAPHS_SEATED_SHARE("Seated or moving %1\$s%% of the known time · %2\$s sits"),
    GRAPHS_DECODER_SHARE("%1\$s · decoder: occupied %2\$s%% · %3\$s sits"),
    GRAPHS_CONNECTED_SHARE("Connected %1\$s%% of the known time"),
    GRAPHS_NOTE_NO_SAMPLES("No samples yet: the Sensor takes one a minute while its service runs"),
    GRAPHS_NOTE_NO_SENSOR_SAMPLES("No Sensor samples yet: they are asked for while this screen is open and the Sensor is online"),
    GRAPHS_NOTE_SENSOR_SAMPLE_OLD("Newest Sensor sample %1\$s ago"),
    GRAPHS_STOP_FOR("%1\$s for %2\$s: %3\$s"),
    GRAPHS_STOP_UNTIL_NOW("%1\$s until now: %2\$s"),
    GRAPHS_STOPPED_ON_SENSOR("stopped on the Sensor phone"),
    GRAPHS_OUTAGE_FOR("%1\$s for %2\$s"),
    GRAPHS_OUTAGE_UNTIL_NOW("%1\$s until now");

    companion object {
        /** Each key by its name, built once: a text lookup must not scan all keys (ISSUE-DEC27.16-O352 (30)). */
        private val names: Map<String, UserTextKey> = entries.associateBy { it.name }

        /** The key of [name]; null for a key this version does not know (a newer phone's). */
        fun byName(name: String): UserTextKey? = names[name]
    }
}

/** A text shown as it is: a number with its unit, an ID, a version. */
fun plainText(value: Any): UserText = userText(UserTextKey.VALUE, value)

/** `a`, `a and b`, `a, b and c`, each item translated in its turn. */
fun andList(items: List<UserTextArg>): UserTextArg =
    if (items.size <= 1) UserTextArg.list(items) else UserTextArg.of(userText(UserTextKey.LIST_AND, UserTextArg.list(items.dropLast(1)), items.last()))

/** The user's text for a failure: a refused file by its problem, any other by its own message or class name. */
fun Exception.userTextArg(): UserTextArg =
    if (this is SettingsFileException) UserTextArg.of(userText()) else UserTextArg.of(message ?: javaClass.simpleName)
