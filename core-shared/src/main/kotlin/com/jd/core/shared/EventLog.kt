package com.jd.core.shared

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors
import kotlin.random.Random

/** The phone an event happened on (ISSUE-NOV10.8-O84). */
@Serializable
enum class EventSource(val label: String) { MONITOR("Monitor"), SENSOR("Sensor") }

/** How an event is shown: ALARM and WARNING stand out, DETAIL is listed only under the All filter ([EventFilter]). */
@Serializable
enum class EventLevel { ALARM, WARNING, INFO, DETAIL }

/**
 * One event. [trackerId] is the Sensor a Monitor received a Sensor event from (ISSUE-NOV15.6-O100 part 7, Nov17.2), so
 * a re-paired Monitor can tell the Sensors apart; null for a phone's own events and for Sensor events received before.
 * [kind] is the violation type of a Sensor alarm (ISSUE-NOV23.4-O139), so a Monitor can tell which of its own alarms
 * answered it, or one of the event kinds below (SIMP-NOV23.4-S1, Nov23.9); null for any other event and for a Sensor
 * before Nov23.4. [recordedMs] is when an event dated back ([timestampMs] earlier: a seat span at its start, a taught
 * tap, a past event) was recorded on its phone, null when recorded at its date (ISSUE-DEC9.6-O219). [text], when set,
 * is [message] by key, shown in the phone's language (ISSUE-NOV25.22-O152); the English [message] stays for the code
 * that reads it, the logs and a key the showing phone does not know.
 */
@Serializable
data class EventEntry(
    val id: String,
    val timestampMs: Long,
    val source: EventSource,
    val level: EventLevel,
    val message: String,
    val trackerId: String? = null,
    val kind: String? = null,
    val recordedMs: Long? = null,
    val text: UserText? = null
) {
    /** The order a phone recorded its events in, which the Monitor's catch-up follows ([PeerEventCatchUp]). */
    val recordedAtMs: Long get() = recordedMs ?: timestampMs
}

/**
 * The start of the Sensor's service start and stop events (ISSUE-NOV15.4-O98); the Graphs read them to explain a gap in
 * the Sensor's samples (ISSUE-NOV15.6-O100 part 3), so they live here and not in the Sensor app.
 */
const val SERVICE_STARTED = "Sensor service started"
const val SERVICE_STOPPED = "Sensor service stopped"

/**
 * The start of the Sensor's event for a Monitor's new Home Points: a DETAIL event (ISSUE-NOV23.4-O139) that is still
 * sent to the Monitors, so theirs lists it under All too.
 */
const val HOME_POINTS_RECEIVED = "Home points received"

/**
 * The [EventEntry.kind] of the Sensor's service start, service stop and Home Points events (SIMP-NOV23.4-S1), so the
 * code reads the kind and the wording stays free; an event without a kind is none of them (SIMP-NOV23.9-S1).
 */
const val SERVICE_STARTED_KIND = "SERVICE_STARTED"
const val SERVICE_STOPPED_KIND = "SERVICE_STOPPED"
const val HOME_POINTS_RECEIVED_KIND = "HOME_POINTS_RECEIVED"

/**
 * The level of a user's action on this phone (a chip tap, a chase command, the map span, home points, clearing, a siren
 * test): a DETAIL, listed under All only, so the alarms and connection events stand out (ISSUE-DEC27.10-O345). Pairing,
 * unpairing and a full re-initialization keep their own levels: they change what the phone guards.
 */
val USER_ACTION_LEVEL = EventLevel.DETAIL

/**
 * The level of a saved file's event, both apps' `Settings exported` and the Monitor's `Trails saved`: a user action
 * (ISSUE-NOV25.12-O142); a failed save stays a WARNING.
 */
val FILE_SAVED_LEVEL = USER_ACTION_LEVEL

/**
 * The level of a user's settings activity on this phone (a settings change, the home radius, the Monitor ID, the trail
 * folder, the relay address, an import): a user action (ISSUE-DEC23.17-O282).
 */
val SETTINGS_EVENT_LEVEL = USER_ACTION_LEVEL

/**
 * The event of a relay address the user saved, as the phone will use it, or null when that is the address already in
 * use (ISSUE-DEC27.10-O345).
 */
fun relayUrlSetText(before: String?, after: String?): UserText? =
    RelayConfig.resolve(after).takeIf { it != RelayConfig.resolve(before) }?.let { userText(UserTextKey.RELAY_URL_SET, it) }

