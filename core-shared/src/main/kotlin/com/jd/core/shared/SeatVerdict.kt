package com.jd.core.shared

import kotlinx.serialization.Serializable
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A Monitor's verdict on a seat event (ISSUE-DEC1.6-O188): the right [label] of the span reported as [eventId] (its
 * own label confirms it), or with [remove] the example kept under the answer event [eventId] is deleted (a wrong tap or
 * verdict). The label goes by name, so one a Sensor does not know is answered as not used, not misread.
 */
@Serializable
data class SeatVerdictRequest(val eventId: String, val label: String? = null, val remove: Boolean = false) {
    fun motionLabel(): MotionLabel? = label?.let { name -> MotionLabel.entries.firstOrNull { it.name == name } }

    companion object {
        fun judge(spanEventId: String, label: MotionLabel) = SeatVerdictRequest(spanEventId, label.name)

        fun remove(exampleEventId: String) = SeatVerdictRequest(exampleEventId, remove = true)
    }
}

/**
 * Correcting or confirming a span event (ISSUE-DEC1.6-O188): the span's kept rows become an example of the right label
 * for the next retrain, beside the taught ones. The answers are events whose kind names what they answer, so the
 * Monitor shows each event's verdict and whether its example is still kept.
 */
object SeatVerdict {
    /** `SEAT_VERDICT:<label or ->:<span's event id>`. */
    const val KIND_PREFIX = "SEAT_VERDICT:"
    /** `SEAT_REMOVED:<example's event id>`. */
    const val REMOVED_PREFIX = "SEAT_REMOVED:"
    /** The answer to clearing every example ([SeatRetraining.CLEAR], ISSUE-DEC9.6-O221). */
    const val CLEARED_KIND = "SEAT_CLEARED"
    private const val NOT_USED = "-"

    /** A verdict comes from the Events list, which knows no placement; one model per phone, so none is needed. */
    const val NO_PLACEMENT = 0L

    const val NOT_KEPT = "Verdict not used: the Sensor no longer keeps that span's rows"
    const val NOTHING_REMOVED = "Nothing removed: no example kept under that event"

    /** The labels whose span changes the seat: a later one makes an earlier correction too old to set the live state. */
    private val SEAT_CHANGES = setOf(MotionLabel.SIT, MotionLabel.STAND_UP)

    /** [label] null: the verdict was not used. */
    fun kind(label: MotionLabel?, spanEventId: String): String = KIND_PREFIX + (label?.name ?: NOT_USED) + ":" + spanEventId

    fun removedKind(exampleEventId: String): String = REMOVED_PREFIX + exampleEventId

    /** The span as an example of [right]: its movement, and the context rows on each side as a tap's. */
    fun example(span: StoredSeatSpan, right: MotionLabel): TaughtExample =
        TaughtExample(NO_PLACEMENT, right, span.startMs, span.startMs, span.endMs, true, span.label, span.rows)

    /**
     * The seat's state after [span] had the decoder said [right]: the state [right] implies, else the state before the
     * span (a sit corrected to a knock leaves the seat empty); null when not known.
     */
    fun stateAfter(span: StoredSeatSpan, right: MotionLabel): Boolean? {
        val before = SeatOccupancy.before(span.label) ?: span.occupiedAfter
        return SeatOccupancy.before(right)?.let { SeatOccupancy.after(right, it) } ?: before
    }

    /**
     * Whether nothing told the seat's state after [span]: no later sit or stand-up span, and no later taught example
     * whose label implies a state (wall times). Only then may a correction set the live state.
     */
    fun isNewestSeatChange(span: StoredSeatSpan, spans: List<StoredSeatSpan>, taught: List<Pair<Long, TaughtExample>>): Boolean =
        spans.none { it.eventId != span.eventId && it.wallStartMs > span.wallStartMs && it.label in SEAT_CHANGES } &&
            taught.none { (wallMs, example) -> wallMs > span.wallStartMs && example.occupiedAfter != null }

    /** [seatSet]: the live state the correction set, null when unchanged. */
    fun message(span: StoredSeatSpan, right: MotionLabel, seatSet: Boolean?, timeText: String): String {
        val was = SeatSpanEvent.labelText(span.label)
        val what = if (right == span.label) "Confirmed: $was at $timeText" else "Corrected: $was at $timeText to ${SeatSpanEvent.labelText(right)}"
        val seat = seatSet?.let { "; seat set ${LiveSpan.seatText(it)}" }.orEmpty()
        return "$what; an example for the next retrain$seat"
    }

    fun clearedMessage(count: Int): String = "Examples cleared: $count deleted; the next retrain uses the recorded takes only"

    fun removedMessage(label: MotionLabel, timeText: String): String =
        "Example removed: ${SeatSpanEvent.labelText(label)} at $timeText; the next retrain leaves it out"

    /** The answer to an example the full store dropped (ISSUE-DEC9.6-O220), a removal's kind, so the Monitor no longer shows it kept. */
    fun prunedMessage(label: MotionLabel?, timeText: String): String =
        "Example dropped: ${label?.let(SeatSpanEvent::labelText) ?: "an example"} at $timeText; the oldest go when the store is full"

    /** Records a removal answer for each of [pruned]. */
    fun reportPruned(pruned: List<PrunedExample>, record: (message: String, kind: String) -> Unit, clockText: (Long) -> String = ::clockText) =
        pruned.forEach { record(prunedMessage(it.label, clockText(it.wallMs)), removedKind(it.eventId)) }

    /** A wall time as the answers show it, on the phone's own clock and zone. */
    fun clockText(wallMs: Long): String = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(wallMs))
}

