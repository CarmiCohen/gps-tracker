package com.jd.core.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.materialIcon
import androidx.compose.material.icons.materialPath
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jd.core.shared.ViewPeriod
import com.jd.core.shared.ConnectionStrip
import com.jd.core.shared.LinkPoint
import com.jd.core.shared.GraphLine
import com.jd.core.shared.GraphPanel
import com.jd.core.shared.GraphScreenState
import com.jd.core.shared.GraphSpan
import com.jd.core.shared.ServiceStop
import com.jd.core.shared.GraphTone
import com.jd.core.shared.SitGraphState
import com.jd.core.shared.SittingPanel
import com.jd.core.shared.SeatGraphState
import com.jd.core.shared.durationText
import com.jd.core.shared.graphTicks
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The menu's Graphs screen of both apps (ISSUE-NOV10.8-O84 part 3): each section's graphs over the chosen [period],
 * built by core-shared (`sensorGraphScreen`, `monitorGraphScreen`). A gap in a line is a time without samples; where
 * the Sensor's service was stopped its graphs are shaded gray and the stops are listed with their reasons
 * (ISSUE-NOV15.6-O100 part 3), so a remaining gap means the Monitor did not receive those samples yet. On a Monitor the
 * times it did not run itself are brown in the connection strip and shaded brown in every graph (ISSUE-DEC6.3-O207). A limit line is
 * dashed red, and the battery's green background marks charging. Opened from an event, the period is centred on the
 * event's time, marked by a dashed white line, and [onNow] returns to the period ending now (part 4). When wider than
 * tall the header, periods, notes and service stops form a side column beside the graphs, as in the Events list
 * (ISSUE-NOV25.25-O161).
 */
@Composable
fun GraphsOverlay(
    title: String,
    state: GraphScreenState,
    period: ViewPeriod,
    onPeriod: (ViewPeriod) -> Unit,
    onClose: () -> Unit,
    onNow: () -> Unit = {}
) {
    // A period centred on an older event needs its date as well.
    val withDate = period.durationMs >= DAY_MS || state.focusMs != null
    val timeFormat = remember(withDate) { SimpleDateFormat(if (withDate) "dd/MM HH:mm" else "HH:mm", Locale.getDefault()) }
    // Ticks and their labels on the time axis (ISSUE-NOV25.17-O143): clock times, days on 7 d.
    val ticks = remember(period, state.startMs, state.endMs) { graphTicks(period, state.startMs, state.endMs) }
    val tickFormat = remember(period) {
        val pattern = when (period) {
            ViewPeriod.WEEK -> "dd/MM"
            ViewPeriod.MINUTE -> "HH:mm:ss"
            else -> "HH:mm"
        }
        SimpleDateFormat(pattern, Locale.getDefault())
    }
    val tickLabels = remember(ticks, tickFormat) { ticks.map { it.fraction to tickFormat.format(Date(it.timeMs)) } }
    val texts = rememberTexts()
    val notes = @Composable {
        state.focusMs?.let {
            Text(
                stringResource(R.string.graphs_around_event, SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault()).format(Date(it))),
                color = Color.White,
                fontSize = 11.sp,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        state.noteText?.let { Text(it.display(texts), color = BrandGold, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp)) }
        ServiceStopList(state.serviceStops, texts) { timeFormat.format(Date(it)) }
        if (state.monitorOffMs > 0) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Legend(stringResource(R.string.graphs_monitor_off_period, durationText(state.monitorOffMs)), MONITOR_OFF_COLOR)
            }
        }
    }
    // The screen follows the app's direction, each text its own letters' (a summary of numbers reads left to right on
    // a right-to-left screen); the graphs' time axis runs left to right in either (ISSUE-NOV25.22-O152).
    Surface(modifier = Modifier.fillMaxSize(), color = Slate900, contentColor = Color.White) {
        ProvideTextStyle(LocalTextStyle.current.copy(textDirection = TextDirection.Content)) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 4.dp)) {
                if (maxWidth > maxHeight) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        Column(
                            modifier = Modifier.width(SIDE_COLUMN_WIDTH).fillMaxHeight().verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            OverlayHeader(title = title, color = MonitorPurple, onClose = onClose, fontSize = 18.sp)
                            ViewPeriod.entries.chunked(2).forEach { pair ->
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    pair.forEach { option ->
                                        EventChip(option.label, isOn = option == period, modifier = Modifier.weight(1f), onClick = { onPeriod(option) })
                                    }
                                }
                            }
                            if (state.focusMs != null) {
                                EventChip(stringResource(R.string.graphs_now), isOn = false, modifier = Modifier.fillMaxWidth(), onClick = onNow)
                            }
                            notes()
                        }
                        Spacer(Modifier.width(8.dp))
                        GraphList(state, tickLabels, texts, Modifier.weight(1f).fillMaxHeight())
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        OverlayHeader(title = title, color = MonitorPurple, onClose = onClose, fontSize = 18.sp)
                        // Six periods: scrolls sideways where the phone is too narrow for them.
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            ViewPeriod.entries.forEach { option ->
                                EventChip(option.label, isOn = option == period, onClick = { onPeriod(option) })
                            }
                            if (state.focusMs != null) {
                                Spacer(Modifier.width(6.dp))
                                EventChip(stringResource(R.string.graphs_now), isOn = false, onClick = onNow)
                            }
                        }
                        notes()
                        GraphList(state, tickLabels, texts, Modifier.weight(1f).fillMaxWidth())
                    }
                }
            }
        }
    }
}

