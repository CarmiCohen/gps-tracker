package com.jd.core.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jd.core.shared.ConnectionStrip
import com.jd.core.shared.GraphListEntry
import com.jd.core.shared.GraphPanel
import com.jd.core.shared.GraphScreenState
import com.jd.core.shared.GraphSpan
import com.jd.core.shared.LinkPoint
import com.jd.core.shared.axisLabel
import kotlin.math.roundToInt

// The Graphs screen's panels: the scrolling list, the connection strip and each graph with its scale, time labels,
// legend and cursor readout; the Sitting panel in `GraphSitting.kt` (ISSUE-DEC27.16-O352 (19)).

/**
 * The sections in [GraphScreenState.listEntries]' order, scrolling: connection first, sitting and the rows last
 * (ISSUE-JAN2.6-O395).
 * [isKeyShown]: the Summary button is on, so the seat strip's colour key shows too (ISSUE-DEC22.10-O267). In the
 * compact view (ISSUE-DEC23.7-O276) without section titles, the time labels once under the list.
 */
@Composable
internal fun GraphList(state: GraphScreenState, tickLabels: List<Pair<Float, String>>, texts: Texts, isKeyShown: Boolean, frame: GraphFrame, modifier: Modifier) {
    // Composed after the header, so Back leaves the compact view before it closes the page.
    BackHandler(enabled = frame.isCompact, onBack = frame.onDetails)
    val appColor = LocalAppColor.current
    Column(modifier = modifier.timeWindowInput(frame)) {
        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
            state.listEntries().forEach { entry ->
                when (entry) {
                    is GraphListEntry.Heading -> if (!frame.isCompact) {
                        val section = entry.section
                        item(key = "section-${section.title}") {
                            Text(
                                section.titleText.display(texts),
                                color = sectionColor(section.panels.flatMap { panel -> panel.lines.map { it.tone } }, appColor),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 10.dp, bottom = 2.dp)
                            )
                        }
                    }
                    is GraphListEntry.Strip -> item(key = "connection-strip") {
                        ConnectionStripView(entry.strip, state.monitorOffSpans, state.focusFraction, tickLabels, texts, frame)
                    }
                    is GraphListEntry.HomeDistance -> item(key = "home-distance") {
                        GraphPanelView(entry.panel, state.sensorStoppedSpans, state.monitorOffSpans, state.focusFraction, tickLabels, texts, frame)
                    }
                    is GraphListEntry.Sitting -> item(key = "sitting") {
                        SittingPanelView(entry.panel, state.sensorStoppedSpans, state.monitorOffSpans, state.focusFraction, tickLabels, texts, isKeyShown, frame)
                    }
                    is GraphListEntry.Panel -> item(key = "${entry.section.title}-${entry.panel.title}") {
                        GraphPanelView(entry.panel, entry.section.stoppedSpans, state.monitorOffSpans, state.focusFraction, tickLabels, texts, frame)
                    }
                }
            }
        }
        if (frame.isCompact) {
            TimeAxis {
                Row(modifier = Modifier.padding(horizontal = COMPACT_PADDING)) {
                    Spacer(Modifier.width(frame.axisWidth + AXIS_GAP))
                    Box(modifier = Modifier.weight(1f)) { TickLabels(tickLabels) }
                }
            }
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
    texts: Texts,
    frame: GraphFrame
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = if (frame.isCompact) COMPACT_GAP else 6.dp, bottom = if (frame.isCompact) COMPACT_GAP else 3.dp)
            .background(Color.White.copy(alpha = 0.03f), RoundedCornerShape(6.dp))
            .padding(if (frame.isCompact) COMPACT_PADDING else PANEL_PADDING)
    ) {
        if (!frame.isCompact) {
            PanelHeader(stringResource(R.string.graphs_connection), strip.summaryText.display(texts))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 2.dp)) {
                Legend(stringResource(R.string.graphs_connected), StatusGreen)
                Legend(stringResource(R.string.graphs_not_connected), Rose500)
                if (monitorOffSpans.isNotEmpty()) ShadingLegend(stringResource(R.string.graphs_monitor_off), Shading.MONITOR_OFF)
            }
        }
        // Under the graphs' plots, past their scale column, so the cursor crosses all at one time (ISSUE-DEC23.7-O276).
        TimeAxis {
            Row {
                Spacer(Modifier.width(frame.axisWidth + AXIS_GAP))
                Column(modifier = Modifier.weight(1f).cursorInput(frame)) {
                    // In the compact view its title sits inside the strip, which grows to the text where a large font needs it.
                    Box(modifier = Modifier.fillMaxWidth().heightIn(min = STRIP_HEIGHT)) {
                        Canvas(modifier = Modifier.matchParentSize()) {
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
                            // The link is not known while the Monitor was off: its points are covered.
                            drawSpans(monitorOffSpans, Slate900)
                            drawHatch(monitorOffSpans, MONITOR_OFF_COLOR)
                            drawTicks(tickLabels)
                            focusFraction?.let { drawFocus(it) }
                            frame.cursorFraction?.let { drawCursor(it) }
                        }
                        if (frame.isCompact) {
                            Text(
                                stringResource(R.string.graphs_connection),
                                color = Color.White.copy(alpha = 0.85f),
                                fontSize = 8.sp,
                                maxLines = 1,
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .background(Slate900.copy(alpha = 0.6f), RoundedCornerShape(3.dp))
                                    .padding(horizontal = 3.dp)
                                    .testTag(GRAPH_STRIP_TITLE_TAG)
                            )
                        }
                    }
                    if (!frame.isCompact) TickLabels(tickLabels)
                }
            }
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

/** A graph with its title, summary, legend, scale, optional strips above it and the cursor's readout. */
@Composable
internal fun GraphPanelView(
    panel: GraphPanel,
    stoppedSpans: List<GraphSpan>,
    monitorOffSpans: List<GraphSpan>,
    focusFraction: Float?,
    tickLabels: List<Pair<Float, String>>,
    texts: Texts,
    frame: GraphFrame,
    summary: String = panel.summaryText.display(texts),
    extraLegend: List<Pair<String, Color>> = emptyList(),
    /** Drawn in a thin strip above the graph, when given. */
    strip: (DrawScope.() -> Unit)? = null,
    /** A second strip under [strip], when given. */
    strip2: (DrawScope.() -> Unit)? = null,
    /** Drawn over the graph's lines. */
    overlay: DrawScope.() -> Unit = {}
) {
    val title = panel.titleText.display(texts) + if (panel.unit.isEmpty()) "" else " (${panel.unit})"
    val appColor = LocalAppColor.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = if (frame.isCompact) COMPACT_GAP else 3.dp)
            .background(Color.White.copy(alpha = 0.03f), RoundedCornerShape(6.dp))
            .padding(if (frame.isCompact) COMPACT_PADDING else PANEL_PADDING)
    ) {
        // The compact view (ISSUE-DEC23.7-O276) keeps the graph only: its title inside it, the time labels under the list.
        if (!frame.isCompact) PanelHeader(title, summary)
        if (!frame.isCompact && (panel.lines.size > 1 || panel.bands.isNotEmpty() || extraLegend.isNotEmpty())) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 2.dp)) {
                panel.lines.forEach { Legend(it.labelText.display(texts), toneColor(it.tone, appColor)) }
                // Bands sharing a label (both phones charging, ISSUE-DEC22.10-O267) are keyed once, in a neutral colour.
                panel.bands.groupBy { it.labelText }.forEach { (label, bands) ->
                    Legend(label.display(texts), if (bands.size > 1) SHARED_BAND_KEY_COLOR else bandColor(bands.first().tone))
                }
                extraLegend.forEach { (label, color) -> Legend(label, color) }
            }
        }
        TimeAxis {
            Row {
                Column {
                    if (strip != null) Spacer(Modifier.height(STRIP_HEIGHT + STRIP_GAP))
                    if (strip2 != null) Spacer(Modifier.height(STRIP_HEIGHT + STRIP_GAP))
                    // One width for all graphs' scales, so their plots line up under the cursor (ISSUE-DEC23.7-O276).
                    AxisLabels(panel, Modifier.width(frame.axisWidth).height(GRAPH_HEIGHT))
                }
                Spacer(Modifier.width(AXIS_GAP))
                Column(modifier = Modifier.weight(1f).cursorInput(frame)) {
                    if (strip != null) {
                        Canvas(modifier = Modifier.fillMaxWidth().height(STRIP_HEIGHT)) {
                            strip()
                            frame.cursorFraction?.let { drawCursor(it) }
                        }
                        Spacer(Modifier.height(STRIP_GAP))
                    }
                    if (strip2 != null) {
                        Canvas(modifier = Modifier.fillMaxWidth().height(STRIP_HEIGHT)) {
                            strip2()
                            frame.cursorFraction?.let { drawCursor(it) }
                        }
                        Spacer(Modifier.height(STRIP_GAP))
                    }
                    Box(modifier = Modifier.fillMaxWidth().height(GRAPH_HEIGHT).testTag(GRAPH_PLOT_TAG)) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawSpans(stoppedSpans, STOPPED_COLOR.copy(alpha = 0.3f))
                            drawHatch(monitorOffSpans, MONITOR_OFF_COLOR.copy(alpha = 0.45f))
                            drawTicks(tickLabels)
                            drawPanel(panel, appColor)
                            overlay()
                            focusFraction?.let { drawFocus(it) }
                            frame.cursorFraction?.let { drawCursor(it) }
                        }
                        val readout = frame.cursorFraction?.let { fraction ->
                            panel.lines.mapNotNull { line -> line.valueAt(fraction)?.let { line.valueText(it) to toneColor(line.tone, appColor) } }
                        }.orEmpty()
                        PlotLabels(title.takeIf { frame.isCompact }, readout, frame.cursorFraction, Modifier.matchParentSize())
                        if (!panel.hasData) {
                            Text(stringResource(R.string.graphs_no_data), color = Slate500, fontSize = 11.sp, modifier = Modifier.align(Alignment.Center))
                        }
                    }
                    if (!frame.isCompact) TickLabels(tickLabels)
                }
            }
        }
    }
}

