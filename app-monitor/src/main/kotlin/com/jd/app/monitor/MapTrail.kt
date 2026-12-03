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
