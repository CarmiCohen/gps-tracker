package com.jd.app.monitor

import com.jd.core.shared.TrailThinTier
import com.jd.core.shared.thinTrail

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

/** How much of the stored trail the map draws (ISSUE-DEC3.1-O197); [spanMs] null draws all of it. Nothing is deleted. */
enum class MapSpan(val label: String, val spanMs: Long?) {
    HOUR_1("1 h", 60 * MINUTE_MS),
    HOURS_6("6 h", 6 * 60 * MINUTE_MS),
    DAY_1("1 d", DAY_MS),
    DAYS_2("2 d", 2 * DAY_MS),
    DAYS_7("7 d", 7 * DAY_MS),
    ALL("All", null)
}

/**
 * The map's SPAN choice (ISSUE-DEC3.1-O197): how far back, and which trails are shown; a trail out of [scope] is not
 * drawn (ISSUE-DEC3.3-O198). The device markers do not follow it.
 */
data class MapSpanChoice(val span: MapSpan = MapSpan.ALL, val scope: TrailScope = TrailScope.BOTH) {

    /** Whether this phone's trail ([own]) or the Sensor's is drawn. */
    fun shows(own: Boolean): Boolean = if (own) scope.own else scope.sensor

    /** The oldest time drawn of a shown trail, or null when all of it is drawn. */
    fun sinceMs(nowMs: Long): Long? = span.spanMs?.let { nowMs - it }

    /** The rows drawn of this phone's trail ([own]) or the Sensor's: none when hidden, else those within the span. */
    fun drawn(rows: List<TrailEntity>, own: Boolean, nowMs: Long): List<TrailEntity> =
        if (shows(own)) rows.drawnSince(sinceMs(nowMs)) else emptyList()

    /** Whether the map shows less than all of both trails, so the button is filled. */
    val isActive: Boolean get() = this != MapSpanChoice()

    /** The map button's label: `SPAN` for all of both trails, else the span, such as `6 h` or `All`. */
    val buttonLabel: String get() = if (isActive) span.label else "SPAN"
}

/** The SPAN dialog's names for the trails shown (ISSUE-DEC3.3-O198). */
val TrailScope.showLabel: String get() = when (this) {
    TrailScope.BOTH -> "Both trails"
    TrailScope.SENSOR -> "The Sensor's trail"
    TrailScope.OWN -> "This phone's trail"
}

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
