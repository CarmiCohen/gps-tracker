package com.jd.core.ui

import androidx.annotation.StringRes
import com.jd.core.shared.EventEntry
import com.jd.core.shared.UserText
import com.jd.core.shared.UserTextArg
import com.jd.core.shared.UserTextKey

/** [text] in the phone's language; null for a key this version does not know (ISSUE-NOV25.22-O152). */
fun UserText.shown(texts: Texts): String? {
    val known = UserTextKey.entries.find { it.name == key } ?: return null
    return texts.get(known.resource(), *args.map { it.shown(texts) }.toTypedArray())
}

/** An argument in the phone's language: a nested text translated, a value as it is. */
fun UserTextArg.shown(texts: Texts): String = text?.let { it.shown(texts) ?: it.english() ?: "" } ?: value.orEmpty()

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
}
