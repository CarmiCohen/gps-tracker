package com.jd.core.shared

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Locale
import kotlin.math.abs

/**
 * Teach mode (ISSUE-DEC1.6-O188): the person at the seat taps on the Monitor what they do as they do it; the Sensor
 * snaps each tap to the nearest movement in its own rows and keeps the movement as a taught example, so a missed
 * event can be taught too.
 */
object SeatTeach {
    /** Movements: snapped to the nearest active stretch within [SNAP_MS] of the tap. */
    val MOVEMENTS = listOf(
        MotionLabel.SIT, MotionLabel.STAND_UP, MotionLabel.SHIFT, MotionLabel.KNOCK,
        MotionLabel.OBJECT_ON, MotionLabel.OBJECT_OFF, MotionLabel.SEATED_MOVE, MotionLabel.CHAIR_MOVED
    )

    /** States: the quiet rows up to [QUIET_MS] before the tap. Handling the phone is left out: it moves the phone. */
    val QUIET = listOf(MotionLabel.EMPTY, MotionLabel.STILL_SEATED)

    val LABELS = MOVEMENTS + QUIET

    const val SNAP_MS = 5_000L
    const val QUIET_MS = 10_000L
    /** A quiet label needs at least this much calm before the tap. */
    const val MIN_QUIET_MS = 2_000L
    /** A movement still going on at the newest row is waited for up to this long after the tap. */
    const val MOVE_WAIT_MS = 20_000L
    /** The tap's age when sent is trusted up to this; a request queued longer is placed this far back. */
    const val MAX_DELAY_MS = 60_000L
    /** The rows kept for snapping: the oldest a tap may reach back, plus the context. */
    const val KEEP_MS = MAX_DELAY_MS + SNAP_MS + 10_000L

    /** The open page tells the Sensor this often; sit and vibration alerts stay held [HOLD_MS] after the last word. */
    const val HEARTBEAT_MS = 60_000L
    const val HOLD_MS = 90_000L
    /** After the page closes: the sit check of a last tapped sit comes a few seconds after it. */
    const val CLOSE_TAIL_MS = 15_000L
    /**
     * The longest the alerts stay held without the page closing in between: a page that keeps telling (a Monitor left
     * on it) cannot keep an intruder's sit from alarming for long. Two recording sessions fit.
     */
    const val MAX_HOLD_MS = 30 * 60_000L
    const val HOLD_CAPPED_EVENT =
        "Seat teaching: sit and vibration alerts held for ${MAX_HOLD_MS / 60_000} min, now sent again; close and reopen the teach page to hold them again"

    const val KIND_PREFIX = "SEAT_TEACH:"

    fun kind(label: MotionLabel): String = KIND_PREFIX + label.name

    /** The teach page's button text. */
    fun buttonText(label: MotionLabel): String = when (label) {
        MotionLabel.SIT -> "Sit down"
        MotionLabel.STAND_UP -> "Stand up"
        MotionLabel.SHIFT -> "Shift while seated"
        MotionLabel.KNOCK -> "Knock or bump"
        MotionLabel.OBJECT_ON -> "Bag on the seat"
        MotionLabel.OBJECT_OFF -> "Bag off the seat"
        MotionLabel.SEATED_MOVE -> "Swivel or roll while seated"
        MotionLabel.CHAIR_MOVED -> "Empty chair moved"
        MotionLabel.EMPTY -> "Seat empty now"
        MotionLabel.STILL_SEATED -> "Sitting still now"
        MotionLabel.PHONE_HANDLED -> "Phone handled"
    }
}

/**
 * The open teach page's words to the Sensor (ISSUE-DEC1.6-O188): while [visible] (the Monitor in front, its screen on)
 * `open` every [periodMs]; when it stops being visible, or the page closes (this coroutine is cancelled), `closed`
 * once. A page left open behind another app or a dark screen then holds no alerts.
 */
suspend fun runSeatTeachHeartbeat(visible: Flow<Boolean>, send: (teaching: Boolean) -> Unit, periodMs: Long = SeatTeach.HEARTBEAT_MS) {
    var open = false
    try {
        visible.distinctUntilChanged().collectLatest { shown ->
            if (shown) {
                open = true
                while (true) {
                    send(true)
                    delay(periodMs)
                }
            } else if (open) {
                open = false
                send(false)
            }
        }
    } finally {
        if (open) send(false)
    }
}

