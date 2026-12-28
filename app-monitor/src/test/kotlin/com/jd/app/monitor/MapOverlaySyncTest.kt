package com.jd.app.monitor

import com.jd.core.shared.GeofenceConfig
import com.jd.core.shared.HomePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ISSUE-DEC27.16-O352 (18): the map's overlays are kept and updated, not rebuilt on every row: an unchanged layer is
 * left alone, a moved marker or a longer line updated in place, so an open info window stays open.
 */
class MapOverlaySyncTest {

    /** A stand-in for a map overlay that records what was done to it. */
    private class Item(var spec: String, var updates: Int = 0, var removed: Boolean = false)

    private class Recorder {
        var created = 0
        val sync = OverlayLayerSync<String, Item>(
            create = { created++; Item("") },
            update = { item, spec -> item.spec = spec; item.updates++ },
            remove = { it.removed = true }
        )
    }

    @Test
    fun aLayerWithEqualSpecsIsLeftAlone() {
        val r = Recorder()
        assertTrue(r.sync.sync(listOf("a", "b")))
        val before = r.sync.current.toList()

        assertFalse(r.sync.sync(listOf("a", "b")))

        assertEquals(2, r.created)
        assertEquals(listOf(1, 1), r.sync.current.map { it.updates })
        before.indices.forEach { assertSame(before[it], r.sync.current[it]) }
    }

    @Test
    fun aChangedSpecUpdatesItsItemInPlace() {
        val r = Recorder()
        r.sync.sync(listOf("a", "b"))
        val second = r.sync.current[1]

        assertTrue(r.sync.sync(listOf("a", "b2")))

        assertEquals(2, r.created)
        assertSame(second, r.sync.current[1])
        assertEquals("b2", second.spec)
        assertEquals(listOf(1, 2), r.sync.current.map { it.updates })
    }

    @Test
    fun newSpecsAddItemsAndMissingOnesRemoveTheLast() {
        val r = Recorder()
        r.sync.sync(listOf("a"))
        r.sync.sync(listOf("a", "b", "c"))
        assertEquals(listOf("a", "b", "c"), r.sync.current.map { it.spec })
        val removed = r.sync.current.drop(1)

        assertTrue(r.sync.sync(listOf("a")))

        assertEquals(listOf("a"), r.sync.current.map { it.spec })
        assertTrue(removed.all { it.removed })
        assertFalse(r.sync.current[0].removed)
        assertEquals(3, r.created)
    }

    // One row every 10 s, about 11 m north each.
    private fun row(step: Long, status: String = "VALID", accuracy: Float = 5f) =
        TrailEntity("T", step * 10_000L, step, 32.0 + step * 0.0001, 34.78, accuracy, status)

    private fun position(step: Long) = MapPosition(32.0 + step * 0.0001, 34.78)

    private fun input(
        trail: List<TrailEntity>,
        sensorLook: MarkerLook = MarkerLook(),
        isFenceShown: Boolean = true,
        isJumpsShown: Boolean = true,
    ) = mapLayerInput(
        geofence = GeofenceConfig(points = listOf(HomePoint(32.0, 34.78)), radiusMeters = 100.0),
        isFenceShown = isFenceShown,
        isBreachesShown = true,
        isJumpsShown = isJumpsShown,
        breaches = geofenceBreaches(trail),
        reminders = emptyList(),
        jumps = gpsJumps(trail),
        localSegments = emptyList(),
        localPosition = null,
        localLook = MarkerLook(),
        localColor = MONITOR_COLOR,
        sensorPieces = sensorTrailPieces(trail).map { it to SENSOR_COLOR },
        sensorPosition = newestKnownPosition(trail.asReversed()),
        sensorLook = sensorLook,
    )

    @Test
    fun aNewRowMovesTheSensorAndExtendsItsLineOnly() {
        val trail = listOf(row(0), row(1), row(2, "JUMP"), row(3))
        val before = input(trail)
        val after = input(trail + row(4))

        // The layers the row does not touch compare equal, so their overlays stay as they are.
        assertEquals(before.fences, after.fences)
        assertEquals(before.homes, after.homes)
        assertEquals(before.jumps, after.jumps)
        assertEquals(before.jumpCircles, after.jumpCircles)
        assertEquals(before.breaches, after.breaches)
        // The line keeps its one piece, now one point longer; the dot moves, its look unchanged.
        assertEquals(before.sensorLines.size, after.sensorLines.size)
        assertEquals(position(4), after.sensorLines.last().points.last())
        assertEquals(DeviceSpec(position(4), MarkerLook()), after.sensor)
    }

    @Test
    fun theLayersFollowTheMapsSwitches() {
        val trail = listOf(row(0), row(1, "JUMP", accuracy = 0f), row(2, "OUTLIER", accuracy = 40f), row(3))

        val shown = input(trail)
        assertEquals(listOf(CircleSpec(32.0, 34.78, 100.0)), shown.fences)
        assertEquals(2, shown.jumps.size)
        // A row without an accuracy has no circle.
        assertEquals(listOf(CircleSpec(32.0 + 2 * 0.0001, 34.78, 40.0)), shown.jumpCircles)

        val hidden = input(trail, isFenceShown = false, isJumpsShown = false)
        assertEquals(emptyList<CircleSpec>(), hidden.fences)
        // FENCE hides only the circle; the Home marker stays (ISSUE-NOV17.7-O108).
        assertEquals(listOf(MapPosition(32.0, 34.78)), hidden.homes)
        assertEquals(emptyList<TrailEntity>(), hidden.jumps)
        assertEquals(emptyList<CircleSpec>(), hidden.jumpCircles)
    }

    @Test
    fun aPieceOutsideHomeIsRed() {
        val trail = listOf(
            row(0).copy(isOutsideHome = false), row(1).copy(isOutsideHome = false),
            row(2, "GEOFENCE_BREACH").copy(isOutsideHome = true), row(3).copy(isOutsideHome = true)
        )
        assertEquals(listOf(SENSOR_COLOR, OUTSIDE_HOME_TRAIL_COLOR), input(trail).sensorLines.map { it.color })
    }

    @Test
    fun anOldSensorChangesOnlyItsDotsLook() {
        val trail = listOf(row(0), row(1))
        val old = MarkerLook(isStale = true, label = "5 min")
        assertEquals(input(trail).sensorLines, input(trail, sensorLook = old).sensorLines)
        assertEquals(DeviceSpec(position(1), old), input(trail, sensorLook = old).sensor)
    }

    private companion object {
        const val SENSOR_COLOR = 0xFF00AA00.toInt()
        const val MONITOR_COLOR = 0xFF8800AA.toInt()
    }
}
