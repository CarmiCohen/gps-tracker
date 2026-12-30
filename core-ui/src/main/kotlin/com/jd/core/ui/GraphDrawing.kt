package com.jd.core.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jd.core.shared.GraphLine
import com.jd.core.shared.GraphPanel
import com.jd.core.shared.GraphSpan
import com.jd.core.shared.GraphTone

// The Graphs screen's drawing: lines, bands, shadings, ticks and marks, and the colours of its phones
// (ISSUE-DEC27.16-O352 (19)).

internal fun DrawScope.drawPanel(panel: GraphPanel, appColor: Color) {
    val count = panel.lines.firstOrNull()?.points?.size ?: return
    if (count == 0) return
    val step = size.width / count
    // Charging: a shaded strip behind each charging point; several bands (both phones, ISSUE-DEC22.7-O266) share the
    // height, one above the other without a gap, in the order of their legend.
    val bandHeight = if (panel.bands.isEmpty()) 0f else size.height / panel.bands.size
    panel.bands.forEachIndexed { row, band ->
        val color = bandColor(band.tone).copy(alpha = BAND_ALPHA)
        band.points.forEachIndexed { index, isOn ->
            if (isOn) drawRect(color, topLeft = Offset(index * step, row * bandHeight), size = Size(step, bandHeight))
        }
    }
    // A grid line at each scale label.
    panel.ticks.forEach { tick ->
        val y = tickY(panel.minY, panel.maxY, tick, size.height)
        drawLine(Color.White.copy(alpha = 0.08f), Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
    }
    val range = panel.maxY - panel.minY
    // Lines kept inside the graph by half the widest stroke, so a value at the top or bottom shows its full width.
    val isBoth = isBothPhones(panel.lines.map { it.tone })
    val inset = (panel.lines.maxOfOrNull { graphLineWidth(it.tone, isBoth).toPx() } ?: 0f) / 2f
    fun y(value: Float) = size.height - inset - (value - panel.minY) / range * (size.height - 2 * inset)
    panel.lines.forEach { line -> drawGraphLine(line, toneColor(line.tone, appColor), graphLineWidth(line.tone, isBoth).toPx(), step, panel.maxY, ::y) }
}

/** The height of [value] in a graph [height] high, its scale [minY]..[maxY], from the top. */
internal fun tickY(minY: Float, maxY: Float, value: Float, height: Float): Float =
    height - (value - minY) / (maxY - minY) * height

/** A faint vertical line at each tick, with a short mark at the bottom. */
internal fun DrawScope.drawTicks(labels: List<Pair<Float, String>>) {
    val mark = 4.dp.toPx()
    labels.forEach { (fraction, _) ->
        val x = fraction * size.width
        drawLine(Color.White.copy(alpha = 0.06f), Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
        drawLine(Color.White.copy(alpha = 0.4f), Offset(x, size.height - mark), Offset(x, size.height), strokeWidth = 1f)
    }
}

/** A vertical line at the middle of each point that is on. */
internal fun DrawScope.drawMarks(points: List<Boolean>, color: Color) {
    if (points.isEmpty()) return
    val step = size.width / points.size
    points.forEachIndexed { index, isOn ->
        if (isOn) {
            val x = (index + 0.5f) * step
            drawLine(color, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2.dp.toPx())
        }
    }
}

/** Times shaded in [color] (a Sensor service stop, the Monitor off); at least a pixel wide, so a short one in a week shows. */
internal fun DrawScope.drawSpans(spans: List<GraphSpan>, color: Color) {
    spans.forEach { span ->
        val left = span.start * size.width
        drawRect(color, topLeft = Offset(left, 0f), size = Size(maxOf(1f, (span.end - span.start) * size.width), size.height))
    }
}

/** Times striped in [color] (the Monitor off, ISSUE-DEC22.7-O265); a span too narrow for a stripe still shows a pixel. */
internal fun DrawScope.drawHatch(spans: List<GraphSpan>, color: Color) {
    val gap = HATCH_GAP.toPx()
    val stroke = 1.dp.toPx()
    spans.forEach { span ->
        val left = span.start * size.width
        val right = left + maxOf(1f, (span.end - span.start) * size.width)
        drawRect(color.copy(alpha = color.alpha * 0.25f), topLeft = Offset(left, 0f), size = Size(right - left, size.height))
        clipRect(left = left, right = right) {
            hatchLineStarts(left, right, size.height, gap).forEach { x ->
                drawLine(color, Offset(x, size.height), Offset(x + size.height, 0f), strokeWidth = stroke)
            }
        }
    }
}

/** The bottom x of each 45-degree stripe crossing [left] to [right] at a height of [height], [gap] apart. */
internal fun hatchLineStarts(left: Float, right: Float, height: Float, gap: Float): List<Float> =
    generateSequence(left - height) { it + gap }.takeWhile { it < right }.toList()

/** The time of the event the Graphs were opened from (ISSUE-NOV15.6-O100 part 4). */
internal fun DrawScope.drawFocus(fraction: Float) {
    val x = fraction * size.width
    drawLine(
        Color.White.copy(alpha = 0.7f),
        Offset(x, 0f),
        Offset(x, size.height),
        strokeWidth = 1.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f))
    )
}