/** The label of a teach answer event; null for any other event and for a label this version does not know. */
fun EventEntry.seatTeachLabel(): MotionLabel? {
    val name = kind?.takeIf { it.startsWith(SeatTeach.KIND_PREFIX) }?.removePrefix(SeatTeach.KIND_PREFIX) ?: return null
    return MotionLabel.entries.firstOrNull { it.name == name }
}

/**
 * The Monitor's teach page to its Sensor (ISSUE-DEC1.6-O188): a tapped [label] (its name, so a label a Sensor does not
 * know is skipped, not the message), or none: the page is open ([teaching]) or closed. [tapMs] and [sentMs] are on the
 * Monitor's clock; only their difference is used, so the two phones' clocks need not agree. [command]: retrain or undo
 * ([SeatRetraining]); a Sensor before Dec9.2 skips the field and takes the request as the page's heartbeat.
 */
@Serializable
data class SeatTeachRequest(
    val placementId: Long,
    val label: String? = null,
    val tapMs: Long = 0L,
    val sentMs: Long = 0L,
    val teaching: Boolean = true,
    val command: String? = null
) {
    fun motionLabel(): MotionLabel? = label?.let { name -> SeatTeach.LABELS.firstOrNull { it.name == name } }

    companion object {
        fun tap(placementId: Long, label: MotionLabel, tapMs: Long, sentMs: Long) =
            SeatTeachRequest(placementId, label.name, tapMs, sentMs)

        fun command(placementId: Long, command: String) = SeatTeachRequest(placementId, command = command)
    }
}

/** A retrain or undo answer event ([SeatRetraining.KIND]). */
fun EventEntry.isSeatRetrainAnswer(): Boolean = kind == SeatRetraining.KIND

/**
 * A settled tap: [startMs] to [endMs] is the snapped movement (a quiet label: the calm before the tap), [found] false
 * when none was near (then both are the tap's time); [decoderLabel] the live decoder's span over it, if any; [rows] the
 * stretch with the context on each side (around the tap when not found). Times on the sensor clock.
 */
data class TaughtExample(
    val placementId: Long,
    val label: MotionLabel,
    val tapMs: Long,
    val startMs: Long,
    val endMs: Long,
    val found: Boolean,
    val decoderLabel: MotionLabel?,
    val rows: List<FeatureSample>
) {
    /** The seat's state the label implies after it, null when it implies none (a knock, a bag, other). */
    val occupiedAfter: Boolean? get() = SeatOccupancy.before(label)?.let { SeatOccupancy.after(label, it) }
}

/**
 * The Sensor's side of teach mode (ISSUE-DEC1.6-O188): keeps the last [keepMs] of rows and the decoder's recent spans,
 * settles each tap once the rows after it are in, and holds sit and vibration alerts while a teach page is open.
 * Times on the rows' clock (elapsed realtime). Thread-safe: requests come from the network, rows from the sensor thread.
 * Movements are judged against [calm], the live decoder's tracked calm (ISSUE-DEC9.7-O227); null (no model): the
 * kept rows' own.
 */
