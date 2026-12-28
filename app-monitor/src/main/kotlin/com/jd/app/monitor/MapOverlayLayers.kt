package com.jd.app.monitor

import androidx.compose.ui.graphics.toArgb
import com.jd.core.ui.texts
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.FolderOverlay
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Overlay
import org.osmdroid.views.overlay.OverlayWithIW
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.ScaleBarOverlay

/**
 * The map's overlays, built once per [MapView] and kept (ISSUE-DEC27.16-O352 (18)): each layer is a folder in a fixed
 * order, synced by [OverlayLayerSync], so a new row moves a marker or extends a line instead of rebuilding every
 * overlay and bitmap, and an open info window stays open. Main thread only.
 */
internal class MapOverlayLayers(
    private val mapView: MapView,
    onMapTap: (GeoPoint) -> Boolean,
    private val onHomeMarkerTap: (index: Int, marker: Marker) -> Unit,
) {
    private val context = mapView.context

    init {
        // A metric scale at the bottom right (ISSUE-NOV17.0-O101).
        mapView.overlays.add(ScaleBarOverlay(mapView).apply {
            setUnitsOfMeasure(ScaleBarOverlay.UnitsOfMeasure.metric)
            setAlignBottom(true)
            setAlignRight(true)
            setScaleBarOffset(SCALE_BAR_OFFSET_PX, SCALE_BAR_OFFSET_PX)
        })
        // Bottom overlay: taps that no marker takes, e.g. a new Home Point while editing.
        mapView.overlays.add(MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint): Boolean = onMapTap(p)
            override fun longPressHelper(p: GeoPoint): Boolean = false
        }))
    }

    // FENCE hides only the circles; the Home markers stay (ISSUE-NOV17.7-O108).
    private val fences = layer<CircleSpec, Polygon>({ circle(FENCE_OUTLINE_COLOR, FENCE_FILL_COLOR, 3f) }, ::placeCircle)

    private val homes = layer<MapPosition, Marker>(
        create = {
            centeredMarker(homeMarkerIcon(context)).apply {
                setOnMarkerClickListener { marker, _ ->
                    // The marker's place in the layer is its number, also for a marker reused after a removal.
                    val index = homeIndex(marker)
                    marker.title = context.texts().get(R.string.marker_home, index + 1)
                    onHomeMarkerTap(index, marker)
                    true
                }
            }
        },
        update = { marker, home -> marker.position = GeoPoint(home.lat, home.lng) }
    )

    private fun homeIndex(marker: Marker): Int = homes.current.indexOf(marker)

    private val breachCircles = layer<CircleSpec, Polygon>({ circle(BREACH_CIRCLE_COLOR, 0, 2f) }, ::placeCircle)

    // OUT markers: where the tracker reported leaving every Home Point.
    private val breaches = layer<TrailEntity, Marker>(
        create = { centeredMarker(breachMarkerIcon(context)) },
        update = { marker, row ->
            marker.position = GeoPoint(row.lat, row.lng)
            marker.title = context.getString(R.string.marker_breach)
            marker.snippet = formatDateTime(row.timestamp)
        }
    )

    // The 5-minute reminders of a held breach, where the tracker was at each (ISSUE-DEC6.4-O209).
    private val reminders = layer<BreachReminder, Marker>(
        create = { centeredMarker(reminderMarkerIcon(context)) },
        update = { marker, reminder ->
            marker.position = GeoPoint(reminder.row.lat, reminder.row.lng)
            marker.title = context.getString(R.string.marker_still_outside)
            marker.snippet = formatDateTime(reminder.atMs)
        }
    )

    private val jumpCircles = layer<CircleSpec, Polygon>({ circle(JUMP_CIRCLE_COLOR, 0, 2f) }, ::placeCircle)

    // Jump markers: fixes the tracker marked JUMP or OUTLIER, kept off the trail line (ISSUE-NOV25.22-O149, O153).
    private val jumps = layer<TrailEntity, Marker>(
        create = { centeredMarker(jumpMarkerIcon(context)) },
        update = { marker, row ->
            marker.position = GeoPoint(row.lat, row.lng)
            marker.title = context.texts().get(R.string.marker_jump, row.status)
            marker.snippet = context.texts().get(R.string.marker_jump_snippet, formatDateTime(row.timestamp), row.accuracy.toInt())
        }
    )

    private val localLines = layer<LineSpec, Polyline>({ line(4f) }, ::placeLine)
    private val local = deviceLayer(MONITOR_MARKER_COLOR, R.string.marker_local)

    // One line per piece, so jumps, coarse fixes and outages draw no straight lines (ISSUE-NOV25.22-O153).
    private val sensorLines = layer<LineSpec, Polyline>({ line(5f) }, ::placeLine)
    private val sensor = deviceLayer(SENSOR_MARKER_COLOR, R.string.marker_tracker)

    /** Brings every layer to [input] and redraws the map if anything changed. */
    fun show(input: MapLayerInput) {
        var changed = fences.sync(input.fences)
        changed = homes.sync(input.homes) || changed
        changed = breachCircles.sync(input.breachCircles) || changed
        changed = breaches.sync(input.breaches) || changed
        changed = reminders.sync(input.reminders) || changed
        changed = jumpCircles.sync(input.jumpCircles) || changed
        changed = jumps.sync(input.jumps) || changed
        changed = localLines.sync(input.localLines) || changed
        changed = local.sync(listOfNotNull(input.local)) || changed
        changed = sensorLines.sync(input.sensorLines) || changed
        changed = sensor.sync(listOfNotNull(input.sensor)) || changed
        if (changed) mapView.invalidate()
    }

    /** A layer whose items live in their own folder, added to the map in declaration order. */
    private fun <S, T : Overlay> layer(create: () -> T, update: (T, S) -> Unit): LayerHandle<S, T> {
        val folder = FolderOverlay()
        mapView.overlays.add(folder)
        return LayerHandle(folder, create, update)
    }

    private fun deviceLayer(color: Int, titleRes: Int) = layer<DeviceSpec, Marker>(
        create = { Marker(mapView).apply { title = context.getString(titleRes) } },
        update = { marker, device ->
            marker.position = GeoPoint(device.position.lat, device.position.lng)
            // A new bitmap only when the look changes (about once a minute while old), not on every row.
            if (marker.relatedObject != device.look) {
                marker.placeDeviceIcon(deviceMarkerIcon(context, color, device.look))
                marker.relatedObject = device.look
            }
        }
    )

    private fun centeredMarker(icon: android.graphics.drawable.Drawable) = Marker(mapView).apply {
        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
        this.icon = icon
    }

    private fun circle(outline: Int, fill: Int, width: Float) = Polygon(mapView).apply {
        fillPaint.color = fill
        outlinePaint.color = outline
        outlinePaint.strokeWidth = width
        setOnClickListener { _, _, _ -> false } // Taps inside the circle still reach the map.
    }

    private fun placeCircle(polygon: Polygon, spec: CircleSpec) {
        polygon.points = Polygon.pointsAsCircle(GeoPoint(spec.lat, spec.lng), spec.radiusMeters)
    }

    private fun line(width: Float) = Polyline().apply { outlinePaint.strokeWidth = width }

    private fun placeLine(line: Polyline, spec: LineSpec) {
        line.setPoints(spec.points.map { GeoPoint(it.lat, it.lng) })
        line.outlinePaint.color = spec.color
    }

    private fun formatDateTime(ms: Long): String = java.text.DateFormat.getDateTimeInstance().format(java.util.Date(ms))

    /**
     * An [OverlayLayerSync] over a folder. A removed item only leaves the folder and closes its info window: osmdroid's
     * own detach would recycle the marker's bitmap.
     */
    private class LayerHandle<S, T : Overlay>(
        private val folder: FolderOverlay,
        create: () -> T,
        update: (T, S) -> Unit,
    ) {
        private val sync = OverlayLayerSync<S, T>(
            create = { create().also { folder.add(it) } },
            update = update,
            remove = { item ->
                folder.remove(item)
                (item as? OverlayWithIW)?.closeInfoWindow()
            }
        )
        val current: List<T> get() = sync.current
        fun sync(specs: List<S>): Boolean = sync.sync(specs)
    }
}