/** The connection strip, Sitting, Distance from home points, then each section's panels, scrolling (ISSUE-NOV30.1-O180). */
@Composable
private fun GraphList(state: GraphScreenState, tickLabels: List<Pair<Float, String>>, texts: Texts, modifier: Modifier) {
    LazyColumn(modifier = modifier) {
        state.connectionStrip?.let { strip ->
            item(key = "connection-strip") { ConnectionStripView(strip, state.monitorOffSpans, state.focusFraction, tickLabels, texts) }
        }
        state.sitting?.let { sitting ->
            item(key = "sitting") { SittingPanelView(sitting, state.sensorStoppedSpans, state.monitorOffSpans, state.focusFraction, tickLabels, texts) }
        }
        state.homeDistance?.let { panel ->
            item(key = "home-distance") { GraphPanelView(panel, state.sensorStoppedSpans, state.monitorOffSpans, state.focusFraction, tickLabels, texts) }
        }
        state.sections.forEach { section ->
            item(key = "section-${section.title}") {
                Text(
                    section.titleText.display(texts),
                    color = MonitorPurple,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 10.dp, bottom = 2.dp)
                )
            }
            items(section.panels, key = { "${section.title}-${it.title}" }) { panel ->
                GraphPanelView(panel, section.stoppedSpans, state.monitorOffSpans, state.focusFraction, tickLabels, texts)
            }
        }
    }
}

/** The Sensor's service stops of the period, newest first, at most [MAX_STOPS_LISTED] (ISSUE-NOV15.6-O100 part 3). */
@Composable
private fun ServiceStopList(stops: List<ServiceStop>, texts: Texts, timeText: (Long) -> String) {
    if (stops.isEmpty()) return
    Column(modifier = Modifier.padding(top = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Legend(if (stops.size == 1) stringResource(R.string.graphs_stopped_once) else stringResource(R.string.graphs_stopped_times, stops.size), STOPPED_COLOR)
        }
        stops.takeLast(MAX_STOPS_LISTED).reversed().forEach {
            Text(it.describeText(timeText).display(texts), color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp, modifier = Modifier.padding(start = 11.dp))
        }
    }
}

/**
 * The Monitor-to-Sensor connection (ISSUE-NOV25.22-O146): one bar, green where both were connected, red where not or
 * only partly, brown where the Monitor did not run (ISSUE-DEC6.3-O207), empty where not known; with the graphs' time
 * ticks.
 */
