package com.jd.core.ui

import androidx.annotation.StringRes
import com.jd.core.shared.EventEntry
import com.jd.core.shared.LIST_SEPARATOR
import com.jd.core.shared.UserText
import com.jd.core.shared.UserTextArg
import com.jd.core.shared.UserTextKey

/** [text] in the phone's language; null for a key this version does not know (ISSUE-NOV25.22-O152). */
fun UserText.shown(texts: Texts): String? {
    val known = UserTextKey.entries.find { it.name == key } ?: return null
    return texts.get(known.resource(), *args.map { it.shown(texts) }.toTypedArray())
}

/** An argument in the phone's language: a nested text translated, a list item by item, a value as it is. */
fun UserTextArg.shown(texts: Texts): String {
    text?.let { return it.shown(texts) ?: it.english() ?: "" }
    list?.let { items -> return items.joinToString(LIST_SEPARATOR) { it.shown(texts) } }
    return value.orEmpty()
}

/** This phone's own text (a toast): its key is always known here, so the key itself only guards a mistake. */
fun UserText.display(texts: Texts): String = shown(texts) ?: key

/** The event's text as the Events list shows it: by its key where it has one, else its English message. */
fun EventEntry.shownText(texts: Texts): String = text?.shown(texts) ?: message

/** The strings.xml text of each key; `when` keeps the list complete. */
@StringRes
internal fun UserTextKey.resource(): Int = when (this) {
    UserTextKey.NONE -> R.string.text_none
    UserTextKey.FILE_NOT_THIS_FORMAT -> R.string.text_file_not_this_format
    UserTextKey.FILE_NEWER_VERSION -> R.string.text_file_newer_version
    UserTextKey.FILE_NOT_OPENED -> R.string.text_file_not_opened
    UserTextKey.SETTINGS_EXPORTED -> R.string.text_settings_exported
    UserTextKey.SETTINGS_EXPORTED_TO -> R.string.text_settings_exported_to
    UserTextKey.SETTINGS_SAVED_IN -> R.string.text_settings_saved_in
    UserTextKey.EXPORT_FAILED -> R.string.text_export_failed
    UserTextKey.SETTINGS_IMPORTED -> R.string.text_settings_imported
    UserTextKey.IMPORT_FAILED -> R.string.text_import_failed
    UserTextKey.TRAILS_SAVED -> R.string.text_trails_saved
    UserTextKey.TRAILS_SAVED_TO -> R.string.text_trails_saved_to
    UserTextKey.TRAIL_POINTS_SAVED_IN -> R.string.text_trail_points_saved_in
    UserTextKey.TRAIL_SAVE_FAILED -> R.string.text_trail_save_failed
    UserTextKey.TRAILS_LOADED -> R.string.text_trails_loaded
    UserTextKey.TRAILS_LOADED_OTHER_TRACKER -> R.string.text_trails_loaded_other_tracker
    UserTextKey.TRAIL_LOAD_FAILED -> R.string.text_trail_load_failed
    UserTextKey.DAY_FILES_NOT_SHOWN -> R.string.text_day_files_not_shown
    UserTextKey.DAY_FILE_WITHOUT_POINTS -> R.string.text_day_file_without_points
    UserTextKey.ARCHIVE_FOLDER_SET -> R.string.text_archive_folder_set
    UserTextKey.ARCHIVE_FOLDER_NOT_SET -> R.string.text_archive_folder_not_set
    UserTextKey.ALARM_TRACKER_FORCED_OFFLINE -> R.string.text_alarm_tracker_forced_offline
    UserTextKey.ALARM_TAMPER_SUSPECTED -> R.string.text_alarm_tamper_suspected
    UserTextKey.ALARM_TRACKER_OFFLINE -> R.string.text_alarm_tracker_offline
    UserTextKey.ALARM_POWER_DISCONNECTED -> R.string.text_alarm_power_disconnected
    UserTextKey.ALARM_LOW_BATTERY -> R.string.text_alarm_low_battery
    UserTextKey.ALARM_HIGH_TEMPERATURE -> R.string.text_alarm_high_temperature
    UserTextKey.ALARM_RELAY_DISCONNECTED -> R.string.text_alarm_relay_disconnected
    UserTextKey.ALARM_LOCAL_INTERNET_OFFLINE -> R.string.text_alarm_local_internet_offline
    UserTextKey.ALARM_GPS_SIGNAL_LOSS -> R.string.text_alarm_gps_signal_loss
    UserTextKey.ALARM_JAMMING_SUSPECTED -> R.string.text_alarm_jamming_suspected
    UserTextKey.ALARM_SIT_ALERT -> R.string.text_alarm_sit_alert
    UserTextKey.ALARM_GPS_JUMP -> R.string.text_alarm_gps_jump
    UserTextKey.ALARM_GEOFENCE_BREACH -> R.string.text_alarm_geofence_breach
    UserTextKey.ALARM_ACOUSTIC_ALERT -> R.string.text_alarm_acoustic_alert
    UserTextKey.ALARM_LIGHT_ALERT -> R.string.text_alarm_light_alert
    UserTextKey.ALARM_TILT_ALERT -> R.string.text_alarm_tilt_alert
    UserTextKey.ALARM_LIFT_ALERT -> R.string.text_alarm_lift_alert
    UserTextKey.ALARM_VIBRATION_ALERT -> R.string.text_alarm_vibration_alert
    UserTextKey.ALARM_NOISE_DETECTION_OFF -> R.string.text_alarm_noise_detection_off
    UserTextKey.REPEAT_STILL_ACTIVE -> R.string.text_repeat_still_active
    UserTextKey.REPEAT_STILL_DISCONNECTED -> R.string.text_repeat_still_disconnected
    UserTextKey.REPEAT_STILL_NO_CONNECTION -> R.string.text_repeat_still_no_connection
    UserTextKey.REPEAT_STILL_OUTSIDE_HOME -> R.string.text_repeat_still_outside_home
    UserTextKey.ALARM_RAISED -> R.string.text_alarm_raised
    UserTextKey.ALARM_RAISED_SILENT -> R.string.text_alarm_raised_silent
    UserTextKey.ALARM_RAISED_INHIBITED -> R.string.text_alarm_raised_inhibited
    UserTextKey.ALARM_REPEATED -> R.string.text_alarm_repeated
    UserTextKey.ALARM_ENDED -> R.string.text_alarm_ended
    UserTextKey.ALARM_ENDED_FOR -> R.string.text_alarm_ended_for
    UserTextKey.ALARMS_ACKNOWLEDGED -> R.string.text_alarms_acknowledged
    UserTextKey.SUMMARY_ENDED -> R.string.text_summary_ended
    UserTextKey.SUMMARY_ENDED_AFTER -> R.string.text_summary_ended_after
    UserTextKey.SUMMARY_STILL_ACTIVE -> R.string.text_summary_still_active
    UserTextKey.SUMMARY_ACKNOWLEDGED -> R.string.text_summary_acknowledged
    UserTextKey.SENSOR_ONLINE -> R.string.text_sensor_online
    UserTextKey.SENSOR_OFFLINE -> R.string.text_sensor_offline
    UserTextKey.RELAY_CONNECTED -> R.string.text_relay_connected
    UserTextKey.RELAY_CONNECTION_LOST -> R.string.text_relay_connection_lost
    UserTextKey.HOME_POINTS_SHARED -> R.string.text_home_points_shared
    UserTextKey.HOME_RADIUS_SET -> R.string.text_home_radius_set
}
