package com.jd.core.shared

import java.util.Locale

/**
 * Who raises the sit alarm (ISSUE-DEC1.6-O188): the seat decoder while it knows the seat's state (a model loaded, the
 * phone in place), the fixed rules ([MotionSentinel]) otherwise. A fixed sit seen while the decoder is in charge waits
 * here ([onFixedSit]) and the decoder's spans over it decide ([onStep]):
 * - its not yet settled decoding already calls the movement a sit: the alarm at once, both agree;
 * - a settled sit: the alarm; a settled unknown span: the fixed rule's alarm, as the decoder does not know;
 * - a settled other movement (a knock, a shift), or a settled quiet seat over the whole check: no alarm;
 * - nothing decisive within [waitMs] of the check's end, or the decoder no longer in charge: the fixed rule's alarm.
 * A sit the decoder finds on a seat it knew empty alarms with no fixed sit; a stand-up from a seat it knew occupied ends
 * the sitting period. Inside a sitting period no sit alarms again. Times are the sensor clock, which the decoder's rows
 * share. Thread-safe: the motion thread calls [onFixedSit], the decoder's worker [onStep] and [release].
 */
class SeatAlarmJudge(private val waitMs: Long = SEAT_ALARM_WAIT_MS) {

    sealed interface Action {
        /** Send the sit alert, its text after the prefix [detail], and open the sitting period at [atMs]. */
        data class Alarm(val detail: UserTextArg, val atMs: Long) : Action
        /** End the sitting period: the person stood up at [standUpMs]. */
        data class EndPeriod(val standUpMs: Long) : Action
        /** A line for the log; [isEvent]: also a detail event the Monitors see, so by key (ISSUE-DEC23.2-O272). */
        data class Note(val text: UserText, val isEvent: Boolean = false) : Action
    }

    private class Pending(val startMs: Long, val endMs: Long, val detail: UserTextArg) {
        var isAlarmed = false // Sent early; kept until settled, so its settled span does not alarm a second time.
    }

    private val pending = ArrayList<Pending>()

    /** Fixed sits waiting for the decoder; for the tests and the log. */
    val waiting: Int @Synchronized get() = pending.size

    /** A fixed sit check from [startMs] to [endMs], with the fixed rule's [detail], held for the decoder. */
    @Synchronized
    fun onFixedSit(startMs: Long, endMs: Long, detail: UserTextArg): List<Action> {
        pending += Pending(startMs, endMs, detail)
        return listOf(Action.Note(userText(UserTextKey.SEAT_SIT_WAITS, detail)))
    }

    /**
     * One decoder step at [nowMs]: its newly [settled] spans in time order, its [provisional] ones, whether it is
     * [inCharge] after the step (not paused, the seat's state known), and whether a sitting period [isSeated].
     */
    @Synchronized
    fun onStep(settled: List<LiveSpan>, provisional: List<ProvisionalSpan>, nowMs: Long, inCharge: Boolean, isSeated: Boolean): List<Action> {
        val out = ArrayList<Action>()
        var seated = isSeated
        fun alarm(detail: UserText, atMs: Long) {
            if (seated) {
                out += Action.Note(userText(UserTextKey.SEAT_SIT_IN_PERIOD, detail))
            } else {
                out += Action.Alarm(UserTextArg.of(detail), atMs)
                seated = true
            }
        }
        for (span in settled) {
            val over = pending.filter { span.startMs < it.endMs && span.endMs > it.startMs }
            over.forEach { p -> if (decide(p, span, ::alarm, out)) pending.remove(p) }
            when (span.label) {
                MotionLabel.SIT -> if (over.isEmpty()) {
                    val what = userText(
                        UserTextKey.SEAT_DECODER_SIT, String.format(Locale.US, "%.1f", (span.endMs - span.startMs) / 1000.0),
                        String.format(Locale.US, "%+.1f", span.meanLogRatio)
                    )
                    if (span.carriedBefore == false) alarm(what, span.endMs)
                    else out += Action.Note(userText(UserTextKey.SEAT_DECODER_STATE_UNKNOWN, what))
                }
                MotionLabel.STAND_UP -> if (seated && span.carriedBefore == true) {
                    out += Action.EndPeriod(span.startMs)
                    seated = false
                }
                else -> Unit
            }
        }
        val iterator = pending.iterator()
        while (iterator.hasNext()) {
            val p = iterator.next()
            when {
                !inCharge -> {
                    if (!p.isAlarmed) alarm(userText(UserTextKey.SEAT_DECODER_STOPPED, p.detail), p.endMs)
                    iterator.remove()
                }
                p.isAlarmed -> if (nowMs - p.endMs >= waitMs) iterator.remove()
                provisional.any { it.label == MotionLabel.SIT && it.startMs < p.endMs && it.endMs > p.startMs } -> {
                    alarm(userText(UserTextKey.SEAT_DECODER_AGREES, p.detail), p.endMs)
                    p.isAlarmed = true
                }
                nowMs - p.endMs >= waitMs -> {
                    alarm(userText(UserTextKey.SEAT_DECODER_LATE, p.detail, waitMs / 1000), p.endMs)
                    iterator.remove()
                }
            }
        }
        return out
    }

    /** The decoder stopped (its model unloaded): every fixed sit still waiting alarms as the fixed rule saw it. */
    @Synchronized
    fun release(): List<Action> {
        val out = pending.filter { !it.isAlarmed }.map { Action.Alarm(UserTextArg.of(userText(UserTextKey.SEAT_DECODER_STOPPED, it.detail)), it.endMs) }
        pending.clear()
        return out
    }

    /** Applies a settled [span] over [p]; true when [p] is decided. */
    private fun decide(p: Pending, span: LiveSpan, alarm: (UserText, Long) -> Unit, out: MutableList<Action>): Boolean {
        val label = span.label
        return when {
            label == MotionLabel.SIT -> {
                if (!p.isAlarmed) alarm(userText(UserTextKey.SEAT_DECODER_FOUND_SIT, p.detail), p.endMs)
                true
            }
            label == null -> {
                if (!p.isAlarmed) alarm(userText(UserTextKey.SEAT_DECODER_UNKNOWN_MOVEMENT, p.detail), p.endMs)
                true
            }
            label in SequenceTrainer.QUIET_LABELS -> {
                // Quiet up to the check's end, and no movement settled over it before: the decoder saw no sit.
                if (span.endMs < p.endMs) return false
                out += dropped(p, label)
                true
            }
            else -> {
                out += dropped(p, label)
                true
            }
        }
    }

    private fun dropped(p: Pending, label: MotionLabel): Action.Note {
        val what = UserTextArg.of(SeatSpanEvent.labelKey(label))
        return if (p.isAlarmed) Action.Note(userText(UserTextKey.SEAT_SENT_EARLY, what, p.detail), isEvent = true)
        else Action.Note(userText(UserTextKey.SEAT_NOT_ALARMED, what, p.detail), isEvent = true)
    }
}

/**
 * How long after a fixed sit check's end the decoder may take to decide it: its settling lag (5 s), a step, and room
 * for a movement span it holds open longer; then the fixed rule's alarm goes (ISSUE-DEC1.6-O188).
 */
const val SEAT_ALARM_WAIT_MS = 15_000L
