package com.jd.core.shared

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A span shorter than this reads `<start>, for <length>`, a longer one `<start>, until hh:mm`, the start's own time
 * shown beside it (ISSUE-DEC23.19-O284).
 */
const val SPAN_LENGTH_SHOWN_MS = 15 * 60_000L

/** A link's drop or a GPS gap shorter than this is listed only under All (ISSUE-DEC23.19-O284). */
const val SHORT_SPAN_MS = 30_000L

/**
 * The Events list's merged spans (ISSUE-DEC23.19-O284): each start of a [SpanKind] and its end shown as one line under
 * Main, [summaries] by the start's id; the end, any repeated start before it, a span shorter than its kind's short
 * limit and the chase mode's step lines are in [detailIds], listed only under All. Display only: All lists the events
 * as recorded. A start not yet ended keeps its own line.
 */
data class EventSpans(val summaries: Map<String, UserText>, val detailIds: Set<String>)

/**
 * The start and end of one kind of span. [keepsEnd]: the end tells something of its own (chase mode's reason, the
 * service's version), so the merged line ends with it. [identity] tells spans of the same kind apart (a Sensor ID).
 */
enum class SpanKind(
    starts: Set<UserTextKey>,
    ends: Set<UserTextKey>,
    val shortMs: Long? = null,
    val keepsEnd: Boolean = false
) {
    RELAY(
        setOf(UserTextKey.RELAY_CONNECTION_LOST),
        setOf(UserTextKey.RELAY_CONNECTED, UserTextKey.RELAY_CONNECTED_RESTARTED, UserTextKey.RELAY_CONNECTED_KEPT_RUNNING),
        SHORT_SPAN_MS
    ) {
        // ISSUE-JAN1.7-O387: an end that tells the drop's cause ends the merged line.
        override fun keepsEnd(end: EventEntry): Boolean = end.text?.key != UserTextKey.RELAY_CONNECTED.name
    },
    SENSOR_OFFLINE(setOf(UserTextKey.SENSOR_OFFLINE), setOf(UserTextKey.SENSOR_ONLINE)),
    DUPLICATE_SENSOR(setOf(UserTextKey.DUPLICATE_SENSOR), setOf(UserTextKey.DUPLICATE_SENSOR_CLEARED)) {
        override fun identity(event: EventEntry): String? =
            event.text?.args?.getOrNull(if (event.text.key == UserTextKey.DUPLICATE_SENSOR.name) 1 else 0)?.value
    },
    NO_MONITOR(setOf(UserTextKey.NO_MONITOR_CONNECTED), setOf(UserTextKey.MONITOR_CONNECTED), SHORT_SPAN_MS),
    NO_GPS_FIX(setOf(UserTextKey.NO_GPS_FIX), setOf(UserTextKey.GPS_FIX_AGAIN), SHORT_SPAN_MS),
    // ISSUE-DEC26.5-O335, ISSUE-DEC26.5-O341: the Sensor's and the Monitor's own.
    GNSS_STATUS(setOf(UserTextKey.GNSS_STATUS_LOST, UserTextKey.GNSS_STATUS_LOST_MONITOR), setOf(UserTextKey.GNSS_STATUS_BACK)),
    CHASE_MODE(
        setOf(UserTextKey.CHASE_MODE_ON),
        setOf(UserTextKey.CHASE_MODE_OFF_HOME, UserTextKey.CHASE_MODE_OFF_POWER, UserTextKey.CHASE_MODE_OFF_MONITOR),
        keepsEnd = true
    ),
    SERVICE_STOPPED(emptySet(), emptySet(), keepsEnd = true) {
        override fun isStart(event: EventEntry): Boolean = event.isServiceStop()
        override fun isEnd(event: EventEntry): Boolean = event.isServiceStart()
    };

    private val startNames = starts.mapTo(HashSet()) { it.name }
    private val endNames = ends.mapTo(HashSet()) { it.name }

    open fun isStart(event: EventEntry): Boolean = event.text?.key in startNames
    open fun isEnd(event: EventEntry): Boolean = event.text?.key in endNames
    open fun identity(event: EventEntry): String? = null
    open fun keepsEnd(end: EventEntry): Boolean = keepsEnd
}

/** Lines that only tell how a span went on, listed only under All: chase mode's step (ISSUE-DEC23.19-O284). */
private val SPAN_DETAIL_KEYS = setOf(UserTextKey.CHASE_MODE_STEP.name)

/** The merged spans of [events], each phone's own (a Monitor's list also holds its Sensor's); see [EventSpans]. */
fun eventSpans(events: List<EventEntry>, formatTime: (Long) -> String = ::spanTime): EventSpans {
    val summaries = HashMap<String, UserText>()
    val details = HashSet<String>()
    events.filter { it.text?.key in SPAN_DETAIL_KEYS }.mapTo(details) { it.id }
    events.groupBy { it.source to it.trackerId }.values.forEach { phone ->
        val ordered = phone.sortedBy { it.timestampMs }
        SpanKind.entries.forEach { kind ->
            val open = HashMap<String?, EventEntry>()
            ordered.forEach { event ->
                val identity = kind.identity(event)
                when {
                    kind.isStart(event) -> if (open.containsKey(identity)) details += event.id else open[identity] = event
                    kind.isEnd(event) -> open.remove(identity)?.let { start ->
                        details += event.id
                        val lengthMs = event.timestampMs - start.timestampMs
                        if (kind.shortMs != null && lengthMs < kind.shortMs) details += start.id
                        summaries[start.id] = spanText(
                            start.textArg(), lengthMs, formatTime(event.timestampMs), event.textArg().takeIf { kind.keepsEnd(event) }
                        )
                    }
                }
            }
        }
    }
    return EventSpans(summaries, details)
}

/**
 * [start]'s line with its span: `, for <length>` under [SPAN_LENGTH_SHOWN_MS], else `, until <endTime>`; [length]
 * given where it is known apart from [lengthMs] (the Sensor's sitting period), null for a length not known, which
 * reads `until`. [then], when given, ends the line: the end's own text.
 */
fun spanText(
    start: UserTextArg,
    lengthMs: Long,
    endTime: String,
    then: UserTextArg? = null,
    length: String? = durationText(lengthMs)
): UserText {
    val shortLength = length?.takeIf { lengthMs < SPAN_LENGTH_SHOWN_MS }
    return when {
        shortLength != null && then != null -> userText(UserTextKey.SPAN_FOR_THEN, start, shortLength, then)
        shortLength != null -> userText(UserTextKey.SPAN_FOR, start, shortLength)
        then != null -> userText(UserTextKey.SPAN_UNTIL_THEN, start, endTime, then)
        else -> userText(UserTextKey.SPAN_UNTIL, start, endTime)
    }
}

/** The event's text as an argument: by key where it has one, else its English message. */
fun EventEntry.textArg(): UserTextArg = text?.let { UserTextArg.of(it) } ?: UserTextArg.of(message)

private fun spanTime(timeMs: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timeMs))
