package com.jd.app.monitor

/** The first Monitor's application ID; a second copy adds a suffix to it (ISSUE-DEC17.8-O253). */
const val MONITOR_APPLICATION_ID = "com.jd.app.monitor"

/**
 * The copy letter of a Monitor installed beside another one on the same phone (ISSUE-DEC17.8-O253): `B` for
 * `com.jd.app.monitor.b`, empty for the first Monitor. It tells the copies' saved files apart in the shared folder.
 */
fun monitorCopyLetter(packageName: String): String =
    packageName.removePrefix(MONITOR_APPLICATION_ID).removePrefix(".").uppercase()