@Composable
private fun ConnectionStripView(
    strip: ConnectionStrip,
    monitorOffSpans: List<GraphSpan>,
    focusFraction: Float?,
    tickLabels: List<Pair<Float, String>>,
    texts: Texts
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 3.dp)
            .background(Color.White.copy(alpha = 0.03f), RoundedCornerShape(6.dp))
            .padding(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.graphs_connection), fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(8.dp))
            Text(strip.summaryText.display(texts), color = Slate500, fontSize = 11.sp, modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 2.dp)) {
            Legend(stringResource(R.string.graphs_connected), StatusGreen)
            Legend(stringResource(R.string.graphs_not_connected), Rose500)
            if (monitorOffSpans.isNotEmpty()) Legend(stringResource(R.string.graphs_monitor_off), MONITOR_OFF_COLOR)
        }
        TimeAxis {
            Canvas(modifier = Modifier.fillMaxWidth().height(STRIP_HEIGHT)) {
                drawRect(Color.White.copy(alpha = 0.06f))
                val step = if (strip.points.isEmpty()) 0f else size.width / strip.points.size
                strip.points.forEachIndexed { index, point ->
                    val color = when (point) {
                        LinkPoint.CONNECTED -> StatusGreen
                        LinkPoint.NOT_CONNECTED -> Rose500
                        null -> return@forEachIndexed
                    }
                    // A hair wider than a point, so neighbours join without seams.
                    drawRect(color, topLeft = Offset(index * step, 0f), size = Size(step + 0.5f, size.height))
                }
                drawSpans(monitorOffSpans, MONITOR_OFF_COLOR)
                drawTicks(tickLabels)
                focusFraction?.let { drawFocus(it) }
            }
            TickLabels(tickLabels)
        }
    }
}

