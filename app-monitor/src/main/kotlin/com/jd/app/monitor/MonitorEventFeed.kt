package com.jd.app.monitor

import com.jd.core.shared.EventEntry
import com.jd.core.shared.EventLog
import com.jd.core.shared.USER_ACTION_LEVEL
import com.jd.core.shared.UserTextKey
import com.jd.core.shared.userText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** The Events list and the map strip's taps and chase commands it records (ISSUE-DEC27.16-O352 (19)). */
class MonitorEventFeed(
    private val scope: CoroutineScope,
    private val eventLog: EventLog,
    private val chaseCommandSender: ChaseCommandSender
) {
    /** This phone's events and the paired Sensor's, oldest first (ISSUE-NOV10.8-O84). */
    val entries: StateFlow<List<EventEntry>> = eventLog.events

    /** Empties the log, which then holds only that it was cleared (ISSUE-DEC27.10-O345). */
    fun clearEvents() {
        eventLog.clear()
        eventLog.record(USER_ACTION_LEVEL, userText(UserTextKey.EVENTS_CLEARED))
    }

    /**
     * The chase [command] to the followed Sensor, sent again until confirmed (ISSUE-DEC25.16-O264); [onResult] tells
     * whether it went out. The pick is an event (ISSUE-DEC27.10-O345).
     */
    fun sendChaseCommand(command: com.jd.core.shared.ChaseCommand, onResult: (Boolean) -> Unit) {
        scope.launch {
            val sent = chaseCommandSender.send(command)
            eventLog.record(chaseCommandEvent(command, sent))
            onResult(sent)
        }
    }

    /** A tap on the map's state strip and where it led (ISSUE-DEC27.10-O345). */
    fun recordStripTap(chips: List<StateChip>, target: StripTap) {
        eventLog.record(stripTapEvent(chips, target))
    }

    /** A tap on the chase chip [label] (ISSUE-DEC27.10-O345). */
    fun recordChaseChipTap(label: String) {
        eventLog.record(chaseChipTapEvent(label))
    }
}
