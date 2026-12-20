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

/** One argument: a [value] shown as it is (a number, a time, an ID, a file name) or a [text] translated in its turn. */
@Serializable
data class UserTextArg(val value: String? = null, val text: UserText? = null) {
    fun english(): String = text?.let { it.english() ?: "" } ?: value.orEmpty()

    companion object {
        fun of(value: Any): UserTextArg = UserTextArg(value = value.toString())
        fun of(text: UserText): UserTextArg = UserTextArg(text = text)
        fun of(key: UserTextKey): UserTextArg = UserTextArg(text = UserText(key))
    }
}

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
    ARCHIVE_FOLDER_NOT_SET("Daily trail folder not set: %1\$s")
}

/** The user's text for a failure: a refused file by its problem, any other by its own message or class name. */
fun Exception.userTextArg(): UserTextArg =
    if (this is SettingsFileException) UserTextArg.of(userText()) else UserTextArg.of(message ?: javaClass.simpleName)
