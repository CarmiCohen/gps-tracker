package com.jd.app.monitor

import com.jd.core.shared.UserText
import com.jd.core.shared.UserTextArg
import com.jd.core.shared.UserTextKey
import com.jd.core.shared.savedFolder
import com.jd.core.shared.userText
import com.jd.core.ui.Texts
import com.jd.core.ui.display
import com.jd.core.ui.shown

/**
 * The texts of the settings and trail files' outcomes (ISSUE-NOV25.22-O152): the event keeps the text by key, the toast
 * shows it in the phone's language. The toast is the event's text unless the file went straight to the GPS-Tracker
 * folder: then it names only the folder, since a toast is cut at two lines (ISSUE-NOV25.11-O141).
 */
data class FileOutcome(val event: UserText, val toast: UserText = event)

fun settingsExported(homePoints: Int, trailPoints: Int, savedTo: String?): FileOutcome =
    if (savedTo == null) FileOutcome(userText(UserTextKey.SETTINGS_EXPORTED, homePoints, trailPoints))
    else FileOutcome(
        userText(UserTextKey.SETTINGS_EXPORTED_TO, homePoints, trailPoints, savedTo),
        userText(UserTextKey.SETTINGS_SAVED_IN, savedFolder(savedTo))
    )

fun settingsImported(trackerId: String?, homePoints: Int, trailPoints: Int): UserText =
    userText(UserTextKey.SETTINGS_IMPORTED, trackerId ?: UserTextKey.NONE, homePoints, trailPoints)

fun trailsSaved(points: Int, savedTo: String?): FileOutcome =
    if (savedTo == null) FileOutcome(userText(UserTextKey.TRAILS_SAVED, points))
    else FileOutcome(
        userText(UserTextKey.TRAILS_SAVED_TO, points, savedTo),
        userText(UserTextKey.TRAIL_POINTS_SAVED_IN, points, savedFolder(savedTo))
    )

/** [otherTracker] is the file's Sensor when it is not the paired one, so its trail is not on this map. */
fun trailsLoaded(points: Int, otherTracker: String?): UserText =
    if (otherTracker == null) userText(UserTextKey.TRAILS_LOADED, points)
    else userText(UserTextKey.TRAILS_LOADED_OTHER_TRACKER, points, otherTracker)

/** The toast for the day files the map could not show: each one's problem, or null when all were shown. */
fun dayFilesNotShownText(problems: List<UserTextArg>, texts: Texts): String? =
    if (problems.isEmpty()) null
    else userText(UserTextKey.DAY_FILES_NOT_SHOWN, problems.joinToString(", ") { it.shown(texts) }).display(texts)