class SeatTeacher(
    val keepMs: Long = SeatTeach.KEEP_MS,
    val periodMs: Long = MotionRowFeatures.PERIOD_MS,
    val contextMs: Long = MotionRowFeatures.SETTLE_ROWS * periodMs,
    private val calm: () -> SeatCalm? = { null }
) {
    private class Tap(val placementId: Long, val label: MotionLabel, val atMs: Long)
    private class Span(val label: MotionLabel, val startMs: Long, val endMs: Long)

    private val rows = ArrayDeque<FeatureSample>()
    private val taps = ArrayList<Tap>()
    private val spans = ArrayDeque<Span>()
    /** Found examples settled within [keepMs]: a repeated tap on the same movement is not a second example. */
    private val recent = ArrayDeque<TaughtExample>()
    private var holdUntilMs = Long.MIN_VALUE
    /** When the present hold began: a closed page or a lapsed hold starts a new one at the next `open`. */
    private var holdStartMs = Long.MIN_VALUE
    private var pageClosed = true
    private var capReported = false

    /**
     * A teach page's word at [nowMs]: open holds the alerts [SeatTeach.HOLD_MS], closed only [SeatTeach.CLOSE_TAIL_MS]
     * more; a hold ends anyway [SeatTeach.MAX_HOLD_MS] after it began. Returns the tap's label, null when the request
     * has none this version knows.
     */
    @Synchronized
    fun onRequest(request: SeatTeachRequest, nowMs: Long): MotionLabel? {
        if (request.teaching) {
            if (pageClosed || nowMs >= holdUntilMs) {
                holdStartMs = nowMs
                capReported = false
            }
            pageClosed = false
            holdUntilMs = nowMs + SeatTeach.HOLD_MS
        } else {
            pageClosed = true
            holdUntilMs = minOf(holdUntilMs, nowMs + SeatTeach.CLOSE_TAIL_MS)
        }
        val label = request.motionLabel() ?: return null
        val delay = (request.sentMs - request.tapMs).coerceIn(0L, SeatTeach.MAX_DELAY_MS)
        taps += Tap(request.placementId, label, nowMs - delay)
        return label
    }

    @Synchronized
    fun isHoldingAlerts(nowMs: Long): Boolean = nowMs < holdUntilMs && nowMs < capMs()

    /** True once per hold, at the first call after it reached [SeatTeach.MAX_HOLD_MS] with the page still open: tell the Monitors. */
    @Synchronized
    fun takeHoldCapped(nowMs: Long): Boolean {
        if (capReported || pageClosed || nowMs < capMs()) return false
        capReported = true
        return true
    }

    private fun capMs(): Long = if (holdStartMs == Long.MIN_VALUE) Long.MIN_VALUE else holdStartMs + SeatTeach.MAX_HOLD_MS

    /** Taps not yet settled. */
    @Synchronized
    fun pendingTaps(): Int = taps.size

    /** A span the live decoder reported, so a taught example records what the decoder said. */
    @Synchronized
    fun onSpan(label: MotionLabel, startMs: Long, endMs: Long) {
        spans.addLast(Span(label, startMs, endMs))
    }

    /** Each new row; returns the taps it settles. */
    @Synchronized
    fun onRow(row: FeatureSample): List<TaughtExample> {
        rows.addLast(row)
        while (rows.first().timeMs <= row.timeMs - keepMs) rows.removeFirst()
        while (spans.isNotEmpty() && spans.first().endMs <= row.timeMs - keepMs) spans.removeFirst()
        while (recent.isNotEmpty() && recent.first().endMs <= row.timeMs - keepMs) recent.removeFirst()
        if (taps.isEmpty()) return emptyList()
        val settled = ArrayList<TaughtExample>()
        val iterator = taps.iterator()
        while (iterator.hasNext()) {
            val example = settle(iterator.next(), row.timeMs) ?: continue
            iterator.remove()
            if (example.found && recent.any { it.isSameMovement(example) }) continue
            if (example.found) recent.addLast(example)
            settled += example
        }
        return settled
    }

    /** ISSUE-DEC10.2-O229: the same label on overlapping stretches is one movement tapped twice. */
    private fun TaughtExample.isSameMovement(other: TaughtExample): Boolean =
        placementId == other.placementId && label == other.label && startMs < other.endMs && other.startMs < endMs

    /** The tap's example, or null while the rows after it are still to come. */
    private fun settle(tap: Tap, newestMs: Long): TaughtExample? {
        val isQuiet = tap.label in SeatTeach.QUIET
        if (newestMs < tap.atMs + if (isQuiet) 0L else SeatTeach.SNAP_MS + contextMs) return null
        val window = rows.toList()
        val grid = MotionRowFeatures.grid(window, periodMs)
        val times = rowTimes(grid)
        val active = MotionSegmenter.split(grid, calm = calm()).filter { it.active }.map { seg ->
            val endMs = if (seg.endRow < times.size) times[seg.endRow] else times.last() + periodMs
            Triple(times[seg.startRow], endMs, seg.endRow >= grid.size)
        }
        return if (isQuiet) settleQuiet(tap, window, active) else settleMovement(tap, newestMs, window, active)
    }

    private fun settleMovement(tap: Tap, newestMs: Long, window: List<FeatureSample>, active: List<Triple<Long, Long, Boolean>>): TaughtExample? {
        val near = active
            .filter { (s, e, _) -> e > tap.atMs - SeatTeach.SNAP_MS && s < tap.atMs + SeatTeach.SNAP_MS }
            .minByOrNull { (s, e, _) -> if (tap.atMs in s until e) 0L else minOf(abs(tap.atMs - s), abs(tap.atMs - e)) }
        if (near == null) {
            val rows = window.filter { it.timeMs >= tap.atMs - SeatTeach.SNAP_MS && it.timeMs < tap.atMs + SeatTeach.SNAP_MS }
            return TaughtExample(tap.placementId, tap.label, tap.atMs, tap.atMs, tap.atMs, false, null, rows)
        }
        val (startMs, endMs, stillGoing) = near
        if (stillGoing && newestMs < tap.atMs + SeatTeach.MOVE_WAIT_MS) return null
        val rows = window.filter { it.timeMs >= startMs - contextMs && it.timeMs < endMs + contextMs }
        return TaughtExample(tap.placementId, tap.label, tap.atMs, startMs, endMs, true, decoderLabel(startMs, endMs), rows)
    }

    private fun settleQuiet(tap: Tap, window: List<FeatureSample>, active: List<Triple<Long, Long, Boolean>>): TaughtExample {
        // The calm runs back from the tap to the end of the last movement before it (the tap itself if one goes on).
        val lastMoveEnd = active.filter { it.first < tap.atMs }.maxOfOrNull { minOf(it.second, tap.atMs) } ?: Long.MIN_VALUE
        val startMs = maxOf(tap.atMs - SeatTeach.QUIET_MS, lastMoveEnd, window.firstOrNull()?.timeMs ?: tap.atMs)
        if (tap.atMs - startMs < SeatTeach.MIN_QUIET_MS) {
            return TaughtExample(tap.placementId, tap.label, tap.atMs, tap.atMs, tap.atMs, false, null, emptyList())
        }
        val rows = window.filter { it.timeMs >= startMs && it.timeMs < tap.atMs }
        return TaughtExample(tap.placementId, tap.label, tap.atMs, startMs, tap.atMs, true, decoderLabel(startMs, tap.atMs), rows)
    }

    /** The decoder's span overlapping [startMs, endMs) the most. */
    private fun decoderLabel(startMs: Long, endMs: Long): MotionLabel? = spans
        .map { it to minOf(it.endMs, endMs) - maxOf(it.startMs, startMs) }
        .filter { it.second > 0 }
        .maxByOrNull { it.second }?.first?.label

    /** Each grid row's time: a sample's own, a missing row one period after the row before. */
    private fun rowTimes(grid: List<FeatureSample?>): LongArray {
        val times = LongArray(grid.size)
        grid.forEachIndexed { r, s -> times[r] = s?.timeMs ?: (times[r - 1] + periodMs) }
        return times
    }
}

