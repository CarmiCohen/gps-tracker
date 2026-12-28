package com.jd.core.shared

/**
 * The folder part of a shown path for the toasts after a file went straight to the GPS-Tracker folder: Android cuts a
 * toast at two lines, so it names the folder only (ISSUE-NOV25.11-O141, ISSUE-NOV25.22-O152); the Events line keeps the
 * full path. `Download/GPS-Tracker/Settings/M-Dec16-1826.json` gives `GPS-Tracker/Settings`.
 */
fun savedFolder(savedTo: String): String = savedTo.substringBeforeLast('/').substringAfter('/')
