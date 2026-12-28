package com.jd.app.monitor

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.FolderOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline

/**
 * ISSUE-DEC27.16-O352 (18), on a real osmdroid map: a new row moves the Sensor's marker and extends its line in place;
 * the other overlays stay the same objects, and an open info window stays open.
 */
@RunWith(AndroidJUnit4::class)
class MapOverlayLayersTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private fun position(step: Int) = MapPosition(32.0 + step * 0.0001, 34.78)
    private fun line(steps: Int) = LineSpec((0 until steps).map { position(it) }, SENSOR_MARKER_COLOR)
    private val jump = TrailEntity("T", 0L, 1L, 32.01, 34.79, 30f, "JUMP")

    private fun input(steps: Int, look: MarkerLook = MarkerLook(), sensorShown: Boolean = true) = MapLayerInput(
        jumpCircles = accuracyCircles(listOf(jump)),
        jumps = listOf(jump),
        sensorLines = listOf(line(steps)),
        sensor = if (sensorShown) DeviceSpec(position(steps - 1), look) else null,
    )

    private fun MapView.sensorMarkers() = (overlays.last() as FolderOverlay).items.map { it as Marker }
    private fun MapView.sensorLine() = (overlays[overlays.size - 2] as FolderOverlay).items.single() as Polyline
    private fun MapView.jumpMarker() = (overlays[overlays.size - 5] as FolderOverlay).items.single() as Marker

    @Test
    fun aNewRowUpdatesTheMapInPlace() = instrumentation.runOnMainSync {
        val map = MapView(context)
        val layers = MapOverlayLayers(map, onMapTap = { false }, onHomeMarkerTap = { _, _ -> })
        layers.show(input(3))
        val overlays = map.overlays.toList()
        val marker = map.sensorMarkers().single()
        val icon = marker.icon
        val jumpMarker = map.jumpMarker()
        val polyline = map.sensorLine()
        marker.showInfoWindow()
        assertTrue(marker.isInfoWindowShown)

        layers.show(input(4))

        assertEquals(overlays.size, map.overlays.size)
        overlays.indices.forEach { assertSame(overlays[it], map.overlays[it]) }
        assertSame(marker, map.sensorMarkers().single())
        assertEquals(position(3).lat, marker.position.latitude, 1e-9)
        assertTrue("the info window stays open", marker.isInfoWindowShown)
        assertSame("no new bitmap for an unchanged look", icon, marker.icon)
        assertSame(jumpMarker, map.jumpMarker())
        assertSame(polyline, map.sensorLine())
        assertEquals(4, polyline.actualPoints.size)
    }

    @Test
    fun aChangedLookRedrawsTheDotAndAGoneSensorLeavesTheMap() = instrumentation.runOnMainSync {
        val map = MapView(context)
        val layers = MapOverlayLayers(map, onMapTap = { false }, onHomeMarkerTap = { _, _ -> })
        layers.show(input(3))
        val marker = map.sensorMarkers().single()
        val icon = marker.icon

        layers.show(input(3, look = MarkerLook(isStale = true, label = "5 min")))
        assertSame(marker, map.sensorMarkers().single())
        assertNotSame(icon, marker.icon)

        marker.showInfoWindow()
        layers.show(input(3, sensorShown = false))
        assertTrue(map.sensorMarkers().isEmpty())
        assertFalse("a removed marker's info window closes", marker.isInfoWindowShown)
    }
}