fun EventEntry.isServiceStart(): Boolean = kind == SERVICE_STARTED_KIND
fun EventEntry.isServiceStop(): Boolean = kind == SERVICE_STOPPED_KIND
fun EventEntry.isServiceLifecycle(): Boolean = isServiceStart() || isServiceStop()
fun EventEntry.isHomePointsReceived(): Boolean = kind == HOME_POINTS_RECEIVED_KIND

/**
 * The Sensor's service start and stop events a Monitor needs to shade the stops among the samples after [afterMs]
 * (ISSUE-NOV15.6-O100 part 7, Nov17.2): those after the last start at or before [afterMs], oldest first. A stop learned
 * after the fact may be dated before [afterMs], but never before the start of the run it ended.
 */
fun List<EventEntry>.serviceLifecycleSince(afterMs: Long): List<EventEntry> {
    val lifecycle = filter { it.isServiceLifecycle() }.sortedBy { it.timestampMs }
    val runStart = lifecycle.indexOfLast { it.timestampMs <= afterMs && it.isServiceStart() }
    return lifecycle.drop(runStart + 1)
}

/** An event learned after the fact, at the time it happened (ISSUE-NOV15.4-O98), of [kind] if given (see [EventEntry.kind]). */
data class PastEvent(val level: EventLevel, val text: UserText, val timestampMs: Long, val kind: String? = null) {
    val message: String get() = text.message()
}

/**
 * Sensor events as the Monitor receives them (ISSUE-NOV10.8-O84). [completeAfterMs], when set, says the batch holds all
 * of the Sensor's peer events (see [forPeer]) newer than it, up to its newest (ISSUE-NOV15.4-O98 part 4); null for the
 * start and stop events sent with graph samples and for a Sensor before Nov17.5.
 */
data class SensorEventBatch(val trackerId: String, val events: List<EventEntry>, val completeAfterMs: Long? = null)

/** Peer events to send, holding all of them newer than [afterMs] (ISSUE-NOV15.4-O98 part 4). */
data class PeerEvents(val afterMs: Long, val events: List<EventEntry>)

/**
 * The Events list's filter, one choice of three (ISSUE-NOV25.25-O156; until then two toggles, Alarms and More). The
 * DETAIL events, and the events of a list's `detailIds` whatever their level (ISSUE-NOV23.4-O139), are listed only
 * under [ALL].
 */
enum class EventFilter(val label: String) {
    /** Only the ALARM events (ISSUE-NOV25.12-O142). */
    ALARMS("Alarms"),

    /** Every event but the details: the list as it opens. */
    MAIN("Main"),

    /** Every event (named More, and Details before ISSUE-NOV25.12-O142). */
    ALL("All")
}

/**
 * The events of the whole log that pass [filter], newest first; see [EventFilter] for [detailIds]. No period: the log
 * keeps [EventLog.RETENTION_MS] and older events are reached by scrolling (ISSUE-DEC24.4-O294). [sensorShown] is the
 * Monitor's Sensor checkbox (ISSUE-DEC27.11-O346): true lists every Sensor event under any filter, false none, null
 * (no checkbox) leaves them to [filter].
 */
fun List<EventEntry>.shown(filter: EventFilter, detailIds: Set<String> = emptySet(), sensorShown: Boolean? = null): List<EventEntry> =
    filter {
        if (sensorShown != null && it.source == EventSource.SENSOR) return@filter sensorShown
        when (filter) {
            EventFilter.ALL -> true
            EventFilter.MAIN -> it.level != EventLevel.DETAIL && it.id !in detailIds
            EventFilter.ALARMS -> it.level == EventLevel.ALARM && it.id !in detailIds
        }
    }.sortedByDescending { it.timestampMs }

/**
 * An event's time in the Events list (ISSUE-DEC24.4-O294): `HH:mm:ss` on the day of [nowMs], `dd/MM HH:mm` on any other
 * day, so an older row is never read as today's.
 */
fun eventListTime(timeMs: Long, nowMs: Long, zone: TimeZone = TimeZone.getDefault()): String {
    val pattern = if (dayOf(timeMs, zone) == dayOf(nowMs, zone)) "HH:mm:ss" else "dd/MM HH:mm"
    return SimpleDateFormat(pattern, Locale.US).apply { timeZone = zone }.format(Date(timeMs))
}