/** A graph's scale and time axis: left to right also on a right-to-left screen, the oldest time at the left. */
@Composable
private fun TimeAxis(content: @Composable ColumnScope.() -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

/**
 * The Sitting panel (ISSUE-NOV30.1-O180): a strip of the seat at each point above the breathing band across the
 * gravity and its dashed limit, with a line where each sitting period began and ended.
 */
@Composable
private fun SittingPanelView(
    sitting: SittingPanel,
    stoppedSpans: List<GraphSpan>,
    monitorOffSpans: List<GraphSpan>,
    focusFraction: Float?,
    tickLabels: List<Pair<Float, String>>,
    texts: Texts
) {
    GraphPanelView(
        panel = sitting.breath,
        stoppedSpans = stoppedSpans,
        monitorOffSpans = monitorOffSpans,
        focusFraction = focusFraction,
        tickLabels = tickLabels,
        texts = texts,
        summary = sitting.summaryText.display(texts),
        extraLegend = SitGraphState.entries.map { stringResource(it.label) to sitColor(it) } +
            listOf(stringResource(R.string.graphs_sit_begins) to SIT_START_COLOR, stringResource(R.string.graphs_sit_ends) to SIT_END_COLOR) +
            if (sitting.hasDecoder) SeatGraphState.entries.map { stringResource(it.label) to seatColor(it) } else emptyList(),
        // The seat decoder's strip under the fixed rules' (ISSUE-DEC1.6-O188), its sits and stand-ups marked in it.
        strip2 = if (!sitting.hasDecoder) null else {
            {
                drawRect(Color.White.copy(alpha = 0.06f))
                val step = size.width / sitting.decoder.size
                sitting.decoder.forEachIndexed { index, state ->
                    if (state != null) drawRect(seatColor(state), topLeft = Offset(index * step, 0f), size = Size(step + 0.5f, size.height))
                }
                drawSpans(stoppedSpans, STOPPED_COLOR)
                drawMarks(sitting.decoderSits, SIT_START_COLOR)
                drawMarks(sitting.decoderStandUps, SIT_END_COLOR)
            }
        },
        strip = {
            drawRect(Color.White.copy(alpha = 0.06f))
            val step = if (sitting.states.isEmpty()) 0f else size.width / sitting.states.size
            sitting.states.forEachIndexed { index, state ->
                if (state != null) drawRect(sitColor(state), topLeft = Offset(index * step, 0f), size = Size(step + 0.5f, size.height))
            }
            drawSpans(stoppedSpans, STOPPED_COLOR)
            drawSpans(monitorOffSpans, MONITOR_OFF_COLOR)
        },
        overlay = {
            drawMarks(sitting.starts, SIT_START_COLOR)
            drawMarks(sitting.ends, SIT_END_COLOR)
        }
    )
}

private val SitGraphState.label: Int
    get() = when (this) {
        SitGraphState.EMPTY -> R.string.graphs_sit_empty
        SitGraphState.UNCONFIRMED -> R.string.graphs_sit_unconfirmed
        SitGraphState.CONFIRMED -> R.string.graphs_sit_confirmed
        SitGraphState.MOVING -> R.string.graphs_sit_moving
    }

private val SeatGraphState.label: Int
    get() = when (this) {
        SeatGraphState.UNKNOWN -> R.string.graphs_seat_unknown
        SeatGraphState.EMPTY -> R.string.graphs_seat_empty
        SeatGraphState.OCCUPIED -> R.string.graphs_seat_occupied
        SeatGraphState.MOVED -> R.string.graphs_seat_moved
    }

private fun seatColor(state: SeatGraphState): Color = when (state) {
    SeatGraphState.UNKNOWN -> Color.White.copy(alpha = 0.2f)
    SeatGraphState.EMPTY -> Slate500.copy(alpha = 0.4f)
    SeatGraphState.OCCUPIED -> StatusGreen
    SeatGraphState.MOVED -> Rose500
}

private fun sitColor(state: SitGraphState): Color = when (state) {
    SitGraphState.EMPTY -> Slate500.copy(alpha = 0.4f)
    SitGraphState.UNCONFIRMED -> BrandGold
    SitGraphState.CONFIRMED -> StatusGreen
    SitGraphState.MOVING -> InfoBlue
}

/** A vertical line at the middle of each point that is on. */
private fun DrawScope.drawMarks(points: List<Boolean>, color: Color) {
    if (points.isEmpty()) return
    val step = size.width / points.size
    points.forEachIndexed { index, isOn ->
        if (isOn) {
            val x = (index + 0.5f) * step
            drawLine(color, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2.dp.toPx())
        }
    }
}

@Composable
private fun GraphPanelView(
    panel: GraphPanel,
    stoppedSpans: List<GraphSpan>,
    monitorOffSpans: List<GraphSpan>,
    focusFraction: Float?,
    tickLabels: List<Pair<Float, String>>,
    texts: Texts,
    summary: String = panel.summaryText.display(texts),
    extraLegend: List<Pair<String, Color>> = emptyList(),
    /** Drawn in a thin strip above the graph, when given. */
    strip: (DrawScope.() -> Unit)? = null,
    /** A second strip under [strip], when given. */
    strip2: (DrawScope.() -> Unit)? = null,
    /** Drawn over the graph's lines. */
    overlay: DrawScope.() -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .background(Color.White.copy(alpha = 0.03f), RoundedCornerShape(6.dp))
            .padding(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(panel.titleText.display(texts) + if (panel.unit.isEmpty()) "" else " (${panel.unit})", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(8.dp))
            Text(summary, color = Slate500, fontSize = 11.sp, modifier = Modifier.weight(1f))
        }
        if (panel.lines.size > 1 || panel.band.isNotEmpty() || extraLegend.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 2.dp)) {
                panel.lines.forEach { Legend(it.labelText.display(texts), toneColor(it.tone)) }
                if (panel.band.isNotEmpty()) Legend(panel.bandLabelText?.display(texts).orEmpty(), BAND_COLOR)
                extraLegend.forEach { (label, color) -> Legend(label, color) }
            }
        }
        TimeAxis {
            Row {
                Column {
                    if (strip != null) Spacer(Modifier.height(STRIP_HEIGHT + STRIP_GAP))
                    if (strip2 != null) Spacer(Modifier.height(STRIP_HEIGHT + STRIP_GAP))
                    Column(modifier = Modifier.height(GRAPH_HEIGHT), verticalArrangement = Arrangement.SpaceBetween) {
                        // Three equal labels spaced between: the middle one sits at the middle grid line (ISSUE-NOV25.22-O144).
                        Text(axisText(panel.maxY), color = Slate500, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                        Text(axisText(panel.midY), color = Slate500, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                        Text(axisText(panel.minY), color = Slate500, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                    }
                }
                Spacer(Modifier.width(4.dp))
                Column(modifier = Modifier.weight(1f)) {
                    if (strip != null) {
                        Canvas(modifier = Modifier.fillMaxWidth().height(STRIP_HEIGHT), onDraw = strip)
                        Spacer(Modifier.height(STRIP_GAP))
                    }
                    if (strip2 != null) {
                        Canvas(modifier = Modifier.fillMaxWidth().height(STRIP_HEIGHT), onDraw = strip2)
                        Spacer(Modifier.height(STRIP_GAP))
                    }
                    Box(modifier = Modifier.fillMaxWidth().height(GRAPH_HEIGHT)) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawSpans(stoppedSpans, STOPPED_COLOR.copy(alpha = 0.3f))
                            drawSpans(monitorOffSpans, MONITOR_OFF_COLOR.copy(alpha = 0.3f))
                            drawTicks(tickLabels)
                            drawPanel(panel)
                            overlay()
                            focusFraction?.let { drawFocus(it) }
                        }
                        if (!panel.hasData) {
                            Text(stringResource(R.string.graphs_no_data), color = Slate500, fontSize = 11.sp, modifier = Modifier.align(Alignment.Center))
                        }
                    }
                    TickLabels(tickLabels)
                }
            }
        }
    }
}

