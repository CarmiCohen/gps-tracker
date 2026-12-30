package com.jd.app.monitor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jd.core.shared.GeofenceConfig
import com.jd.core.ui.CappedFontScale
import com.jd.core.ui.cappedTextSize
import com.jd.core.ui.textResource
import kotlin.math.roundToInt

// The map's controls, panels and marker icons, apart from the screen that places them (ISSUE-DEC27.16-O352 (19)).

internal const val WORLD_ZOOM = 3.0
internal const val DEVICE_ZOOM = 18.0

/** The space between the map's control buttons. */
internal val MAP_BUTTON_GAP = 8.dp
internal val MAP_BUTTON_SIZE = 50.dp

/** The largest text on the map in landscape, in sp at the normal font size (ISSUE-DEC24.10-O303). */
internal const val MAP_LANDSCAPE_MAX_TEXT_SP = 10f
internal val MAP_BUTTONS_START = 8.dp

/** The lower button rows' bottom padding: just above the version name and the scale bar. */
internal val MAP_LOWER_BUTTONS_BOTTOM = 32.dp

internal const val MAP_VERSION_LABEL_TAG = "mapVersionLabel"

/** Start padding of the map's bottom panels, clear of the upper button rows (ISSUE-DEC13.2-O235). */
private val MAP_PANEL_START =
    MAP_BUTTONS_START + MAP_BUTTON_SIZE * MAP_BUTTON_UPPER_MAX_PER_ROW + MAP_BUTTON_GAP * (MAP_BUTTON_UPPER_MAX_PER_ROW - 1) + 8.dp

/** Bottom padding of the map's bottom panels while the buttons show: above the lower button rows. */
private val MAP_PANEL_BOTTOM = MAP_LOWER_BUTTONS_BOTTOM +
    MAP_BUTTON_SIZE * MAP_BUTTON_LOWER_ROWS.size + MAP_BUTTON_GAP * (MAP_BUTTON_LOWER_ROWS.size - 1) + 8.dp

/** The geofence circle's alphas (0-255): a faint fill and a half-transparent edge (ISSUE-NOV17.7-O108). */
internal const val FENCE_FILL_ALPHA = 20
internal const val FENCE_OUTLINE_ALPHA = 160

/** The scale bar's distance from the map's right and bottom edges, in pixels. */
internal const val SCALE_BAR_OFFSET_PX = 24

/**
 * A map bottom panel (HOME's and RADIUS' editors, the saved days bar) at its place: above the lower button rows and
 * clear of the upper ones while the buttons show, else full width above the version name and the scale bar. Its font
 * scale is capped like the buttons', so a large system font does not break its words.
 */
@Composable
internal fun BoxScope.MapBottomPanel(
    buttonsVisible: Boolean,
    content: @Composable (Modifier) -> Unit
) {
    CappedFontScale {
        content(
            Modifier.align(Alignment.BottomCenter).padding(
                start = if (buttonsVisible) MAP_PANEL_START else MAP_BUTTONS_START,
                end = 8.dp,
                bottom = if (buttonsVisible) MAP_PANEL_BOTTOM else MAP_LOWER_BUTTONS_BOTTOM
            )
        )
    }
}

@Composable
fun MapSettingsToggle(isMapButtonsVisible: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val brown = com.jd.core.ui.MapToolBrown
    val backgroundColor = if (isMapButtonsVisible) brown else Color.Transparent
    val contentColor = if (isMapButtonsVisible) Color.White else brown

    Box(
        modifier = modifier
            .size(44.dp)
            .background(backgroundColor, RoundedCornerShape(8.dp))
            .border(2.dp, brown, RoundedCornerShape(8.dp))
            .clickable { onToggle() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (isMapButtonsVisible) Icons.Default.Close else Icons.Default.Settings,
            contentDescription = stringResource(R.string.map_toggle_controls),
            tint = contentColor,
            modifier = Modifier.size(26.dp)
        )
    }
}

/**
 * The version name at the map's bottom left, opposite the scale (ISSUE-NOV17.0-O101); left also on a right-to-left
 * phone, where the osmdroid scale stays at the right. Its bottom is level with the scale bar's, and its font scale is
 * capped and its line height tight, so a large system font keeps it below the lower button rows.
 */