private fun dayOf(timeMs: Long, zone: TimeZone): Pair<Int, Int> =
    Calendar.getInstance(zone).apply { timeInMillis = timeMs }.let { it.get(Calendar.YEAR) to it.get(Calendar.DAY_OF_YEAR) }

/**
 * The events the Sensor sends its Monitors (ISSUE-NOV10.8-O84): all but the DETAIL ones, oldest first; the Home Points
 * received are sent though DETAIL (ISSUE-NOV23.4-O139), rare and the Monitor's own change, and so are the seat decoder's
 * spans (ISSUE-DEC1.6-O188), which the Monitor lists under All and will correct.
 */
fun List<EventEntry>.forPeer(): List<EventEntry> =
    filter { it.level != EventLevel.DETAIL || it.isHomePointsReceived() || it.seatSpanLabel() != null }

/**
 * The newest [EventLog.PEER_EVENTS_SENT] peer events, sent each time a Monitor comes online and at each new event while
 * one is (ISSUE-NOV10.8-O84), with the time of the newest one left out, so a Monitor that missed older ones asks for
 * them (ISSUE-NOV15.4-O98 part 4); 0 when none is left out.
 */
fun List<EventEntry>.newestForPeer(): PeerEvents {
    val peer = forPeer().sortedBy { it.recordedAtMs }
    val sent = peer.takeLast(EventLog.PEER_EVENTS_SENT)
    return PeerEvents(peer.getOrNull(peer.size - sent.size - 1)?.recordedAtMs ?: 0L, sent)
}

/**
 * The answer to a Monitor's request for the peer events recorded after [afterMs] (ISSUE-NOV15.4-O98 part 4): in the
 * order recorded, [EventLog.PEER_EVENTS_SENT] a message, each chunk complete after the previous one's newest, so an
 * answer cut short still leaves the Monitor without holes. Recorded, not dated: an event dated back is still sent
 * (ISSUE-DEC9.6-O219).
 */
fun List<EventEntry>.peerEventsAfter(afterMs: Long): List<PeerEvents> {
    var after = afterMs
    return forPeer().filter { it.recordedAtMs > afterMs }.sortedBy { it.recordedAtMs }.chunked(EventLog.PEER_EVENTS_SENT).map { chunk ->
        PeerEvents(after, chunk).also { after = chunk.last().recordedAtMs }
    }
}

/**
 * The Monitor's side of the Sensor events' catch-up (ISSUE-NOV15.4-O98 part 4). It holds [syncedMs], the time up to
 * which it has every peer event of the Sensor, on the Sensor's clock and in the order the Sensor recorded them
 * ([EventEntry.recordedAtMs], ISSUE-DEC9.6-O219): at start, the last recorded Sensor event it keeps. A
 * batch complete after a time not later than that moves it on; one complete only after a later time shows a hole, and
 * [received] returns the time to ask the Sensor for the events after, at most once per [RETRY_MS], so the live batches
 * that arrive while an answer comes in do not ask again.
 */
class PeerEventCatchUp(private var syncedMs: Long, private val clock: () -> Long) {
    private var requestedAtMs: Long? = null

    fun received(batch: SensorEventBatch): Long? {
        val completeAfterMs = batch.completeAfterMs ?: return null
        if (batch.events.isEmpty()) return null
        if (completeAfterMs <= syncedMs) {
            syncedMs = maxOf(syncedMs, batch.events.maxOf { it.recordedAtMs })
            return null
        }
        val nowMs = clock()
        requestedAtMs?.let { if (nowMs - it in 0 until RETRY_MS) return null }
        requestedAtMs = nowMs
        return syncedMs
    }

    companion object {
        const val RETRY_MS = 30_000L

        /** Where a Monitor keeping [events] starts for the Sensor [trackerId]: its last recorded event, or 0 for all. */
        fun syncedFrom(events: List<EventEntry>, trackerId: String): Long =
            events.filter { it.source == EventSource.SENSOR && it.trackerId == trackerId }.maxOfOrNull { it.recordedAtMs } ?: 0L
    }
}

/** Each change of a link from its first up on, so a phone that starts offline logs no loss before it ever connected. */
fun Flow<Boolean>.linkChanges(): Flow<Boolean> = distinctUntilChanged().dropWhile { !it }