/**
 * Each tick's label centred under it, kept inside the graph; a label closer than [TICK_LABEL_GAP] to the previous one
 * is left out (ISSUE-NOV26.29-O165: 4 px let `21:10` and `21:20` touch at the right edge with the S21FE's large font).
 */
@Composable
private fun TickLabels(labels: List<Pair<Float, String>>) {
    Layout(
        content = { labels.forEach { Text(it.second, color = Slate500, fontSize = 9.sp, maxLines = 1, softWrap = false) } },
        modifier = Modifier.fillMaxWidth()
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        val width = constraints.maxWidth
        val height = placeables.maxOfOrNull { it.height } ?: 0
        val positions = tickLabelPositions(labels.map { it.first }, placeables.map { it.width }, width, TICK_LABEL_GAP.roundToPx())
        layout(width, height) {
            placeables.forEachIndexed { index, placeable -> positions[index]?.let { placeable.place(it, 0) } }
        }
    }
}

/**
 * The x of each tick label of [widths], centred at its fraction of [width] and kept inside it, or null for a label
 * that would come closer than [gap] to the previous one shown (ISSUE-NOV26.29-O165).
 */
internal fun tickLabelPositions(fractions: List<Float>, widths: List<Int>, width: Int, gap: Int): List<Int?> {
    var nextFreeX = 0
    return fractions.indices.map { index ->
        val labelWidth = widths[index]
        val x = (fractions[index] * width - labelWidth / 2f).toInt().coerceIn(0, maxOf(0, width - labelWidth))
        if (x >= nextFreeX) {
            nextFreeX = x + labelWidth + gap
            x
        } else {
            null
        }
    }
}

/** A faint vertical line at each tick, with a short mark at the bottom. */
private fun DrawScope.drawTicks(labels: List<Pair<Float, String>>) {
    val mark = 4.dp.toPx()
    labels.forEach { (fraction, _) ->
        val x = fraction * size.width
        drawLine(Color.White.copy(alpha = 0.06f), Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
        drawLine(Color.White.copy(alpha = 0.4f), Offset(x, size.height - mark), Offset(x, size.height), strokeWidth = 1f)
    }
}

@Composable
private fun Legend(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Spacer(Modifier.width(3.dp))
        Text(label, color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp)
    }
}

