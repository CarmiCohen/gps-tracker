package com.jd.app.monitor

import com.jd.core.shared.TrailThinTier
import com.jd.core.shared.thinTrail
import com.jd.core.ui.Texts

private const val MINUTE_MS = 60_000L
private const val DAY_MS = 24 * 60 * MINUTE_MS

/**
 * The map's thinning of the stored trail behind the dense newest rows (ISSUE-DEC3.1-O196), oldest last: a still phone
 * draws about 720 points for the last day, 96 a day up to a week, 24 a day after; a walk keeps a point every 10 m.
 */
val MAP_TRAIL_TIERS = listOf(
    TrailThinTier(7 * DAY_MS, spacingM = 100.0, spacingMs = 60 * MINUTE_MS),
    TrailThinTier(DAY_MS, spacingM = 30.0, spacingMs = 15 * MINUTE_MS),
    TrailThinTier(0L, spacingM = 10.0, spacingMs = 2 * MINUTE_MS)
)

/** The largest span the SPAN dialog takes, in either unit (ISSUE-DEC6.0-O202). */
const val MAP_SPAN_MAX_COUNT = 999

/** The SPAN dialog's one-tap spans in hours (ISSUE-DEC6.0-O202). */
val MAP_SPAN_QUICK_HOURS = listOf(1, 6, 24, 72)

/** A span of [hours] as the map shows it: `6 h`, `3 d`, `4 d 7 h`; `All` when null (ISSUE-NOV25.22-O152). */
fun spanLabel(hours: Int?, texts: Texts): String = when {
    hours == null -> texts.get(R.string.span_all)
    hours < 24 -> texts.get(R.string.span_label_hours, hours)
    hours % 24 == 0 -> texts.get(R.string.span_label_days, hours / 24)
    else -> texts.get(R.string.span_label_days_hours, hours / 24, hours % 24)
}

/**
 * The map's SPAN choice (ISSUE-DEC3.1-O197): how far back, as any whole number of hours (ISSUE-DEC6.0-O202), and which
 * trails are shown; a trail not shown is not drawn (ISSUE-DEC3.3-O198). [spanHours] null draws all of it. Nothing is
 * deleted, and the device markers do not follow it.
 */
data class MapSpanChoice(val spanHours: Int? = null, val showSensor: Boolean = true, val showOwn: Boolean = true) {

    /** Whether this phone's trail ([own]) or the Sensor's is drawn. */
    fun shows(own: Boolean): Boolean = if (own) showOwn else showSensor

    /** The oldest time drawn of a shown trail, or null when all of it is drawn. */
    fun sinceMs(nowMs: Long): Long? = spanHours?.let { nowMs - it * 60 * MINUTE_MS }

    /** The rows drawn of this phone's trail ([own]) or the Sensor's: none when hidden, else those within the span. */
    fun drawn(rows: List<TrailEntity>, own: Boolean, nowMs: Long): List<TrailEntity> =
        if (shows(own)) rows.drawnSince(sinceMs(nowMs)) else emptyList()

    /** Whether the map shows less than all of both trails, so the button is filled. */
    val isActive: Boolean get() = this != MapSpanChoice()

    /** The map button's label: `SPAN` for all of both trails, else the span, such as `6 h` or `All`. */
    fun buttonLabel(texts: Texts): String = if (isActive) spanLabel(spanHours, texts) else texts.get(R.string.span_button)

    /** The stored span: the hours, or `ALL`. */
    val storedSpan: String get() = spanHours?.toString() ?: "ALL"

    /** The stored trails shown: `BOTH`, `SENSOR`, `OWN` or `NONE`. */
    val storedScope: String get() = when {
        showSensor && showOwn -> "BOTH"
        showSensor -> "SENSOR"
        showOwn -> "OWN"
        else -> "NONE"
    }

