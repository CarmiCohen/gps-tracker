package com.jd.app.sensor

/** 2026-01-01 00:00 UTC, before the first Sensor ran: where the clock floor counts from. */
internal const val SEQUENCE_CLOCK_ORIGIN_MS = 1_767_225_600_000L

/**
 * The highest number any Sensor can have reached by [nowMs] (ISSUE-NOV5.2-O16): every Sensor starts at 0, an imported
 * floor or this floor, and then gives at most one number per [FASTEST_ROW_INTERVAL_MS]. 0 for a clock before the origin.
 */
internal fun sequenceClockFloor(nowMs: Long): Long =
    if (nowMs < SEQUENCE_CLOCK_ORIGIN_MS) 0L
    else (nowMs - SEQUENCE_CLOCK_ORIGIN_MS) / FASTEST_ROW_INTERVAL_MS + SEQUENCE_FLOOR_MARGIN

/**
 * The service's first sequence number (ISSUE-NOV5.2-O16, ISSUE-NOV10.8-O80). A buffer without a number (a fresh
 * install, a reset buffer) starts above every number an earlier install could have sent, so the Monitor never replaces
 * a row; a buffer with numbers continues them, so a restart leaves no gap.
 */
internal fun startSequence(bufferNext: Long, storedFloor: Long, nowMs: Long): Long {
    val clockFloor = if (bufferNext > 0L) 0L else sequenceClockFloor(nowMs)
    return maxOf(bufferNext, storedFloor, clockFloor)
}
