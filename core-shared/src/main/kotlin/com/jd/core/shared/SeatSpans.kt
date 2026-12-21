package com.jd.core.shared

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Locale

/**
 * The [EventEntry.kind] of a seat decoder's span (ISSUE-DEC1.6-O188): this prefix and the label's name, so a Monitor
 * reads the label without parsing the wording.
 */
const val SEAT_SPAN_KIND_PREFIX = "SEAT_SPAN:"

fun seatSpanKind(label: MotionLabel): String = SEAT_SPAN_KIND_PREFIX + label.name

/** The label of a seat decoder's span event; null for any other event, and for a label this version does not know. */
fun EventEntry.seatSpanLabel(): MotionLabel? {
    val name = kind?.takeIf { it.startsWith(SEAT_SPAN_KIND_PREFIX) }?.removePrefix(SEAT_SPAN_KIND_PREFIX) ?: return null
    return MotionLabel.entries.firstOrNull { it.name == name }
}

/**
 * A settled live span as a Sensor event (ISSUE-DEC1.6-O188). The event's id names the span, so a later correction from
 * the Monitor finds its rows in the [SeatSpanStore].
 */
object SeatSpanEvent {
    /** What the seat holds changes: in the Monitor's main list; the other labels are details, listed under All. */
    private val MAIN = setOf(MotionLabel.SIT, MotionLabel.STAND_UP, MotionLabel.OBJECT_ON, MotionLabel.OBJECT_OFF)

    fun level(label: MotionLabel): EventLevel = if (label in MAIN) EventLevel.INFO else EventLevel.DETAIL

    /** A labelled span's text by key (ISSUE-NOV25.22-O152); [LiveSpan.label] must not be null. */
    fun text(span: LiveSpan): UserText {
        val label = requireNotNull(span.label) { "an unknown span is not an event" }
        return userText(
            UserTextKey.SEAT_SPAN, labelKey(label), String.format(Locale.US, "%.1f", (span.endMs - span.startMs) / 1000.0),
            String.format(Locale.US, "%+.1f", span.meanLogRatio), seatKey(span.occupiedAfter)
        )
    }

    fun labelText(label: MotionLabel): String = label.name.lowercase(Locale.US).replace('_', ' ')

    /** The label as a text by key; its English is [labelText]. */
    fun labelKey(label: MotionLabel): UserTextKey = when (label) {
        MotionLabel.SIT -> UserTextKey.LABEL_SIT
        MotionLabel.STAND_UP -> UserTextKey.LABEL_STAND_UP
        MotionLabel.SHIFT -> UserTextKey.LABEL_SHIFT
        MotionLabel.STILL_SEATED -> UserTextKey.LABEL_STILL_SEATED
        MotionLabel.EMPTY -> UserTextKey.LABEL_EMPTY
        MotionLabel.KNOCK -> UserTextKey.LABEL_KNOCK
        MotionLabel.PHONE_HANDLED -> UserTextKey.LABEL_PHONE_HANDLED
        MotionLabel.OBJECT_ON -> UserTextKey.LABEL_OBJECT_ON
        MotionLabel.OBJECT_OFF -> UserTextKey.LABEL_OBJECT_OFF
        MotionLabel.SEATED_MOVE -> UserTextKey.LABEL_SEATED_MOVE
        MotionLabel.CHAIR_MOVED -> UserTextKey.LABEL_CHAIR_MOVED
    }

    /** The seat's state as a text by key; its English is [LiveSpan.seatText]. */
    fun seatKey(occupied: Boolean?): UserTextKey = when (occupied) {
        true -> UserTextKey.SEAT_STATE_OCCUPIED
        false -> UserTextKey.SEAT_STATE_EMPTY
        null -> UserTextKey.SEAT_STATE_UNKNOWN
    }

    /** `; seat set <state>` after a taught or judged example that set the decoder's state, empty otherwise. */
    fun seatSetSuffix(seatSet: Boolean?): UserTextArg =
        seatSet?.let { UserTextArg.of(userText(UserTextKey.SUFFIX_SEAT_SET, seatKey(it))) } ?: UserTextArg.of("")
}

/**
 * A reported span kept with its rows under its event's id (ISSUE-DEC1.6-O188). [startMs], [endMs] and the rows' times
 * are on the sensor clock, [wallStartMs] is the event's time; [decoderRun] the decoder's run that reported it
 * ([LiveSeatDecoder.run]; 0 in older lines: no run's).
 */
data class StoredSeatSpan(
    val eventId: String,
    val wallStartMs: Long,
    val label: MotionLabel,
    val startMs: Long,
    val endMs: Long,
    val meanLogRatio: Double,
    val occupiedAfter: Boolean?,
    val rows: List<FeatureSample>,
    val decoderRun: Long = 0L
)