/** The scale's round labels, each centred at its value's height and kept inside the graph (ISSUE-DEC23.7-O276). */
@Composable
private fun AxisLabels(panel: GraphPanel, modifier: Modifier) {
    Layout(content = { panel.ticks.forEach { AxisLabel(it) } }, modifier = modifier) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        val height = constraints.maxHeight
        layout(constraints.maxWidth, height) {
            placeables.forEachIndexed { index, placeable ->
                val y = tickY(panel.minY, panel.maxY, panel.ticks[index], height.toFloat()) - placeable.height / 2f
                placeable.place(constraints.maxWidth - placeable.width, y.roundToInt().coerceIn(0, maxOf(0, height - placeable.height)))
            }
        }
    }
}

/**
 * Over a plot: its title at the top left in the compact view, and the lines' values at the cursor beside its line
 * (ISSUE-DEC23.7-O276), each in its line's colour; under the title where they would cover it.
 */
@Composable
private fun PlotLabels(title: String?, readout: List<Pair<String, Color>>, cursorFraction: Float?, modifier: Modifier) {
    val chip = Modifier.background(Slate900.copy(alpha = 0.6f), RoundedCornerShape(3.dp)).padding(horizontal = 3.dp)
    Layout(
        content = {
            if (title != null) Text(title, color = Color.White.copy(alpha = 0.85f), fontSize = 9.sp, maxLines = 1, modifier = chip)
            if (readout.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = chip) {
                    readout.forEach { (text, color) ->
                        Text(
                            text, color = color, fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
                            modifier = Modifier.testTag(GRAPH_VALUE_TAG)
                        )
                    }
                }
            }
        },
        modifier = modifier
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        val titlePlaceable = if (title != null) placeables.first() else null
        val readoutPlaceable = if (readout.isNotEmpty()) placeables.last() else null
        layout(constraints.maxWidth, constraints.maxHeight) {
            titlePlaceable?.place(0, 0)
            readoutPlaceable?.let { placeable ->
                val cursorX = ((cursorFraction ?: 0f) * constraints.maxWidth).roundToInt()
                val x = readoutX(cursorX, placeable.width, constraints.maxWidth, READOUT_GAP.roundToPx())
                placeable.place(x, if (titlePlaceable != null && x < titlePlaceable.width) titlePlaceable.height else 0)
            }
        }
    }
}

