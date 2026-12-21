package com.jd.app.sensor

import com.jd.core.shared.InfoScreenState
import com.jd.core.shared.SensorInfo
import com.jd.core.shared.UserText
import com.jd.core.shared.UserTextKey
import com.jd.core.shared.sensorInfoSections

/** The Sensor's own Info screen (ISSUE-NOV10.8-O84 part 2); [info] is null while the service is stopped. */
fun sensorInfoScreen(info: SensorInfo?): InfoScreenState =
    if (info == null) InfoScreenState(noteText = UserText(UserTextKey.INFO_NOTE_SERVICE_STOPPED))
    else InfoScreenState(sections = sensorInfoSections(info), satellites = info.satellites)

/** The Info screen refreshes this often while it is open. */
internal const val INFO_REFRESH_MS = 1_000L
