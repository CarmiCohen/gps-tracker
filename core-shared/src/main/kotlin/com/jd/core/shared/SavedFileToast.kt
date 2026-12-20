package com.jd.core.shared

/**
 * The toast after a file went straight to the GPS-Tracker folder: what was saved and the folder only, since Android
 * cuts a toast at two lines and a full path ended in `...` (ISSUE-NOV25.11-O141). The Events line keeps the full path.
 * [savedTo] is the shown path, such as `Download/GPS-Tracker/Settings/M-Dec16-1826.json`, giving `GPS-Tracker/Settings`.
 */
fun savedFileToast(what: String, savedTo: String): String = "$what saved in ${savedFolder(savedTo)}"

/** The folder part of a shown path for [savedFileToast] and the Monitor's toasts by key (ISSUE-NOV25.22-O152). */
fun savedFolder(savedTo: String): String = savedTo.substringBeforeLast('/').substringAfter('/')
