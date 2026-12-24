package com.jd.core.shared

/**
 * The time the Graphs show (ISSUE-DEC24.2-O292): [spanMs] long, ending now while [endMs] is null (live), otherwise at
 * [endMs]. A period chip sets a preset span, a pinch any span from [MIN_ZOOM_SPAN_MS] to [MAX_SPAN_MS], a drag moves it
 * in time, never past now nor before the kept history. Up to [SHORT_SPAN_MS] it is short: noise and light a point a
 * second, the minute-only panels left out, as in the 1 min and 6 min periods. A pinch never makes a window short
 * ([isPinchedMinutes]): the panels would vanish under the fingers and the place in the list be lost (ISSUE-DEC24.13-O307).
 */
data class GraphWindow(val spanMs: Long = ViewPeriod.DAY.durationMs, val endMs: Long? = null, val isPinchedMinutes: Boolean = false) {
    val isLive: Boolean get() = endMs == null

    val isShort: Boolean get() = spanMs <= SHORT_SPAN_MS && !isPinchedMinutes

    /** A preset's span from its chip, not a pinch that stopped on the same length. */
    fun isPeriod(period: ViewPeriod): Boolean = period.durationMs == spanMs && !isPinchedMinutes

    /** Its end at [nowMs]: now while live, never past now. */
    fun endAt(nowMs: Long): Long = minOf(nowMs, endMs ?: nowMs)

    /** The preset [period]: live stays live, otherwise around the same middle. */
    fun withPeriod(period: ViewPeriod, nowMs: Long): GraphWindow {
        if (isLive) return GraphWindow(period.durationMs)
        val middleMs = endAt(nowMs) - spanMs / 2
        return placed(period.durationMs, middleMs + period.durationMs / 2, nowMs)
    }

    /** Moved by [fraction] of its width: a drag to the right (a positive fraction) goes back in time. */
    fun panned(fraction: Float, nowMs: Long): GraphWindow =
        placed(spanMs, endAt(nowMs) - (spanMs * fraction.toDouble()).toLong(), nowMs, isPinchedMinutes)

    /**
     * Its span times [factor], the time at [atFraction] of its width staying where it is on the screen; never below
     * [MIN_ZOOM_SPAN_MS] (a shorter period's chip may only widen), and a long window stays long.
     */
    fun zoomed(factor: Float, atFraction: Float, nowMs: Long): GraphWindow {
        val span = (spanMs * factor.toDouble()).toLong().coerceIn(minOf(MIN_ZOOM_SPAN_MS, spanMs), MAX_SPAN_MS)
        val share = atFraction.coerceIn(0f, 1f).toDouble()
        val anchorMs = endAt(nowMs) - spanMs + (spanMs * share).toLong()
        val pinchedMinutes = span <= SHORT_SPAN_MS && !isShort
        return placed(span, anchorMs - (span * share).toLong() + span, nowMs, pinchedMinutes)
    }

    companion object {
        const val MIN_SPAN_MS = 60_000L

        /** A pinch's shortest span: the 6 min period's. */
        const val MIN_ZOOM_SPAN_MS = 6 * 60_000L

        /** The history kept: the events' and graph samples' 7 days. */
        const val MAX_SPAN_MS = EventLog.RETENTION_MS

        /** The longest span drawn from the per-second samples, which are kept this long. */
        const val SHORT_SPAN_MS = SecondHistory.RETENTION_MS

        /** [period] around [timeMs], an event's time (ISSUE-NOV15.6-O100 part 4). */
        fun around(period: ViewPeriod, timeMs: Long, nowMs: Long): GraphWindow =
            placed(period.durationMs, timeMs + period.durationMs / 2, nowMs)

        /** [spanMs] ending at [endMs]; live when that is now or later, and not starting before the kept history. */
        fun placed(spanMs: Long, endMs: Long, nowMs: Long, isPinchedMinutes: Boolean = false): GraphWindow {
            val span = spanMs.coerceIn(MIN_SPAN_MS, MAX_SPAN_MS)
            val end = maxOf(endMs, nowMs - MAX_SPAN_MS + span)
            return GraphWindow(span, end.takeIf { it < nowMs }, isPinchedMinutes && span <= SHORT_SPAN_MS)
        }
    }
}

/** A window's length for the Graphs' label: `3 h 30 min`, `2 d 4 h`, `45 s`, without the parts that are 0. */
fun graphSpanText(spanMs: Long): String {
    val s = spanMs.coerceAtLeast(0L) / 1000L
    val parts = listOf(s / 86_400 to "d", (s % 86_400) / 3600 to "h", (s % 3600) / 60 to "min", s % 60 to "s")
    // The two largest parts are enough: seconds beside hours are noise.
    val first = parts.indexOfFirst { it.first > 0 }
    if (first < 0) return "0 s"
    return parts.drop(first).take(2).filter { it.first > 0 }.joinToString(" ") { "${it.first} ${it.second}" }
}