@Composable
internal fun MapVersionLabel(versionName: String, modifier: Modifier = Modifier) {
    val bottom = with(androidx.compose.ui.platform.LocalDensity.current) { SCALE_BAR_OFFSET_PX.toDp() }
    CappedFontScale {
        Text(
            text = versionName,
            fontSize = cappedTextSize(10.sp),
            lineHeight = 12.sp,
            color = Color.DarkGray,
            modifier = modifier
                .absolutePadding(left = 8.dp, bottom = bottom)
                .testTag(MAP_VERSION_LABEL_TAG)
                .background(Color.White.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                .padding(horizontal = 4.dp, vertical = 1.dp)
        )
    }
}

/** [rows] of map buttons, each drawn by [button]. */
@Composable
internal fun MapButtonRows(rows: List<List<MapButton>>, button: @Composable (MapButton) -> Unit, modifier: Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(MAP_BUTTON_GAP)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(MAP_BUTTON_GAP)) { row.forEach { button(it) } }
        }
    }
}

/**
 * A map button: transparent with an outline, so the map shows through; filled with [color] while [selected],
 * so the chosen mode or shown layer is visible (ISSUE-DEC13.2-O235). Without [showLabel] the icon alone is drawn, larger,
 * and [label] only describes it (the zoom buttons, ISSUE-DEC22.6-O262).
 */
@Composable
fun MapToolButton(
    icon: ImageVector? = null,
    symbol: String? = null,
    label: String,
    onClick: () -> Unit,
    color: Color,
    selected: Boolean = false,
    showLabel: Boolean = true
) {
    val outline = com.jd.core.ui.MapToolBrown
    val contentColor = if (selected) Color.White else color
    CappedFontScale {
        Box(
            modifier = Modifier
                .size(MAP_BUTTON_SIZE)
                .background(if (selected) color else Color.Transparent, RoundedCornerShape(8.dp))
                .border(1.dp, outline, RoundedCornerShape(8.dp))
                .selectable(selected = selected, onClick = onClick)
                .then(if (showLabel) Modifier else Modifier.semantics { contentDescription = label }),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val iconSize = if (showLabel) 24.dp else 34.dp
                // A symbol is the button's icon: it keeps its size in landscape (ISSUE-DEC24.10-O303).
                if (symbol != null) Text(symbol, color = contentColor, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.height(26.dp))
                else if (icon != null) Icon(icon, null, tint = contentColor, modifier = Modifier.size(iconSize))
                if (showLabel) Text(label, color = if (selected) Color.White else outline, fontSize = cappedTextSize(8.sp), fontWeight = FontWeight.Bold)
            }
        }
    }
}

/**
 * Home Point editing panel: how to edit, the point count, and a list of the points with a remove button each
 * (ISSUE-NOV10.8-O85); the radius has its own panel, [HomeRadiusEditor] (ISSUE-DEC2.9-O193).
 * [onRemovePoint] only asks; [HomePointRemoveDialog] confirms.
 */
