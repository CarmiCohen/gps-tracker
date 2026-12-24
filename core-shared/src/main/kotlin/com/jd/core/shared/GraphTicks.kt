package com.jd.core.shared

import java.util.TimeZone

/** A tick on the Graphs' time axis: its place in the period (0 = start, 1 = end) and its time. */
data class GraphTick(val fraction: Float, val timeMs: Long)

/** The round tick steps, shortest first. */
private val TICK_STEPS_MS = listOf(
    10_000L, 15_000L, 30_000L,
    60_000L, 2 * 60_000L, 5 * 60_000L, 10 * 60_000L, 15 * 60_000L, 30 * 60_000L,
    3_600_000L, 2 * 3_600_000L, 3 * 3_600_000L, 4 * 3_600_000L, 6 * 3_600_000L, 12 * 3_600_000L,
    24 * 3_600_000L
)

/** At most this many segments on the axis (ISSUE-NOV25.17-O143: about six). */
private const val MAX_TICK_SEGMENTS = 7

/**
 * The shortest round step giving at most [MAX_TICK_SEGMENTS] segments over [spanMs], so any span a pinch gives
 * (ISSUE-DEC24.2-O292) gets round clock times; the presets keep theirs: 1 min every 10 s, 6 min every minute, 1 h every
 * 10 min, 6 h every hour, 24 h every 4 h and 7 d every midnight.
 */
fun graphTickStepMs(spanMs: Long): Long = TICK_STEPS_MS.firstOrNull { spanMs <= it * MAX_TICK_SEGMENTS } ?: TICK_STEPS_MS.last()

/**
 * The time axis ticks of the Graphs from [startMs] to [endMs] (ISSUE-NOV25.17-O143), on whole local times so the
 * labels read as round clock times. [offsetMs] gives the phone's UTC offset at a time (daylight saving included).
 */
fun graphTicks(
    startMs: Long,
    endMs: Long,
    offsetMs: (Long) -> Int = { TimeZone.getDefault().getOffset(it) }
): List<GraphTick> {
    if (endMs <= startMs) return emptyList()
    val step = graphTickStepMs(endMs - startMs)
    val ticks = mutableListOf<GraphTick>()
    // Local wall-clock time of the start, rounded up to the next whole step.
    var local = Math.floorDiv(startMs + offsetMs(startMs) + step - 1, step) * step
    while (true) {
        // Back to UTC with the offset at that time; a tick at most a step past the end ends the loop.
        val utc = local - offsetMs(local - offsetMs(local))
        if (utc > endMs) break
        if (utc >= startMs) ticks += GraphTick((utc - startMs).toFloat() / (endMs - startMs), utc)
        local += step
    }
    return ticks
}
