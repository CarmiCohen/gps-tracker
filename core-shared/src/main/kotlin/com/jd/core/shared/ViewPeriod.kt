package com.jd.core.shared

/**
 * The Graphs' preset periods; the Events list has none (ISSUE-DEC24.4-O294). The [isShort] ones (ISSUE-NOV30.1-O180):
 * noise and light one point a second, the rest one a minute.
 */
enum class ViewPeriod(val label: String, val durationMs: Long, val isShort: Boolean = false) {
    MINUTE("1 min", 60_000L, isShort = true),
    SIX_MINUTES("6 min", 6 * 60_000L, isShort = true),
    HOUR("1 h", 3_600_000L),
    SIX_HOURS("6 h", 6 * 3_600_000L),
    DAY("24 h", 24 * 3_600_000L),
    WEEK("7 d", EventLog.RETENTION_MS)
}