private fun DrawScope.drawPanel(panel: GraphPanel) {
    val count = panel.lines.firstOrNull()?.points?.size ?: return
    if (count == 0) return
    val step = size.width / count
    // Charging: a shaded strip behind each charging point.
    panel.band.forEachIndexed { index, isOn ->
        if (isOn) drawRect(BAND_COLOR.copy(alpha = 0.18f), topLeft = Offset(index * step, 0f), size = Size(step, size.height))
    }
    // Top, middle and bottom grid lines.
    listOf(0f, size.height / 2f, size.height).forEach { y ->
        drawLine(Color.White.copy(alpha = 0.08f), Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
    }
    val range = panel.maxY - panel.minY
    fun y(value: Float) = size.height - (value - panel.minY) / range * size.height
    panel.lines.forEach { line -> drawGraphLine(line, step, ::y) }
}

/** Times shaded in [color] (a Sensor service stop, the Monitor off); at least a pixel wide, so a short one in a week shows. */
private fun DrawScope.drawSpans(spans: List<GraphSpan>, color: Color) {
    spans.forEach { span ->
        val left = span.start * size.width
        drawRect(color, topLeft = Offset(left, 0f), size = Size(maxOf(1f, (span.end - span.start) * size.width), size.height))
    }
}

/** The time of the event the Graphs were opened from (ISSUE-NOV15.6-O100 part 4). */
private fun DrawScope.drawFocus(fraction: Float) {
    val x = fraction * size.width
    drawLine(
        Color.White.copy(alpha = 0.7f),
        Offset(x, 0f),
        Offset(x, size.height),
        strokeWidth = 1.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f))
    )
}

private fun DrawScope.drawGraphLine(line: GraphLine, step: Float, y: (Float) -> Float) {
    val color = toneColor(line.tone)
    val path = Path()
    var isDrawing = false
    line.points.forEachIndexed { index, value ->
        if (value == null) {
            isDrawing = false
            return@forEachIndexed
        }
        val x = (index + 0.5f) * step
        val isAlone = line.points.getOrNull(index - 1) == null && line.points.getOrNull(index + 1) == null
        if (isAlone) drawCircle(color, radius = 2.dp.toPx(), center = Offset(x, y(value)))
        if (isDrawing) path.lineTo(x, y(value)) else path.moveTo(x, y(value))
        isDrawing = true
    }
    drawPath(
        path,
        color,
        style = Stroke(
            width = 1.5.dp.toPx(),
            pathEffect = if (line.tone == GraphTone.LIMIT) PathEffect.dashPathEffect(floatArrayOf(8f, 6f)) else null
        )
    )
}

internal fun toneColor(tone: GraphTone): Color = when (tone) {
    GraphTone.MAIN -> MonitorPurple
    GraphTone.SECOND -> Color(0xFF60A5FA) // light blue: far from the purple main line (ISSUE-NOV19.2-O123)
    GraphTone.LIMIT -> Rose500
}

private fun axisText(value: Float): String =
    when {
        value == value.toLong().toFloat() || kotlin.math.abs(value) >= 100f -> value.toLong().toString()
        kotlin.math.abs(value) >= 1f -> "%.1f".format(Locale.US, value)
        else -> "%.2f".format(Locale.US, value)
    }

/** The menu's Graphs button: Material's "show chart" line, which the core icon set lacks. */
val GraphsIcon: ImageVector = materialIcon(name = "Filled.ShowChart") {
    materialPath {
        moveTo(3.5f, 18.49f)
        lineToRelative(6.0f, -6.01f)
        lineToRelative(4.0f, 4.0f)
        lineTo(22.0f, 6.92f)
        lineToRelative(-1.41f, -1.41f)
        lineToRelative(-7.09f, 7.97f)
        lineToRelative(-4.0f, -4.0f)
        lineTo(2.0f, 16.99f)
        close()
    }
}

private val GRAPH_HEIGHT = 80.dp
private val STRIP_HEIGHT = 10.dp
private val STRIP_GAP = 2.dp
private val SIT_START_COLOR = StatusYellow
private val SIT_END_COLOR = StatusOrange

/** The least room between two tick labels (ISSUE-NOV26.29-O165). */
private val TICK_LABEL_GAP = 8.dp
private val BAND_COLOR = StatusGreen
private val STOPPED_COLOR = Slate500

/** The Monitor not running, the same brown in the strip and every graph (ISSUE-DEC6.3-O207); no line or band uses it. */
internal val MONITOR_OFF_COLOR = GraphsBrown
private const val MAX_STOPS_LISTED = 3
private const val DAY_MS = 24 * 3_600_000L