/** The cursor (ISSUE-DEC23.7-O276): gold and with longer dashes than the event's white line. */
internal fun DrawScope.drawCursor(fraction: Float) {
    val x = fraction * size.width
    val dash = 5.dp.toPx()
    drawLine(
        CURSOR_COLOR,
        Offset(x, 0f),
        Offset(x, size.height),
        strokeWidth = 1.5.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash * 0.6f))
    )
}

/** A piece of a line between two neighbouring points; [isAbove]: one of them is above the scale's top. */
internal data class GraphSegment(val from: Int, val to: Int, val isAbove: Boolean)

/** The pieces between neighbouring points of [points]; a gap (null) breaks the line. */
internal fun graphSegments(points: List<Float?>, top: Float): List<GraphSegment> =
    (1 until points.size).mapNotNull { index ->
        val previous = points[index - 1] ?: return@mapNotNull null
        val value = points[index] ?: return@mapNotNull null
        GraphSegment(index - 1, index, previous > top || value > top)
    }

/**
 * A point above [top] (a spike above the usual values, ISSUE-DEC22.10-O267) is drawn on the top edge, the pieces
 * reaching it dashed. A limit line is dashed throughout.
 */
private fun DrawScope.drawGraphLine(line: GraphLine, color: Color, width: Float, step: Float, top: Float, y: (Float) -> Float) {
    val solid = Path()
    val dashed = Path()
    fun point(index: Int) = Offset((index + 0.5f) * step, y(minOf(line.points[index]!!, top)))
    line.points.forEachIndexed { index, value ->
        val isAlone = line.points.getOrNull(index - 1) == null && line.points.getOrNull(index + 1) == null
        if (value != null && isAlone) drawCircle(color, radius = 2.dp.toPx(), center = point(index))
    }
    // Neighbouring pieces of one kind continue one contour, so the dashes run on instead of restarting each point.
    var solidEnd = -1
    var dashedEnd = -1
    graphSegments(line.points, top).forEach { segment ->
        val isDashed = segment.isAbove || line.tone == GraphTone.LIMIT
        val path = if (isDashed) dashed else solid
        if ((if (isDashed) dashedEnd else solidEnd) != segment.from) path.moveTo(point(segment.from).x, point(segment.from).y)
        path.lineTo(point(segment.to).x, point(segment.to).y)
        if (isDashed) dashedEnd = segment.to else solidEnd = segment.to
    }
    drawPath(solid, color, style = Stroke(width = width))
    drawPath(dashed, color, style = Stroke(width = width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))))
}

/**
 * A section's title in the colour of the phone its graphs show (ISSUE-DEC24.2-O291): the Sensor's green, the Monitor's
 * purple, a graph of the app's own phone alone in [appColor]; white for a section of both phones.
 */
internal fun sectionColor(tones: List<GraphTone>, appColor: Color): Color {
    val phones = tones.mapNotNull { tone ->
        when (tone) {
            GraphTone.SENSOR -> SensorGreen
            GraphTone.MONITOR -> MonitorPurple
            GraphTone.MAIN -> appColor
            GraphTone.SECOND, GraphTone.LIMIT -> null
        }
    }.toSet()
    return phones.singleOrNull() ?: Color.White
}

/** [appColor]: a graph of the app's own phone alone draws its main line in that phone's colour (ISSUE-DEC24.2-O291). */
internal fun toneColor(tone: GraphTone, appColor: Color): Color = when (tone) {
    GraphTone.MAIN -> appColor
    GraphTone.SECOND -> Color(0xFF60A5FA) // light blue: far from both phones' colours (ISSUE-NOV19.2-O123)
    GraphTone.LIMIT -> Rose500
    GraphTone.SENSOR -> SensorGreen
    GraphTone.MONITOR -> MonitorPurple
}

/**
 * The Sensor's line in a graph of both phones is wider, drawn first: where both phones have the same value (both links
 * up all the time) its green shows on both sides of the Monitor's purple (ISSUE-DEC22.7-O266). A graph of one phone,
 * its main line in that phone's colour, keeps thin lines.
 */
internal fun graphLineWidth(tone: GraphTone, isBothPhones: Boolean): Dp = when {
    !isBothPhones -> 1.5.dp
    tone == GraphTone.SENSOR -> 7.dp
    tone == GraphTone.MONITOR -> 3.dp
    else -> 1.5.dp
}

/** A graph holding a line of each phone (ISSUE-DEC22.7-O266). */
internal fun isBothPhones(tones: List<GraphTone>): Boolean = GraphTone.SENSOR in tones && GraphTone.MONITOR in tones

/** A band in its phone's colour in a graph of both phones (ISSUE-DEC22.7-O266), otherwise the charging green. */
internal fun bandColor(tone: GraphTone): Color = when (tone) {
    GraphTone.SENSOR -> SensorGreen
    GraphTone.MONITOR -> MonitorPurple
    else -> BAND_COLOR
}

internal val CURSOR_COLOR = BrandGold
internal val STOPPED_COLOR = Slate500

/**
 * The Monitor not running, the same light stripes in the strip and every graph (ISSUE-DEC6.3-O207, ISSUE-DEC22.7-O265):
 * without a hue, so no line, band or strip colour is taken for it.
 */
internal val MONITOR_OFF_COLOR = Color(0xFFE2E8F0)
private val BAND_COLOR = StatusGreen
private const val BAND_ALPHA = 0.18f
private val HATCH_GAP = 5.dp
