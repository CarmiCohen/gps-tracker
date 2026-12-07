package com.jd.app.monitor

import java.time.ZoneId

/**
 * The map's view of saved days (ISSUE-NOV25.22-O145): trail files opened for display only, each in its own colour,
 * together; the stored trail is not touched, and CLOSE returns to the live map.
 */

/** The points drawn for all the viewed days together. */
const val VIEW_MAX_POINTS = 1000

/** One colour per viewed day, in the order of the days; red stays the out-of-home colour. */
val VIEW_DAY_COLORS = listOf(0xFF1E88E5, 0xFFF57C00, 0xFF8E24AA, 0xFF00897B, 0xFF6D4C41, 0xFFD81B60).map { it.toInt() }

/** One opened file: its label, such as `Nov25` or `Nov24-Nov26`, and its rows, oldest first. */
data class ViewedDay(val label: String, val rows: List<TrailEntity>) {
    val startMs: Long get() = rows.firstOrNull()?.timestamp ?: Long.MAX_VALUE
}

/** A file's rows as one viewed day, or null for a file without rows. */
fun viewedDayOf(rows: List<TrailEntity>, zone: ZoneId = ZoneId.systemDefault()): ViewedDay? {
    if (rows.isEmpty()) return null
    val sorted = rows.sortedBy { it.timestamp }
    val first = dayLabel(archiveDayOf(sorted.first().timestamp, zone))
    val last = dayLabel(archiveDayOf(sorted.last().timestamp, zone))
    return ViewedDay(if (first == last) first else "$first-$last", sorted)
}

/** [current] with [added]: a day opened again replaces its earlier copy; in time order. */
fun withViewedDays(current: List<ViewedDay>, added: List<ViewedDay>): List<ViewedDay> =
    (current.filterNot { day -> added.any { it.label == day.label } } + added).sortedBy { it.startMs }

/** Every viewed day thinned so all of them together draw at most [maxPoints] points, each its share by row count. */
fun thinViewedDays(days: List<ViewedDay>, maxPoints: Int = VIEW_MAX_POINTS): List<ViewedDay> {
    val total = days.sumOf { it.rows.size }
    if (total <= maxPoints) return days
    return days.map { day -> day.copy(rows = thinEvenly(day.rows, (maxPoints.toLong() * day.rows.size / total).toInt())) }
}

private val ORDINARY_STATUSES = setOf("VALID", "NO_FIX")

/**
 * [rows] (oldest first) down to about [budget]: the first and last row, every alarm or jump row and every row where the
 * out-of-home verdict changes are kept, so the markers and the red pieces stay; the rest are taken at even steps.
 */
fun thinEvenly(rows: List<TrailEntity>, budget: Int): List<TrailEntity> {
    if (rows.size <= budget) return rows
    val keep = BooleanArray(rows.size)
    keep[0] = true
    keep[rows.lastIndex] = true
    var verdict: Boolean? = null
    rows.forEachIndexed { i, row ->
        if (row.status !in ORDINARY_STATUSES) keep[i] = true
        row.isOutsideHome?.let { if (it != verdict) keep[i] = true; verdict = it }
    }
    val ordinary = rows.indices.filterNot { keep[it] }
    val room = (budget - (rows.size - ordinary.size)).coerceAtLeast(0)
    if (room > 0) {
        val step = ordinary.size.toDouble() / room
        for (k in 0 until room) keep[ordinary[(k * step).toInt()]] = true
    }
    return rows.filterIndexed { i, _ -> keep[i] }
}