@Composable
fun HomePointEditor(
    geofence: GeofenceConfig,
    onRemovePoint: (Int) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Dragged by its header line, so it can be moved off the part of the map being edited.
    var dragOffset by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    // Compact, so the map stays usable for tapping points and the map controls stay uncovered.
    Surface(
        modifier = modifier
            .offset { androidx.compose.ui.unit.IntOffset(dragOffset.x.roundToInt(), dragOffset.y.roundToInt()) }
            .fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = Color.Black.copy(alpha = 0.85f),
        contentColor = Color.White
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.pointerInput(Unit) {
                    detectDragGestures { change, amount ->
                        change.consume()
                        dragOffset += amount
                    }
                }
            ) {
                Text(
                    textResource(R.string.home_edit_count, geofence.points.size),
                    fontWeight = FontWeight.Bold,
                    color = com.jd.core.ui.SensorGreen,
                    fontSize = cappedTextSize(13.sp),
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onDone) { Text(stringResource(R.string.home_edit_done), fontSize = cappedTextSize(14.sp)) }
            }
            Text(stringResource(R.string.home_edit_hint), fontSize = cappedTextSize(11.sp), color = Color.LightGray)
            // At most about three rows high, scrolling beyond, so the map above stays free for tapping.
            Column(
                modifier = Modifier
                    .heightIn(max = 96.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                geofence.points.forEachIndexed { index, point ->
                    // At least 32 dp, taller when the coordinates wrap on a narrow screen (ISSUE-NOV18.9-O119).
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 32.dp)) {
                        // Left to right always: in a right-to-left locale the bidi algorithm reorders the number
                        // and the coordinates.
                        Text(
                            homePointLabel(index, point),
                            fontSize = cappedTextSize(12.sp),
                            style = LocalTextStyle.current.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { onRemovePoint(index) }, modifier = Modifier.size(32.dp)) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = textResource(R.string.home_remove_point, index + 1),
                                tint = com.jd.core.ui.StatusRed
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Asks before Home Point [index] is removed (ISSUE-NOV8.13-O51). */
@Composable
internal fun HomePointRemoveDialog(index: Int, onRemove: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(textResource(R.string.home_remove_title, index + 1)) },
        text = { Text(stringResource(R.string.home_remove_text)) },
        confirmButton = {
            Button(
                onClick = onRemove,
                colors = ButtonDefaults.buttonColors(containerColor = com.jd.core.ui.StatusRed)
            ) { Text(stringResource(com.jd.core.ui.R.string.remove)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(com.jd.core.ui.R.string.cancel)) } }
    )
}

/** A Home Point's list row text: its number, as on the map marker, and its coordinates to five decimals (about 1 m). */
internal fun homePointLabel(index: Int, point: com.jd.core.shared.HomePoint): String =
    String.format(java.util.Locale.US, "%d.  %.5f, %.5f", index + 1, point.lat, point.lng)

/** Device colors of the HUD (HudStatusBar): purple for the Monitor, green for the Sensor (ISSUE-NOV19.2-O123). */
internal val MONITOR_MARKER_COLOR = com.jd.core.ui.MonitorPurple.toArgb()
internal val SENSOR_MARKER_COLOR = com.jd.core.ui.SensorGreen.toArgb()

/** An old position's dot (ISSUE-DEC13.1-O233). */
internal val STALE_MARKER_COLOR = android.graphics.Color.rgb(158, 158, 158)

internal const val DEVICE_DOT_SIZE_DP = 24

/** A device's dot and where its center lies in the icon (fractions), the point that sits on the position. */
internal class DeviceMarkerIcon(val drawable: android.graphics.drawable.BitmapDrawable, val anchorU: Float, val anchorV: Float)

/**
 * A device's location: a dot inside a white ring with a dark edge, readable on any map tile; in the device [color]
 * while current, gray with the [look]'s label under it once old (ISSUE-DEC13.1-O233).
 */
internal fun deviceMarkerIcon(context: android.content.Context, color: Int, look: MarkerLook = MarkerLook()): DeviceMarkerIcon {
    val density = context.resources.displayMetrics.density
    val dotPx = (DEVICE_DOT_SIZE_DP * density).toInt()
    val label = look.label?.takeIf { look.isStale }
    val textPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 12 * density
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        textAlign = android.graphics.Paint.Align.CENTER
    }
    val haloPx = 3 * density
    val textWidth = label?.let { textPaint.measureText(it) + 2 * haloPx } ?: 0f
    val width = maxOf(dotPx, kotlin.math.ceil(textWidth).toInt())
    val metrics = textPaint.fontMetrics
    val textHeight = if (label != null) kotlin.math.ceil(metrics.descent - metrics.ascent + 2 * density).toInt() else 0
    val height = dotPx + textHeight
    val bitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bitmap)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    val cx = width / 2f
    val r = dotPx / 2f
    paint.color = android.graphics.Color.argb(160, 0, 0, 0)
    canvas.drawCircle(cx, r, r, paint)
    paint.color = android.graphics.Color.WHITE
    canvas.drawCircle(cx, r, r - 1.5f * density, paint)
    paint.color = if (look.isStale) STALE_MARKER_COLOR else color
    canvas.drawCircle(cx, r, r - 4.5f * density, paint)
    if (label != null) {
        // Dark text in a white halo, readable on any tile.
        val baseline = dotPx + 2 * density - metrics.ascent
        textPaint.style = android.graphics.Paint.Style.STROKE
        textPaint.strokeWidth = haloPx
        textPaint.color = android.graphics.Color.WHITE
        canvas.drawText(label, cx, baseline, textPaint)
        textPaint.style = android.graphics.Paint.Style.FILL
        textPaint.color = android.graphics.Color.rgb(66, 66, 66)
        canvas.drawText(label, cx, baseline, textPaint)
    }
    return DeviceMarkerIcon(android.graphics.drawable.BitmapDrawable(context.resources, bitmap), 0.5f, r / height)
}

/** The Home Point square's side (ISSUE-NOV17.7-O104). */
internal const val HOME_MARKER_SIZE_DP = 10

/** A green square, so a Home Point cannot be mistaken for the tracker's dot or an OUT dot. */
internal fun homeMarkerIcon(context: android.content.Context): android.graphics.drawable.Drawable =
    android.graphics.drawable.ShapeDrawable(android.graphics.drawable.shapes.RectShape()).apply {
        val sizePx = (HOME_MARKER_SIZE_DP * context.resources.displayMetrics.density).toInt()
        paint.color = com.jd.core.ui.SensorGreen.toArgb()
        intrinsicWidth = sizePx
        intrinsicHeight = sizePx
    }