/**
 * Each change of the relay link as [LinkStats] counts it, from its first up on, with its time in [LinkStats.changedAtMs]:
 * a stalled link is down from its unanswered ping, so the Events line tells the same span as the graphs (ISSUE-DEC29.2-O368).
 */
fun Flow<LinkStats>.linkStateChanges(): Flow<LinkStats> = distinctUntilChangedBy { it.isConnected }.dropWhile { !it.isConnected }

/** One line per event, in the given order, for the Export button. */
fun eventLogText(events: List<EventEntry>): String {
    val format = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
    return events.joinToString(separator = "\n", postfix = if (events.isEmpty()) "" else "\n") {
        "${format.format(Date(it.timestampMs))}  ${it.source.label.padEnd(7)}  ${it.level.name.padEnd(7)}  ${it.message}"
    }
}

/** Where this phone's events go (ISSUE-DEC9.6-O225: the seat's wiring records through it, so its tests can read them). */
interface EventRecorder {
    /**
     * Adds an event, dated [atMs] if given, else now; returns its id. Only by key, so every phone shows it in its own
     * language, its English the message (ISSUE-DEC23.2-O272).
     */
    fun record(level: EventLevel, text: UserText, kind: String? = null, atMs: Long? = null): String
}

/**
 * The phone's event log (ISSUE-NOV10.8-O84): what happened, kept for [RETENTION_MS] and across restarts, in a file of
 * one JSON line per event. Writes run in order on one background thread, so callers on any thread never wait for
 * storage; [events] shows the result. A line cut short by a crash is skipped on reading.
 *
 * The Monitor's log also holds the Sensor's events, which it receives with [merge].
 */