private val FENCE_FILL_COLOR = com.jd.core.ui.SensorGreen.copy(alpha = FENCE_FILL_ALPHA / 255f).toArgb()
private val FENCE_OUTLINE_COLOR = com.jd.core.ui.SensorGreen.copy(alpha = FENCE_OUTLINE_ALPHA / 255f).toArgb()

private const val JUMP_CIRCLE_COLOR = 0x60FF00FF
private const val BREACH_CIRCLE_COLOR = 0x60FF0000

private fun Marker.placeDeviceIcon(device: DeviceMarkerIcon) {
    icon = device.drawable
    setAnchor(device.anchorU, device.anchorV)
}

/** A red dot, so an OUT marker cannot be mistaken for the tracker or a Home Point marker. */
private fun breachMarkerIcon(context: android.content.Context): android.graphics.drawable.Drawable =
    android.graphics.drawable.ShapeDrawable(android.graphics.drawable.shapes.OvalShape()).apply {
        val sizePx = (18 * context.resources.displayMetrics.density).toInt()
        paint.color = android.graphics.Color.RED
        intrinsicWidth = sizePx
        intrinsicHeight = sizePx
    }

/** A hollow magenta square (ISSUE-NOV25.22-O149). */
private fun jumpMarkerIcon(context: android.content.Context): android.graphics.drawable.Drawable {
    val density = context.resources.displayMetrics.density
    val sizePx = (12 * density).toInt()
    val bitmap = android.graphics.Bitmap.createBitmap(sizePx, sizePx, android.graphics.Bitmap.Config.ARGB_8888)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE
        color = android.graphics.Color.MAGENTA
        strokeWidth = 2f * density
    }
    val off = paint.strokeWidth / 2f
    android.graphics.Canvas(bitmap).drawRect(off, off, sizePx - off, sizePx - off, paint)
    return android.graphics.drawable.BitmapDrawable(context.resources, bitmap)
}

/** A hollow red ring, smaller than the OUT dot: a breach reminder (ISSUE-DEC6.4-O209). */
private fun reminderMarkerIcon(context: android.content.Context): android.graphics.drawable.Drawable {
    val density = context.resources.displayMetrics.density
    val sizePx = (14 * density).toInt()
    val bitmap = android.graphics.Bitmap.createBitmap(sizePx, sizePx, android.graphics.Bitmap.Config.ARGB_8888)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE
        color = android.graphics.Color.RED
        strokeWidth = 3f * density
    }
    android.graphics.Canvas(bitmap).drawCircle(sizePx / 2f, sizePx / 2f, sizePx / 2f - paint.strokeWidth / 2f, paint)
    return android.graphics.drawable.BitmapDrawable(context.resources, bitmap)
}