/**
 * The seat decoder's reported spans with their rows (ISSUE-DEC1.6-O188), one JSON line each, so a span the Monitor
 * corrects later can become a training example. Kept as long as the events ([EventLog.RETENTION_MS]) and within
 * [maxBytes]; pruned with some slack (a day, a tenth), so the file is not rewritten at every span. A quiet span keeps
 * only its last [SeatTeach.QUIET_MS] with the context ([quietKept]), so a busy seat's week fits (ISSUE-DEC9.6-O217).
 * Calls run on any one thread at a time (synchronized); they read or write the file, so not on the main thread.
 */
class SeatSpanStore(
    private val file: File,
    private val clock: () -> Long = System::currentTimeMillis,
    private val maxBytes: Long = MAX_BYTES
) {
    @Serializable
    private class Line(
        val id: String, val wallStartMs: Long, val label: String, val startMs: Long, val endMs: Long,
        val score: Double, val occupiedAfter: Boolean? = null, val rows: String, val run: Long = 0L
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val lines = JsonLinesFile(file, "SeatSpans")
    private var oldestWallMs: Long? = null
    private var loaded = false

    @Synchronized
    fun add(span: StoredSeatSpan) {
        if (!loaded) {
            // A line cut short by a crash is dropped first, or the next span would be appended onto it.
            val stored = lines.readLines().orEmpty()
            val read = readLines()
            if (read.size != stored.size) lines.rewrite(read.map { json.encodeToString(Line.serializer(), it) })
            oldestWallMs = read.minOfOrNull { it.wallStartMs }
            loaded = true
        }
        lines.append(listOf(json.encodeToString(Line.serializer(), quietKept(span).toLine())))
        oldestWallMs = minOf(oldestWallMs ?: span.wallStartMs, span.wallStartMs)
        val nowMs = clock()
        val expired = oldestWallMs!! < nowMs - EventLog.RETENTION_MS - PRUNE_SLACK_MS
        if (expired || file.length() > maxBytes + maxBytes / 10) prune(nowMs)
    }

    /** The span reported as the event [eventId], null when not kept (expired, pruned, or not a span). */
    @Synchronized
    fun find(eventId: String): StoredSeatSpan? = readLines().lastOrNull { it.id == eventId }?.toSpan()

    /** Every kept span, oldest first. */
    @Synchronized
    fun all(): List<StoredSeatSpan> = readLines().mapNotNull { it.toSpan() }

    /** Drops the expired spans, then the oldest ones until the rest fit in [maxBytes]. */
    private fun prune(nowMs: Long) {
        val kept = ArrayList<String>()
        var bytes = 0L
        val fresh = readLines().filter { it.wallStartMs >= nowMs - EventLog.RETENTION_MS }
        for (line in fresh.asReversed()) {
            val text = json.encodeToString(Line.serializer(), line)
            bytes += text.length + 1
            if (bytes > maxBytes) break
            kept += text
        }
        kept.reverse()
        lines.rewrite(kept)
        oldestWallMs = fresh.takeLast(kept.size).minOfOrNull { it.wallStartMs }
    }

    /** A line cut short by a crash, or not a span, is skipped. */
    private fun readLines(): List<Line> = lines.readLines().orEmpty().mapNotNull { text ->
        runCatching { json.decodeFromString(Line.serializer(), text) }.getOrNull()
    }

    private fun StoredSeatSpan.toLine() = Line(
        eventId, wallStartMs, label.name, startMs, endMs, meanLogRatio, occupiedAfter, FeatureBuffer.toCsv(rows, emptyMap()), decoderRun
    )

    private fun Line.toSpan(): StoredSeatSpan? {
        val known = MotionLabel.entries.firstOrNull { it.name == label } ?: return null
        val samples = runCatching { FeatureCsv.parse(id, rows).samples }.getOrNull() ?: return null
        return StoredSeatSpan(id, wallStartMs, known, startMs, endMs, score, occupiedAfter, samples, run)
    }

    companion object {
        const val FILE_NAME = "seat_spans.jsonl"

        /**
         * A quiet span longer than [SeatTeach.QUIET_MS] cut to its last stretch of that length, with the rows of up to
         * [contextMs] before it (ISSUE-DEC9.6-O217): as much calm as a taught quiet example takes. A contiguous stretch,
         * not thinned rows, so the features between consecutive rows stay right; a movement span is kept whole.
         */
        fun quietKept(span: StoredSeatSpan, contextMs: Long = MotionRowFeatures.SETTLE_ROWS * MotionRowFeatures.PERIOD_MS): StoredSeatSpan {
            if (span.label !in SequenceTrainer.QUIET_LABELS || span.endMs - span.startMs <= SeatTeach.QUIET_MS) return span
            val startMs = span.endMs - SeatTeach.QUIET_MS
            return span.copy(startMs = startMs, rows = span.rows.filter { it.timeMs >= startMs - contextMs })
        }

        /** About a week of a busy seat's spans: each at most about 16 s of rows once a quiet one is cut ([quietKept]). */
        const val MAX_BYTES = 20L * 1024 * 1024
        const val PRUNE_SLACK_MS = 24 * 3_600_000L
    }
}
