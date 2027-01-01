package com.jd.app.sensor

import android.app.ApplicationExitInfo
import com.jd.core.shared.EventEntry
import com.jd.core.shared.EventLevel
import com.jd.core.shared.PastEvent
import com.jd.core.shared.RelayLinkChange
import com.jd.core.shared.text
import com.jd.core.shared.SERVICE_STOPPED_KIND
import com.jd.core.shared.SensorSetupReport
import com.jd.core.shared.UserText
import com.jd.core.shared.UserTextArg
import com.jd.core.shared.UserTextKey
import com.jd.core.shared.isServiceLifecycle
import com.jd.core.shared.isServiceStop
import com.jd.core.shared.userText

/** An event to record: its level and text by key (ISSUE-NOV10.8-O84, ISSUE-NOV25.22-O152), and its time if before now. */
data class LoggedEvent(val level: EventLevel, val text: UserText, val atMs: Long? = null) {
    constructor(level: EventLevel, key: UserTextKey, atMs: Long? = null) : this(level, UserText(key), atMs)

    val message: String get() = text.message()
}

/**
 * The event for a change of the phone setup the Sensor reports (ISSUE-NOV10.8-O84), or null when the missing items and
 * faults are unchanged: a new detection settings revision alone is recorded where it is applied.
 */
fun setupChangeEvent(previous: SensorSetupReport?, current: SensorSetupReport): LoggedEvent? {
    if (previous != null && previous.missing == current.missing && previous.faults == current.faults) return null
    val problems = current.missing.map { userText(UserTextKey.SETUP_ITEM_MISSING, it.labelText(current.language)) } +
        current.faults.map { UserText(it.textKey) }
    return if (problems.isEmpty()) LoggedEvent(EventLevel.INFO, UserTextKey.SETUP_COMPLETE)
    else LoggedEvent(EventLevel.WARNING, userText(UserTextKey.SETUP_NEEDS_ATTENTION, UserTextArg.clauses(problems)))
}

/** The relay link's change at [atMs]: a stall is dated at its unanswered ping (ISSUE-DEC29.2-O368). */
fun relayLinkEvent(isConnected: Boolean, atMs: Long? = null): LoggedEvent =
    if (isConnected) LoggedEvent(EventLevel.INFO, UserTextKey.RELAY_CONNECTED, atMs)
    else LoggedEvent(EventLevel.WARNING, UserTextKey.RELAY_CONNECTION_LOST, atMs)

/** The relay link's [change], a reconnect with its cause where known (ISSUE-JAN1.7-O387). */
fun relayLinkEvent(change: RelayLinkChange): LoggedEvent =
    LoggedEvent(if (change.isConnected) EventLevel.INFO else EventLevel.WARNING, change.text(), change.atMs)

fun monitorLinkEvent(isOnline: Boolean): LoggedEvent =
    LoggedEvent(EventLevel.INFO, if (isOnline) UserTextKey.MONITOR_CONNECTED else UserTextKey.NO_MONITOR_CONNECTED)

/** The first message of the Monitor [monitorId] since the service started (ISSUE-NOV22.7-O135). */
fun monitorHeardEvent(monitorId: String): LoggedEvent = LoggedEvent(EventLevel.INFO, userText(UserTextKey.HEARD_FROM_MONITOR, monitorId))

fun serviceStartedText(versionName: String): UserText = userText(UserTextKey.SERVICE_STARTED_VERSION, versionName)

/** How the previous Sensor process ended, as Android recorded it (`ApplicationExitInfo`, API 30+). */
data class ProcessExit(val timestampMs: Long, val reason: Int)

/**
 * The stop the previous run did not record (ISSUE-NOV15.4-O98), or null when it did: only `onDestroy` records
 * a stop, so a process killed by Android, a crash, an app update or a phone shutdown left the log's last
 * start without a stop. Called on the next start, before it records its own. With an Android exit record after that
 * start, the first one gives the event its reason and time (a later one may be a run without the service); otherwise
 * the event follows the last one the run recorded, as the phone's restart when that came before [bootTimeMs].
 * [exits] is asked only when a stop is missing.
 */
fun unrecordedStopEvent(events: List<EventEntry>, bootTimeMs: Long, exits: () -> List<ProcessExit>): PastEvent? {
    val lastLifecycle = events.lastOrNull { it.isServiceLifecycle() }
    if (lastLifecycle == null || lastLifecycle.isServiceStop()) return null
    val exit = exits().filter { it.timestampMs >= lastLifecycle.timestampMs }.minByOrNull { it.timestampMs }
    if (exit != null) return stopEvent(exitReasonText(exit.reason), exit.timestampMs)
    val lastSeenMs = events.last().timestampMs
    val cause = if (lastSeenMs < bootTimeMs) UserTextKey.STOP_PHONE_RESTARTED else UserTextKey.STOP_REASON_UNKNOWN
    return stopEvent(userText(UserTextKey.STOP_TIME_UNKNOWN, cause), lastSeenMs + 1)
}

private fun stopEvent(reason: UserText, atMs: Long) =
    PastEvent(EventLevel.WARNING, userText(UserTextKey.SERVICE_STOPPED_BECAUSE, reason), atMs, kind = SERVICE_STOPPED_KIND)

/** Android's exit reason in words; the constants are compile-time values, so this also runs below API 30. */
fun exitReasonText(reason: Int): UserText = when (reason) {
    ApplicationExitInfo.REASON_LOW_MEMORY -> UserText(UserTextKey.EXIT_LOW_MEMORY)
    ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE -> UserText(UserTextKey.EXIT_CRASH)
    ApplicationExitInfo.REASON_ANR -> UserText(UserTextKey.EXIT_ANR)
    ApplicationExitInfo.REASON_USER_REQUESTED -> UserText(UserTextKey.EXIT_USER_REQUESTED)
    ApplicationExitInfo.REASON_USER_STOPPED -> UserText(UserTextKey.EXIT_USER_STOPPED)
    ApplicationExitInfo.REASON_PACKAGE_UPDATED -> UserText(UserTextKey.EXIT_PACKAGE_UPDATED)
    ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE -> UserText(UserTextKey.EXIT_PACKAGE_STATE_CHANGE)
    ApplicationExitInfo.REASON_PERMISSION_CHANGE -> UserText(UserTextKey.EXIT_PERMISSION_CHANGE)
    ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> UserText(UserTextKey.EXIT_EXCESSIVE_RESOURCE_USAGE)
    ApplicationExitInfo.REASON_SIGNALED -> UserText(UserTextKey.EXIT_SIGNALED)
    ApplicationExitInfo.REASON_FREEZER -> UserText(UserTextKey.EXIT_FREEZER)
    ApplicationExitInfo.REASON_DEPENDENCY_DIED, ApplicationExitInfo.REASON_INITIALIZATION_FAILURE,
    ApplicationExitInfo.REASON_EXIT_SELF -> userText(UserTextKey.EXIT_PROCESS_ENDED, reason)
    else -> userText(UserTextKey.EXIT_OTHER, reason)
}