/** A verdict's answer: the span it judged and the label given, null when the Sensor could not use the verdict. */
data class SeatVerdictAnswer(val spanEventId: String, val label: MotionLabel?)

fun EventEntry.seatVerdictAnswer(): SeatVerdictAnswer? {
    val rest = kind?.takeIf { it.startsWith(SeatVerdict.KIND_PREFIX) }?.removePrefix(SeatVerdict.KIND_PREFIX) ?: return null
    val colon = rest.indexOf(':')
    if (colon <= 0 || colon == rest.lastIndex) return null
    val name = rest.substring(0, colon)
    return SeatVerdictAnswer(rest.substring(colon + 1), MotionLabel.entries.firstOrNull { it.name == name })
}

/** The example's event id a removal answer names; null for any other event. */
fun EventEntry.removedSeatExampleId(): String? =
    kind?.takeIf { it.startsWith(SeatVerdict.REMOVED_PREFIX) }?.removePrefix(SeatVerdict.REMOVED_PREFIX)?.takeIf { it.isNotEmpty() }

/** The answer to clearing every example. */
fun EventEntry.isSeatExamplesCleared(): Boolean = kind == SeatVerdict.CLEARED_KIND

/** An answer under whose id the Sensor keeps an example: a taught tap, or a verdict it used. */
fun EventEntry.isSeatExample(): Boolean = seatTeachLabel() != null || seatVerdictAnswer()?.label != null

/**
 * What the Monitor knows of its verdicts and removals (ISSUE-DEC1.6-O188), read from the Sensor's answers among
 * [events], so it holds after a restart and on every Monitor of the room.
 */
class SeatFeedback(events: List<EventEntry>) {
    private val newest = HashMap<String, EventEntry>()
    private val newestUsed = HashMap<String, EventEntry>()
    private val removed = HashSet<String>()
    /** The newest clearing of every example; the answers dated before it no longer keep one. */
    private var clearedAtMs = Long.MIN_VALUE

    init {
        events.sortedBy { it.timestampMs }.forEach { event ->
            event.seatVerdictAnswer()?.let { answer ->
                newest[answer.spanEventId] = event
                if (answer.label != null) newestUsed[answer.spanEventId] = event
            }
            event.removedSeatExampleId()?.let { removed += it }
            if (event.isSeatExamplesCleared()) clearedAtMs = event.timestampMs
        }
    }

    /** The Sensor's newest answer to a verdict on the span [spanEventId], null when none came. */
    fun verdictOn(spanEventId: String): EventEntry? = newest[spanEventId]

    /** Whether the example kept under [answer] is still used: not removed, and not replaced by a later verdict on its span. */
    fun isKept(answer: EventEntry): Boolean {
        if (!answer.isSeatExample() || answer.id in removed || isCleared(answer)) return false
        val verdict = answer.seatVerdictAnswer() ?: return true
        return newestUsed[verdict.spanEventId]?.id == answer.id
    }

    /** Whether a removal of the example under [answerId] was answered. */
    fun isRemoved(answerId: String): Boolean = answerId in removed

    /**
     * Whether [answer]'s example went with a clearing of every example: dated before it (a tap's answer is dated at the
     * tap, so one tapped seconds before the clearing and kept after it shows as cleared).
     */
    fun isCleared(answer: EventEntry): Boolean = answer.isSeatExample() && answer.timestampMs < clearedAtMs
}

/**
 * The Sensor's side of a verdict (ISSUE-DEC1.6-O188): a verdict on a kept span stores it as an example of the right
 * label (a later verdict on the same span replaces it), and when the correction is the newest word on the seat the live
 * decoder takes the state it implies; a removal deletes the example. [record] records the answer event (text, kind) and
 * returns its id. Calls read and write files, so not on the main thread.
 */
class SeatVerdictHandler(
    private val spans: SeatSpanStore,
    private val examples: SeatTeachStore,
    private val record: (message: String, kind: String) -> String,
    private val clockText: (Long) -> String = SeatVerdict::clockText
) {
    /** [decoder]: the live one, null without a model. Returns the answer's text. */
    @Synchronized
    fun handle(request: SeatVerdictRequest, decoder: LiveSeatDecoder?): String {
        if (request.remove) {
            val message = examples.remove(request.eventId)
                ?.let { (wallMs, example) -> SeatVerdict.removedMessage(example.label, clockText(wallMs)) }
                ?: SeatVerdict.NOTHING_REMOVED
            record(message, SeatVerdict.removedKind(request.eventId))
            return message
        }
        val right = request.motionLabel()
        val span = right?.let { spans.find(request.eventId) }
        if (right == null || span == null) {
            val message = if (right == null) "Verdict not used: this Sensor does not know the label ${request.label}" else SeatVerdict.NOT_KEPT
            record(message, SeatVerdict.kind(null, request.eventId))
            return message
        }
        val target = SeatVerdict.stateAfter(span, right)
        val seatSet = if (decoder != null && target != null &&
            SeatVerdict.isNewestSeatChange(span, spans.all(), examples.all().map { (_, wallMs, example) -> wallMs to example })
        ) decoder.correct(target, span.decoderRun, span.endMs) else null
        val message = SeatVerdict.message(span, right, seatSet, clockText(span.wallStartMs))
        val id = record(message, SeatVerdict.kind(right, span.eventId))
        val pruned = examples.add(id, span.wallStartMs, SeatVerdict.example(span, right), spanEventId = span.eventId)
        SeatVerdict.reportPruned(pruned, { text, kind -> record(text, kind) }, clockText)
        return message
    }
}
