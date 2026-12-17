package com.jd.core.shared

/**
 * The toast after a file went straight to the GPS-Tracker folder: what was saved and the folder only, since Android
 * cuts a toast at two lines and a full path ended in `...` (ISSUE-NOV25.11-O141). The Events line keeps the full path.
 * [savedTo] is the shown path, such as `Download/GPS-Tracker/Settings/M-Dec16-1826.json`, giving `GPS-Tracker/Settings`.
 */
fun savedFileToast(what: String, savedTo: String): String =
    "$what saved in ${savedTo.substringBeforeLast('/').substringAfter('/')}"
