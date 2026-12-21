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
    UserTextKey.SETTINGS_CHANGED -> R.string.text_settings_changed
    UserTextKey.SETTING_CHANGED -> R.string.text_setting_changed
    UserTextKey.SETTING_ON -> R.string.text_setting_on
    UserTextKey.SETTING_OFF -> R.string.text_setting_off
    UserTextKey.VOLUME_CUSTOM -> R.string.text_volume_custom
    UserTextKey.VOLUME_SYSTEM -> R.string.text_volume_system
    UserTextKey.SIREN_WAVE_SIREN -> R.string.text_siren_wave_siren
    UserTextKey.SIREN_WAVE_CHIMES -> R.string.text_siren_wave_chimes
    UserTextKey.SIREN_WAVE_PULSE -> R.string.text_siren_wave_pulse
    UserTextKey.TAMPER_LIMIT_ONE_POINT -> R.string.text_tamper_limit_one_point
    UserTextKey.TAMPER_LIMIT_POINTS -> R.string.text_tamper_limit_points
    UserTextKey.SEAT_CHAIR -> R.string.text_seat_chair
    UserTextKey.SEAT_SOFA -> R.string.text_seat_sofa
    UserTextKey.SEAT_CAR_SEAT -> R.string.text_seat_car_seat
    UserTextKey.SEAT_KIND_CHAIR -> R.string.text_seat_kind_chair
    UserTextKey.SEAT_KIND_SOFA -> R.string.text_seat_kind_sofa
    UserTextKey.SEAT_KIND_CAR_SEAT -> R.string.text_seat_kind_car_seat
    UserTextKey.SEAT_PLACEMENT_NAMED -> R.string.text_seat_placement_named
    UserTextKey.SETTING_SIREN -> R.string.text_setting_siren
    UserTextKey.SETTING_ALERT_SCREEN -> R.string.text_setting_alert_screen
    UserTextKey.SETTING_LOCAL_INTERNET -> R.string.text_setting_local_internet
    UserTextKey.SETTING_RELAY_CONNECTION -> R.string.text_setting_relay_connection
    UserTextKey.SETTING_SERVER_CONNECTION -> R.string.text_setting_server_connection
    UserTextKey.SETTING_SIGNAL_LOSS -> R.string.text_setting_signal_loss
    UserTextKey.SETTING_JAMMER_DETECTION -> R.string.text_setting_jammer_detection
    UserTextKey.SETTING_DISTANCE -> R.string.text_setting_distance
    UserTextKey.SETTING_GPS_STALLING -> R.string.text_setting_gps_stalling
    UserTextKey.SETTING_LONG_TIME_GAP -> R.string.text_setting_long_time_gap
    UserTextKey.SETTING_POWER -> R.string.text_setting_power
    UserTextKey.SETTING_LOW_BATTERY -> R.string.text_setting_low_battery
    UserTextKey.SETTING_BATTERY_HEALTH -> R.string.text_setting_battery_health
    UserTextKey.SETTING_HIGH_TEMPERATURE -> R.string.text_setting_high_temperature
    UserTextKey.SETTING_SYSTEM_STORAGE_LOW -> R.string.text_setting_system_storage_low
    UserTextKey.SETTING_TAMPER_SUSPICION -> R.string.text_setting_tamper_suspicion
    UserTextKey.SETTING_TAMPER_LIMIT -> R.string.text_setting_tamper_limit
    UserTextKey.SETTING_SIT_ALERT -> R.string.text_setting_sit_alert
    UserTextKey.SETTING_PLACEMENT -> R.string.text_setting_placement
    UserTextKey.SETTING_TAMPER_ALERT -> R.string.text_setting_tamper_alert
    UserTextKey.SETTING_VIBRATION_LIMIT -> R.string.text_setting_vibration_limit
    UserTextKey.SETTING_TILT_ALERT -> R.string.text_setting_tilt_alert
    UserTextKey.SETTING_TILT_LIMIT -> R.string.text_setting_tilt_limit
    UserTextKey.SETTING_USE_MICROPHONE -> R.string.text_setting_use_microphone
    UserTextKey.SETTING_ACOUSTIC_ALERT -> R.string.text_setting_acoustic_alert
    UserTextKey.SETTING_NOISE_LIMIT -> R.string.text_setting_noise_limit
    UserTextKey.SETTING_LIGHT_ALERT -> R.string.text_setting_light_alert
    UserTextKey.SETTING_LIGHT_LIMIT -> R.string.text_setting_light_limit
    UserTextKey.SETTING_LIFT_ALERT -> R.string.text_setting_lift_alert
    UserTextKey.SETTING_SIREN_WAVE -> R.string.text_setting_siren_wave
    UserTextKey.SETTING_HAPTIC_VIBRATION -> R.string.text_setting_haptic_vibration
    UserTextKey.SETTING_OVERRIDE_SILENCE -> R.string.text_setting_override_silence
    UserTextKey.SETTING_MAX_VOLUME -> R.string.text_setting_max_volume
    UserTextKey.SETTING_VOLUME -> R.string.text_setting_volume
    UserTextKey.SETTING_STATE_SOUND -> R.string.text_setting_state_sound
    UserTextKey.SETTING_STATE_VIBRATION -> R.string.text_setting_state_vibration
    UserTextKey.SETTING_EVENT_SOUND -> R.string.text_setting_event_sound
    UserTextKey.SETTING_EVENT_VIBRATION -> R.string.text_setting_event_vibration
    UserTextKey.TAMPER_EVIDENCE -> R.string.text_tamper_evidence
    UserTextKey.EVIDENCE_SIT -> R.string.text_evidence_sit
    UserTextKey.EVIDENCE_VIBRATION -> R.string.text_evidence_vibration
    UserTextKey.EVIDENCE_TILT -> R.string.text_evidence_tilt
    UserTextKey.EVIDENCE_LIFT -> R.string.text_evidence_lift
    UserTextKey.EVIDENCE_NOISE -> R.string.text_evidence_noise
    UserTextKey.EVIDENCE_LIGHT -> R.string.text_evidence_light
    UserTextKey.EVIDENCE_REPEATS -> R.string.text_evidence_repeats
    UserTextKey.EVIDENCE_OFFLINE -> R.string.text_evidence_offline
    UserTextKey.ALARM_SINCE -> R.string.text_alarm_since
    UserTextKey.ALARM_SINCE_CLEARED -> R.string.text_alarm_since_cleared
    UserTextKey.NAMED_TRACKER_FORCED_OFFLINE -> R.string.text_named_tracker_forced_offline
    UserTextKey.NAMED_TRACKER_OFFLINE -> R.string.text_named_tracker_offline
    UserTextKey.NAMED_POWER_DISCONNECTED -> R.string.text_named_power_disconnected
    UserTextKey.NAMED_LOW_BATTERY -> R.string.text_named_low_battery
    UserTextKey.NAMED_HIGH_TEMPERATURE -> R.string.text_named_high_temperature
    UserTextKey.NAMED_GPS_SIGNAL_LOSS -> R.string.text_named_gps_signal_loss
    UserTextKey.NAMED_JAMMING_SUSPECTED -> R.string.text_named_jamming_suspected
    UserTextKey.NAMED_SIT_ALERT -> R.string.text_named_sit_alert
    UserTextKey.NAMED_GPS_JUMP -> R.string.text_named_gps_jump
    UserTextKey.NAMED_ACOUSTIC_ALERT -> R.string.text_named_acoustic_alert
    UserTextKey.NAMED_LIGHT_ALERT -> R.string.text_named_light_alert
    UserTextKey.NAMED_TILT_ALERT -> R.string.text_named_tilt_alert
    UserTextKey.NAMED_LIFT_ALERT -> R.string.text_named_lift_alert
    UserTextKey.NAMED_VIBRATION_ALERT -> R.string.text_named_vibration_alert
    UserTextKey.NAMED_NOISE_DETECTION_OFF -> R.string.text_named_noise_detection_off
    UserTextKey.SIREN_STOPPED_AFTER -> R.string.text_siren_stopped_after
    UserTextKey.SIREN_SILENCED -> R.string.text_siren_silenced
    UserTextKey.ALARM_SCREEN_NOT_OPENED -> R.string.text_alarm_screen_not_opened
    UserTextKey.MONITOR_ID_CHANGED -> R.string.text_monitor_id_changed
    UserTextKey.HOME_POINT_ADDED -> R.string.text_home_point_added
    UserTextKey.HOME_POINT_REMOVED -> R.string.text_home_point_removed
    UserTextKey.HOME_POINTS_ALL_REMOVED -> R.string.text_home_points_all_removed
    UserTextKey.TRAIL_HISTORY_CLEARED -> R.string.text_trail_history_cleared
    UserTextKey.FULL_REINITIALIZATION -> R.string.text_full_reinitialization
    UserTextKey.PAIRED_WITH -> R.string.text_paired_with
    UserTextKey.UNPAIRED_FROM -> R.string.text_unpaired_from
    UserTextKey.LABEL_SIT -> R.string.text_label_sit
    UserTextKey.LABEL_STAND_UP -> R.string.text_label_stand_up
    UserTextKey.LABEL_SHIFT -> R.string.text_label_shift
    UserTextKey.LABEL_STILL_SEATED -> R.string.text_label_still_seated
    UserTextKey.LABEL_EMPTY -> R.string.text_label_empty
    UserTextKey.LABEL_KNOCK -> R.string.text_label_knock
    UserTextKey.LABEL_PHONE_HANDLED -> R.string.text_label_phone_handled
    UserTextKey.LABEL_OBJECT_ON -> R.string.text_label_object_on
    UserTextKey.LABEL_OBJECT_OFF -> R.string.text_label_object_off
    UserTextKey.LABEL_SEATED_MOVE -> R.string.text_label_seated_move
    UserTextKey.LABEL_CHAIR_MOVED -> R.string.text_label_chair_moved
    UserTextKey.SEAT_STATE_OCCUPIED -> R.string.text_seat_state_occupied
    UserTextKey.SEAT_STATE_EMPTY -> R.string.text_seat_state_empty
    UserTextKey.SEAT_STATE_UNKNOWN -> R.string.text_seat_state_unknown
    UserTextKey.SEAT_SPAN -> R.string.text_seat_span
    UserTextKey.SUFFIX_DECODER -> R.string.text_suffix_decoder
    UserTextKey.SUFFIX_DECODER_NOTHING -> R.string.text_suffix_decoder_nothing
    UserTextKey.SUFFIX_SEAT_SET -> R.string.text_suffix_seat_set
    UserTextKey.TAUGHT -> R.string.text_taught
    UserTextKey.TAUGHT_QUIET -> R.string.text_taught_quiet
    UserTextKey.TAUGHT_NOT_QUIET -> R.string.text_taught_not_quiet
    UserTextKey.TAUGHT_MOVEMENT_BEFORE -> R.string.text_taught_movement_before
    UserTextKey.TAUGHT_MOVEMENT_AFTER -> R.string.text_taught_movement_after
    UserTextKey.TAUGHT_NO_MOVEMENT -> R.string.text_taught_no_movement
    UserTextKey.VERDICT_CONFIRMED -> R.string.text_verdict_confirmed
    UserTextKey.VERDICT_CORRECTED -> R.string.text_verdict_corrected
    UserTextKey.VERDICT_LABEL_UNKNOWN -> R.string.text_verdict_label_unknown
    UserTextKey.VERDICT_NOT_KEPT -> R.string.text_verdict_not_kept
    UserTextKey.NOTHING_REMOVED -> R.string.text_nothing_removed
    UserTextKey.EXAMPLES_CLEARED -> R.string.text_examples_cleared
    UserTextKey.EXAMPLE_REMOVED -> R.string.text_example_removed
    UserTextKey.EXAMPLE_DROPPED -> R.string.text_example_dropped
    UserTextKey.AN_EXAMPLE -> R.string.text_an_example
    UserTextKey.RETRAIN_NO_TAKES -> R.string.text_retrain_no_takes
    UserTextKey.RETRAIN_NO_TAUGHT -> R.string.text_retrain_no_taught
    UserTextKey.SEAT_CHANGES_RIGHT -> R.string.text_seat_changes_right
    UserTextKey.RETRAIN_RIGHT_BEFORE -> R.string.text_retrain_right_before
    UserTextKey.RETRAIN_NO_MODEL_BEFORE -> R.string.text_retrain_no_model_before
    UserTextKey.TAUGHT_AGREEMENT -> R.string.text_taught_agreement
    UserTextKey.TAUGHT_AGREEMENT_MISSED -> R.string.text_taught_agreement_missed
    UserTextKey.RETRAIN_REJECTED -> R.string.text_retrain_rejected
    UserTextKey.RETRAINED_ONE -> R.string.text_retrained_one
    UserTextKey.RETRAINED -> R.string.text_retrained
    UserTextKey.RETRAINED_UNDO -> R.string.text_retrained_undo
    UserTextKey.RETRAIN_FAILED_KEPT -> R.string.text_retrain_failed_kept
    UserTextKey.RETRAIN_FAILED -> R.string.text_retrain_failed
    UserTextKey.RETRAIN_BUSY -> R.string.text_retrain_busy
    UserTextKey.UNDO_NO_PREVIOUS -> R.string.text_undo_no_previous
    UserTextKey.RETRAIN_UNDONE -> R.string.text_retrain_undone
    UserTextKey.UNDO_FAILED -> R.string.text_undo_failed
    UserTextKey.TEACH_HOLD_CAPPED -> R.string.text_teach_hold_capped
    UserTextKey.SEAT_PHONE_MOVED -> R.string.text_seat_phone_moved
    UserTextKey.SEAT_PHONE_BACK -> R.string.text_seat_phone_back
}