class EventLog(
    file: File,
    private val source: EventSource,
    private val clock: () -> Long = System::currentTimeMillis,
    writer: CoroutineDispatcher = Executors.newSingleThreadExecutor { Thread(it, "EventLog").apply { isDaemon = true } }
        .asCoroutineDispatcher()
) : EventRecorder {
    private val scope = CoroutineScope(SupervisorJob() + writer)
    private val json = Json { ignoreUnknownKeys = true }
    private val lines = JsonLinesFile(file, "EventLog")

    private val _events = MutableStateFlow<List<EventEntry>>(emptyList())

    /** Every kept event, oldest first. */
    val events: StateFlow<List<EventEntry>> = _events.asStateFlow()

    init {
        scope.launch { load() } // The single writer thread runs it before any later change.
    }

    /**
     * Adds an event of this phone, now or at [atMs] if it was found later (ISSUE-NOV29.4-O173), of [kind] if given (see
     * [EventEntry.kind]), and writes it to the debug log as well. Returns the event's id, so a record kept elsewhere can
     * name it (the seat decoder's spans). [text] is kept, so a phone shows it in its own language.
     */
    override fun record(level: EventLevel, text: UserText, kind: String?, atMs: Long?): String {
        val message = text.message()
        val recorded = clock()
        val now = atMs ?: recorded
        SystemLogger.log(if (level == EventLevel.ALARM || level == EventLevel.WARNING) "W" else "I", "Event", message)
        val entry = EventEntry(newId(now), now, source, level, message, kind = kind, recordedMs = recorded.takeIf { it != now }, text = text)
        scope.launch { add(listOf(entry)) }
        return entry.id
    }

    /**
     * Adds the event [decide] finds from the kept events, if any (ISSUE-NOV15.4-O98). [decide] runs on the writer thread,
     * after the file has loaded and every earlier change is in, so it sees what the log held when this was called.
     */
    fun recordFrom(decide: (List<EventEntry>) -> PastEvent?) {
        scope.launch {
            val event = runCatching { decide(_events.value) }
                .onFailure { SystemLogger.w("Event", "Past event not decided: ${it.message}") }
                .getOrNull() ?: return@launch
            SystemLogger.log(if (event.level == EventLevel.ALARM || event.level == EventLevel.WARNING) "W" else "I", "Event", event.message)
            val recorded = clock()
            add(listOf(EventEntry(
                newId(event.timestampMs), event.timestampMs, source, event.level, event.message,
                kind = event.kind, recordedMs = recorded.takeIf { it != event.timestampMs }, text = event.text
            )))
        }
    }

    /** Adds the peer's events; an event already kept is skipped, so the peer may send the same ones again. */
    fun merge(received: List<EventEntry>) {
        scope.launch {
            val known = _events.value.mapTo(HashSet()) { it.id }
            add(received.filter { known.add(it.id) })
        }
    }

    fun clear() {
        scope.launch {
            _events.value = emptyList()
            lines.delete()
        }
    }

    private fun add(new: List<EventEntry>) {
        if (new.isEmpty()) return
        // Events come almost always in order: appended without sorting the whole log; pruned with slack (ISSUE-DEC27.16-O352).
        val sortedNew = new.sortedBy { it.timestampMs }
        val isInOrder = sortedNew.first().timestampMs >= (_events.value.lastOrNull()?.timestampMs ?: Long.MIN_VALUE)
        val all = if (isInOrder) _events.value + sortedNew else (_events.value + new).sortedBy { it.timestampMs }
        val kept = retained(all, clock(), pruneAll = false)
        _events.value = kept
        if (kept.size == all.size) lines.append(new.map(::encode)) else lines.rewrite(kept.map(::encode))
    }

    private fun load() {
        val stored = lines.readLines() ?: return
        val read = stored.mapNotNull { line -> runCatching { json.decodeFromString<EventEntry>(line) }.getOrNull() }
        val kept = retained(read.sortedBy { it.timestampMs }, clock())
        _events.value = kept
        if (kept.size != stored.size) lines.rewrite(kept.map(::encode)) // Drops expired events and lines cut short.
    }

    private fun encode(entry: EventEntry): String = json.encodeToString(entry)

    private fun newId(nowMs: Long): String =
        "${source.name.first()}${nowMs.toString(36)}-${Random.nextInt(0, Int.MAX_VALUE).toString(36)}"

    companion object {
        /** Events and graph history are kept 7 days (user decision 2026-11-15). */
        const val RETENTION_MS = 7 * 24 * 3_600_000L

        /** Bounds the file and the list should a phone log far more than expected. */
        const val MAX_EVENTS = 5_000

        /**
         * The seat decoder's span events have their own cap (ISSUE-DEC9.6-O218): at up to about 1000 a day they would
         * otherwise push the other events out before their 7 days.
         */
        const val MAX_SEAT_SPAN_EVENTS = 5_000

        const val FILE_NAME = "event_log.jsonl"

        /** Expired events wait this long, and the caps this many events over, before the file is rewritten without them. */
        const val PRUNE_SLACK_MS = 3_600_000L
        const val PRUNE_SLACK_EVENTS = 500

        /** About 6 KB a message: sent when a Monitor comes online and at each new event while one is. */
        const val PEER_EVENTS_SENT = 50

        private fun isSeatSpan(entry: EventEntry) = entry.kind?.startsWith(SEAT_SPAN_KIND_PREFIX) == true

        private fun isPruneDue(sortedEvents: List<EventEntry>, nowMs: Long): Boolean {
            val oldest = sortedEvents.firstOrNull()?.timestampMs ?: return false
            if (oldest < nowMs - RETENTION_MS - PRUNE_SLACK_MS) return true
            val spans = sortedEvents.count(::isSeatSpan)
            return spans > MAX_SEAT_SPAN_EVENTS + PRUNE_SLACK_EVENTS || sortedEvents.size - spans > MAX_EVENTS + PRUNE_SLACK_EVENTS
        }

        /**
         * The events of the last 7 days, the newest [MAX_EVENTS] others and newest [MAX_SEAT_SPAN_EVENTS] spans, in order;
         * without [pruneAll] all are kept until the oldest is [PRUNE_SLACK_MS] past that or a cap [PRUNE_SLACK_EVENTS] over.
         */
        fun retained(sortedEvents: List<EventEntry>, nowMs: Long, pruneAll: Boolean = true): List<EventEntry> {
            if (!pruneAll && !isPruneDue(sortedEvents, nowMs)) return sortedEvents
            val recent = sortedEvents.filter { it.timestampMs >= nowMs - RETENTION_MS }
            val spans = recent.count(::isSeatSpan)
            var spansToDrop = spans - MAX_SEAT_SPAN_EVENTS
            var othersToDrop = recent.size - spans - MAX_EVENTS
            if (spansToDrop <= 0 && othersToDrop <= 0) return recent
            return recent.filter { entry ->
                if (isSeatSpan(entry)) spansToDrop-- <= 0 else othersToDrop-- <= 0
            }
        }
    }
}