/** A taught example's answer to the Monitor (ISSUE-DEC1.6-O188), an INFO event. */
object SeatTeachEvent {
    const val PREFIX = "Taught: "

    /** [seatSet]: the decoder's state the tap set, null when unchanged. */
    fun message(example: TaughtExample, seatSet: Boolean?): String {
        val label = SeatSpanEvent.labelText(example.label)
        val body = when {
            example.label in SeatTeach.QUIET && example.found ->
                String.format(Locale.US, "%.1f s quiet before the tap", (example.endMs - example.startMs) / 1000.0)
            example.label in SeatTeach.QUIET -> "not quiet before the tap"
            example.found -> {
                val offsetS = (example.startMs - example.tapMs) / 1000.0
                String.format(
                    Locale.US, "movement %.1f s, starting %.1f s %s the tap",
                    (example.endMs - example.startMs) / 1000.0, abs(offsetS), if (offsetS < 0) "before" else "after"
                )
            }
            else -> "no movement within ${SeatTeach.SNAP_MS / 1000} s of the tap"
        }
        val decoder = when {
            !example.found -> ""
            example.decoderLabel == null -> "; decoder: nothing"
            else -> "; decoder: ${SeatSpanEvent.labelText(example.decoderLabel)}"
        }
        val seat = seatSet?.let { "; seat set ${LiveSpan.seatText(it)}" }.orEmpty()
        return "$PREFIX$label, $body$decoder$seat"
    }
}

/** An example [SeatTeachStore] dropped to make room: its answer event's id, wall time and label (null: unknown here). */
data class PrunedExample(val eventId: String, val wallMs: Long, val label: MotionLabel?)