/** The readout's x: right of the cursor at [cursorX], or left of it where the plot ends first. */
internal fun readoutX(cursorX: Int, width: Int, plotWidth: Int, gap: Int): Int =
    if (cursorX + gap + width <= plotWidth) cursorX + gap else maxOf(0, cursorX - gap - width)

/** A scale label in the normal font with even-width digits: the monospace font spread its digits apart (ISSUE-DEC22.10-O267). */
@Composable
private fun AxisLabel(value: Float) {
    Text(axisLabel(value), style = axisLabelStyle(), maxLines = 1, softWrap = false)
}

@Composable
private fun axisLabelStyle(): TextStyle = LocalTextStyle.current.copy(color = Slate500, fontSize = 9.sp, fontFeatureSettings = "tnum")

/** The widest scale label of all graphs on the screen (ISSUE-DEC23.7-O276). */
@Composable
internal fun rememberAxisWidth(state: GraphScreenState): Dp {
    val labels = (listOfNotNull(state.sitting?.breath, state.homeDistance) + state.sections.flatMap { it.panels })
        .flatMap { it.ticks }
        .map(::axisLabel)
        .distinct()
    val style = axisLabelStyle()
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(labels, style, density) {
        with(density) { (labels.maxOfOrNull { measurer.measure(it, style, maxLines = 1, softWrap = false).size.width } ?: 0).toDp() }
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

@Composable
private fun Legend(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Spacer(Modifier.width(3.dp))
        Text(label, color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp)
    }
}

/**
 * A panel's title, its summary on a full-width line under it (ISSUE-DEC22.7-O265): beside the title it had only the
 * remaining width and broke into fragments.
 */
@Composable
private fun PanelHeader(title: String, summary: String) {
    Text(title, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    if (summary.isNotEmpty()) Text(summary, color = Slate500, fontSize = 11.sp, modifier = Modifier.fillMaxWidth())
}

/** The graphs' background shadings, keyed by a swatch drawn as the graphs draw them (ISSUE-DEC22.7-O265). */
internal enum class Shading { EMPTY, STOPPED, MONITOR_OFF }

@Composable
internal fun ShadingLegend(label: String, shading: Shading) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(width = 14.dp, height = 9.dp)) {
            drawRect(Color.White.copy(alpha = 0.06f))
            when (shading) {
                Shading.EMPTY -> Unit
                Shading.STOPPED -> drawRect(STOPPED_COLOR.copy(alpha = 0.3f))
                Shading.MONITOR_OFF -> drawHatch(listOf(GraphSpan(0f, 1f)), MONITOR_OFF_COLOR.copy(alpha = 0.45f))
            }
            drawRect(Color.White.copy(alpha = 0.3f), style = Stroke(width = 1f))
        }
        Spacer(Modifier.width(3.dp))
        Text(label, color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp)
    }
}

private val GRAPH_HEIGHT = 80.dp

/** A panel's padding around its scale and plot; [COMPACT_PADDING] in the compact view. */
internal val PANEL_PADDING = 6.dp
internal val COMPACT_PADDING = 3.dp
internal val AXIS_GAP = 4.dp
private val COMPACT_GAP = 1.dp
private val STRIP_HEIGHT = 10.dp
private val STRIP_GAP = 2.dp

/** The cursor's values' distance from its line. */
private val READOUT_GAP = 3.dp

/** The least room between two tick labels (ISSUE-NOV26.29-O165). */
private val TICK_LABEL_GAP = 8.dp
private val SHARED_BAND_KEY_COLOR = Color.White.copy(alpha = 0.35f)
