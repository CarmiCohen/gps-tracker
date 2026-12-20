package com.jd.core.shared

import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The settings file both apps export and import, so the phone setup survives a reinstall (ISSUE-NOV10.8-O80, user
 * decisions 2026-11-10 and 2026-11-16). Each app writes its own format, named in the file, so a Sensor file is refused
 * by the Monitor and the other way round.
 */
const val SETTINGS_FILE_VERSION = 1

/** Writes every field, defaults too, so the file is complete; reads files of later versions that only added fields. */
val SettingsFileJson = Json {
    encodeDefaults = true
    ignoreUnknownKeys = true
}

/** Why a settings or trail file was refused; an app shows it in its own language (ISSUE-NOV25.22-O152). */
enum class SettingsFileProblem {
    /** Not a file of the expected format, or no JSON at all. */
    NOT_THIS_FORMAT,
    /** Written by a newer app version than this one reads. */
    NEWER_VERSION,
    /** The picked file could not be opened. */
    NOT_OPENED
}

/**
 * A file that is not this app's settings file, or one this version cannot read. [problem] and [format] (the expected
 * format's name) give the user's text ([userText]); the message is its English form.
 */
class SettingsFileException(val problem: SettingsFileProblem, val format: String = "") :
    Exception(userTextOf(problem, format).english()) {

    fun userText(): UserText = userTextOf(problem, format)

    private companion object {
        fun userTextOf(problem: SettingsFileProblem, format: String): UserText = when (problem) {
            SettingsFileProblem.NOT_THIS_FORMAT -> userText(UserTextKey.FILE_NOT_THIS_FORMAT, format)
            SettingsFileProblem.NEWER_VERSION -> userText(UserTextKey.FILE_NEWER_VERSION)
            SettingsFileProblem.NOT_OPENED -> userText(UserTextKey.FILE_NOT_OPENED)
        }
    }
}

/** Refuses a file of another [format] than [expected], or of a later [version] than this app reads. */
fun checkSettingsFile(format: String, version: Int, expected: String) {
    if (format != expected) throw SettingsFileException(SettingsFileProblem.NOT_THIS_FORMAT, expected)
    if (version > SETTINGS_FILE_VERSION) throw SettingsFileException(SettingsFileProblem.NEWER_VERSION, expected)
}

/** The settings files' folder inside GPS-Tracker, apart from the weekly trail folders (ISSUE-DEC16.6-O248). */
const val SETTINGS_FOLDER = "Settings"

/** The app letters of the settings file names: M for the Monitor, S for the Sensor. */
const val MONITOR_SETTINGS_LETTER = "M"
const val SENSOR_SETTINGS_LETTER = "S"

/** The suggested file name, the app's letter and the time in the day files' style, such as `M-Dec15-1423.json`. */
fun settingsFileName(appLetter: String, nowMs: Long): String =
    "$appLetter-${SimpleDateFormat("MMMdd-HHmm", Locale.US).format(Date(nowMs))}.json"

/**
 * The revision an imported setting gets: newer than the one stored here and the one in the file, so the peer takes it
 * over any copy it holds, as after an edit (ISSUE-NOV10.8-O83).
 */
fun importedRevision(stored: Long, imported: Long, nowMs: Long): Long = maxOf(nowMs, stored + 1, imported + 1)

/** The file's alert settings, with a Sensor part newer than [stored]'s, so the Sensor takes them. */
fun AlertSettings.importedOver(stored: AlertSettings, nowMs: Long): AlertSettings =
    copy(sensorRevision = importedRevision(stored.sensorRevision, sensorRevision, nowMs))

/** The file's geofence, newer than [stored], so the Sensor takes it. */
fun GeofenceConfig.importedOver(stored: GeofenceConfig, nowMs: Long): GeofenceConfig =
    copy(revision = importedRevision(stored.revision, revision, nowMs))