/**
 * The taught examples (ISSUE-DEC1.6-O188), one JSON line each under their answer event's id, kept apart from the
 * recorded takes for the Sensor's own training; a span judged on the Monitor ([SeatVerdict]) is one too, under its
 * verdict's answer, and its span's id, so a later verdict replaces it. Not expired; within [maxBytes] the oldest go
 * first, pruned with a tenth's slack, and [add] returns them so the caller tells the Monitors (ISSUE-DEC9.6-O220).
 * Calls run on any one thread at a time (synchronized); they read or write the file, so not on the main thread.
 */
class SeatTeachStore(private val file: File, private val maxBytes: Long = MAX_BYTES) {
    @Serializable
    private class Line(
        val id: String, val wallMs: Long, val placementId: Long, val label: String, val tapMs: Long,
        val startMs: Long, val endMs: Long, val found: Boolean, val decoder: String? = null, val rows: String,
        val span: String? = null
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val lines = JsonLinesFile(file, "SeatTeach")

    /**
     * [eventId] the answer event's, [wallMs] the tap's (or the span's) wall time; [spanEventId] the judged span's
     * event, whose earlier example this one replaces. Returns the oldest examples pruned to make room, oldest first.
     */
    @Synchronized
    fun add(eventId: String, wallMs: Long, example: TaughtExample, spanEventId: String? = null): List<PrunedExample> {
        val line = Line(
            eventId, wallMs, example.placementId, example.label.name, example.tapMs, example.startMs, example.endMs,
            example.found, example.decoderLabel?.name, FeatureBuffer.toCsv(example.rows, emptyMap()), spanEventId
        )
        val existing = spanEventId?.let { readLines() }
        if (existing != null && existing.any { it.span == spanEventId }) {
            lines.rewrite((existing.filter { it.span != spanEventId } + line).map(::encode))
        } else {
            lines.append(listOf(encode(line)))
        }
        return if (file.length() > maxBytes + maxBytes / 10) prune() else emptyList()
    }

    /** Deletes the example kept under [eventId]; returns its wall time and example, null when none was kept. */
    @Synchronized
    fun remove(eventId: String): Pair<Long, TaughtExample>? {
        val read = readLines()
        val target = read.lastOrNull { it.id == eventId } ?: return null
        lines.rewrite(read.filter { it.id != eventId }.map(::encode))
        return target.toExample()?.let { target.wallMs to it }
    }

    /** Deletes every kept example (ISSUE-DEC9.6-O221); returns how many there were. */
    @Synchronized
    fun clear(): Int {
        val count = readLines().size
        lines.rewrite(emptyList())
        return count
    }

    /** Every kept example with its event id and wall time, oldest first; a line cut short by a crash is skipped. */
    @Synchronized
    fun all(): List<Triple<String, Long, TaughtExample>> = readLines().mapNotNull { line ->
        line.toExample()?.let { Triple(line.id, line.wallMs, it) }
    }

    private fun Line.toExample(): TaughtExample? {
        val known = MotionLabel.entries.firstOrNull { it.name == label } ?: return null
        val decoderLabel = decoder?.let { d -> MotionLabel.entries.firstOrNull { it.name == d } }
        val samples = runCatching { FeatureCsv.parse(id, rows).samples }.getOrNull() ?: return null
        return TaughtExample(placementId, known, tapMs, startMs, endMs, found, decoderLabel, samples)
    }

    private fun encode(line: Line): String = json.encodeToString(Line.serializer(), line)

    private fun prune(): List<PrunedExample> {
        val read = readLines()
        val kept = ArrayList<String>()
        var bytes = 0L
        for (line in read.asReversed()) {
            val text = encode(line)
            bytes += text.length + 1
            if (bytes > maxBytes) break
            kept += text
        }
        kept.reverse()
        lines.rewrite(kept)
        return read.take(read.size - kept.size).map { line ->
            PrunedExample(line.id, line.wallMs, MotionLabel.entries.firstOrNull { it.name == line.label })
        }
    }

    private fun readLines(): List<Line> = lines.readLines().orEmpty().mapNotNull { text ->
        runCatching { json.decodeFromString(Line.serializer(), text) }.getOrNull()
    }

    companion object {
        const val FILE_NAME = "seat_teach.jsonl"

        /** A taught movement with its context is about 10 s of rows, some 15 KB: a few hundred examples. */
        const val MAX_BYTES = 5L * 1024 * 1024
    }
}