    companion object {
        // The names stored before the span became free hours.
        private val LEGACY_SPAN_HOURS = mapOf("HOUR_1" to 1, "HOURS_6" to 6, "DAY_1" to 24, "DAYS_2" to 48, "DAYS_7" to 168)

        /** The choice stored as [storedSpan] and [storedScope]; anything unknown falls back to the default. */
        fun fromStored(span: String?, scope: String?): MapSpanChoice {
            val hours = span?.toIntOrNull()?.takeIf { it in 1..MAP_SPAN_MAX_COUNT * 24 } ?: LEGACY_SPAN_HOURS[span]
            return when (scope) {
                "SENSOR" -> MapSpanChoice(hours, showSensor = true, showOwn = false)
                "OWN" -> MapSpanChoice(hours, showSensor = false, showOwn = true)
                "NONE" -> MapSpanChoice(hours, showSensor = false, showOwn = false)
                else -> MapSpanChoice(hours)
            }
        }
    }
}

/** The SPAN dialog's count entry: a number of [days] or hours, or null when it is not a whole number in range. */
fun spanHoursOf(count: String, days: Boolean): Int? =
    count.trim().toIntOrNull()?.takeIf { it in 1..MAP_SPAN_MAX_COUNT }?.let { if (days) it * 24 else it }

/**
 * The choice a SPAN dialog entry gives, or null when it is not a whole 1 to 999. An empty field is All, as the All chip
 * leaves it, so its `All` placeholder is what is drawn (ISSUE-DEC13.6-O238).
 */
fun MapSpanChoice.withEntry(count: String, days: Boolean): MapSpanChoice? =
    if (count.isBlank()) copy(spanHours = null) else spanHoursOf(count, days)?.let { copy(spanHours = it) }

/** The rows from [sinceMs] on, so the drawn line and its breach and jump markers follow the span; all rows when null. */
fun List<TrailEntity>.drawnSince(sinceMs: Long?): List<TrailEntity> =
    if (sinceMs == null) this else filter { it.timestamp >= sinceMs }

/** How often the span's start moves on while no new row arrives. */
const val MAP_SPAN_TICK_MS = MINUTE_MS

/** How often the thinned older trail is read again while new rows arrive. */
const val MAP_TRAIL_REFRESH_MS = 5 * MINUTE_MS

/** The stored rows thinned for the map, newest first. */
fun thinForMap(rows: List<TrailEntity>, nowMs: Long): List<TrailEntity> =
    thinTrail(rows, nowMs, thinBeforeMs = nowMs, tiers = MAP_TRAIL_TIERS, keepAllMs = 0L) { it.toTrailPoint() }.asReversed()

/**
 * Builds the map's trail (ISSUE-DEC3.1-O196): the newest [MAX_TRAIL_POINTS] rows as they are, then the whole stored trail
 * older than them, thinned. Drawing by count alone dropped a walk after about 17 minutes of one row a second at home.
 * Reading and thinning every stored row is too heavy for each new row, so the older part is read again only every
 * [MAP_TRAIL_REFRESH_MS], after a clear or thinning (`edit` changed), or when the newest rows no longer reach it.
 * One instance per collector: it holds the last read.
 */
class MapTrailAssembler(private val loadStored: suspend () -> List<TrailEntity>) {
    private var older: List<TrailEntity> = emptyList()
    private var olderUpToMs = Long.MIN_VALUE
    private var readAtMs = Long.MIN_VALUE
    private var readEdit: Int? = null

    /** [newest] newest first, as [TrailDao.getTrail] gives it; returns newest first. */
    suspend fun assemble(newest: List<TrailEntity>, edit: Int, nowMs: Long): List<TrailEntity> {
        val newestStartMs = newest.lastOrNull()?.timestamp ?: Long.MAX_VALUE
        if (edit != readEdit || newestStartMs > olderUpToMs || nowMs - readAtMs >= MAP_TRAIL_REFRESH_MS) {
            val stored = loadStored()
            older = thinForMap(stored, nowMs)
            olderUpToMs = stored.maxOfOrNull { it.timestamp } ?: Long.MIN_VALUE
            readAtMs = nowMs
            readEdit = edit
        }
        return newest + older.filter { it.timestamp < newestStartMs }
    }
}
