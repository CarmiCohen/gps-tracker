package com.jd.core.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.waitForUpOrCancellation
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
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.jd.core.shared.GraphWindow
import com.jd.core.shared.graphSpanText
import com.jd.core.shared.graphTickStepMs
import com.jd.core.shared.SitGraphState
import com.jd.core.shared.SittingPanel
import com.jd.core.shared.SeatGraphState
import com.jd.core.shared.axisLabel
import com.jd.core.shared.durationText
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The menu's Graphs screen of both apps (ISSUE-NOV10.8-O84 part 3): each section's graphs over the chosen window,
 * built by core-shared (`sensorGraphScreen`, `monitorGraphScreen`). A gap in a line is a time without samples; where
 * the Sensor's service was stopped its graphs are shaded gray and the stops are listed with their reasons
 * (ISSUE-NOV15.6-O100 part 3), so a remaining gap means the Monitor did not receive those samples yet. On a Monitor the
 * times it did not run itself are light stripes in the connection strip and in every graph (ISSUE-DEC6.3-O207,
 * ISSUE-DEC22.7-O265: a pattern, not a colour, so it is not taken for red and shows over the gray). A limit line is
 * dashed red, and the battery's green background marks charging. On a Monitor the graphs measuring the same on both
 * phones show each phone's line in its colour, a charging band per phone (ISSUE-DEC22.7-O266). Opened from an event, the period is centred on the
 * event's time, marked by a dashed white line, and [onNow] returns to the period ending now (part 4). When wider than
 * tall the header, periods, notes and service stops form a side column beside the graphs, as in the Events list
 * (ISSUE-NOV25.25-O161). A touch on a graph sets a cursor, a gold dashed line at one time across all graphs, and shows
 * them compact, without their texts, so more fit on a page (ISSUE-DEC23.7-O276). A pinch zooms the time axis to any
 * length from a minute to the week kept, a drag sideways moves it in time, a long press sets the cursor and a drag
 * after it, or a drag starting on the cursor's line, moves the cursor (ISSUE-DEC24.2-O292, ISSUE-DEC24.14-O308); [onWindow] applies such a change to the window shown.
 */
@Composable
fun GraphsOverlay(
    title: String,
    state: GraphScreenState,
    onPeriod: (ViewPeriod) -> Unit,
    onClose: () -> Unit,
    onNow: () -> Unit = {},
    onWindow: ((GraphWindow) -> GraphWindow) -> Unit = {},
    pageLinks: PageLinks? = null
) {
    // The axis and times follow the span the state was built for, not the window just chosen: the state arrives a frame
    // or more later, and the new step over the old span made tens of thousands of ticks (ISSUE-DEC22.10-O268).
    val window = state.window
    val spanMs = state.endMs - state.startMs
    // A window not ending now needs its date as well.
    val withDate = spanMs >= DAY_MS || !window.isLive || state.focusMs != null
    val timeFormat = remember(withDate) { SimpleDateFormat(if (withDate) "dd/MM HH:mm" else "HH:mm", Locale.getDefault()) }
    // Ticks and their labels on the time axis (ISSUE-NOV25.17-O143): clock times, seconds on a short span, days on a week.
    val ticks = remember(state.startMs, state.endMs) { state.ticks() }
    val tickStepMs = graphTickStepMs(spanMs)
    val tickFormat = remember(tickStepMs) {
        val pattern = when {
            tickStepMs >= DAY_MS -> "dd/MM"
            tickStepMs < MINUTE_MS -> "HH:mm:ss"
            else -> "HH:mm"
        }
        SimpleDateFormat(pattern, Locale.getDefault())
    }
    val appColor = LocalAppColor.current
    // A span no chip has, from a pinch, is named beside the chips.
    val spanLabel = @Composable {
        if (ViewPeriod.entries.none { window.isPeriod(it) }) {
            Text(
                graphSpanText(window.spanMs),
                color = appColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier.testTag(GRAPH_SPAN_TAG)
            )
        }
    }
    val isAway = !window.isLive || state.focusMs != null
    val tickLabels = remember(ticks, tickFormat) { ticks.map { it.fraction to tickFormat.format(Date(it.timeMs)) } }
    val texts = rememberTexts()
    // The key, service stops and Monitor off time behind the Summary button, so the graphs get the screen
    // (ISSUE-DEC22.7-O265); the event time and a stale-data warning stay, as the graphs mislead without them.
    var isSummaryOpen by rememberSaveable { mutableStateOf(false) }
    val summaryButton: @Composable RowScope.() -> Unit = {
        EventChip(stringResource(R.string.graphs_summary), isOn = isSummaryOpen, onClick = { isSummaryOpen = !isSummaryOpen })
    }
    // The cursor (ISSUE-DEC23.7-O276), kept as a time so it stays on its moment while a live period moves on. The
    // first touch on a graph also opens the compact view; the Details chip, a double tap or Back close it.
    var isCompact by rememberSaveable { mutableStateOf(false) }
    var cursorMs by rememberSaveable { mutableStateOf<Long?>(null) }
    val cursorFraction = cursorMs?.let { state.fractionOf(it) }
    val cursorFormat = remember(spanMs >= DAY_MS, withDate) {
        val pattern = when {
            spanMs >= DAY_MS -> "dd/MM HH:mm"
            withDate -> "dd/MM HH:mm:ss"
            else -> "HH:mm:ss"
        }
        SimpleDateFormat(pattern, Locale.getDefault())
    }
    val cursorText = @Composable {
        cursorMs?.takeIf { cursorFraction != null }?.let {
            Text(
                textResource(R.string.graphs_cursor, cursorFormat.format(Date(it))),
                color = CURSOR_COLOR,
                fontSize = 11.sp,
                modifier = Modifier.testTag(GRAPH_CURSOR_TAG)
            )
        }
    }
    val notes = @Composable {
        state.focusMs?.let {
            Text(
                textResource(R.string.graphs_around_event, SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault()).format(Date(it))),
                color = Color.White,
                fontSize = 11.sp,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        state.noteText?.let { Text(it.display(texts), color = BrandGold, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp)) }
        if (isSummaryOpen) {
            // The key of the graphs' backgrounds (ISSUE-DEC22.7-O265): empty, gray and striped, each in its own look.
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                ShadingLegend(stringResource(R.string.graphs_key_no_data), Shading.EMPTY)
            }
            ServiceStopList(state.serviceStops, texts) { timeFormat.format(Date(it)) }
            if (state.monitorOffMs > 0) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    ShadingLegend(textResource(R.string.graphs_monitor_off_period, durationText(state.monitorOffMs)), Shading.MONITOR_OFF)
                }
            }
        }
    }
    // The screen follows the app's direction, each text its own letters' (a summary of numbers reads left to right on
    // a right-to-left screen); the graphs' time axis runs left to right in either (ISSUE-NOV25.22-O152).
    Surface(modifier = Modifier.fillMaxSize(), color = Slate900, contentColor = Color.White) {
        // Lines as high as their own text (ISSUE-DEC22.7-O265): the theme's 24 sp spread the legends wide apart.
        ProvideTextStyle(LocalTextStyle.current.copy(textDirection = TextDirection.ContentOrLtr, lineHeight = 1.25.em)) {
            val frame = GraphFrame(
                axisWidth = rememberAxisWidth(state),
                isCompact = isCompact,
                cursorFraction = cursorFraction,
                onCursor = {
                    cursorMs = state.timeAt(it)
                    isCompact = true
                },
                onDetails = { isCompact = false },
                onPan = { fraction -> onWindow { it.panned(fraction, System.currentTimeMillis()) } },
                onZoom = { factor, atFraction, panFraction ->
                    onWindow {
                        val nowMs = System.currentTimeMillis()
                        it.zoomed(factor, atFraction, nowMs).panned(panFraction, nowMs)
                    }
                }
            )
            BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 4.dp)) {
                // The compact view keeps only the Details chip and the cursor's time above the graphs, in either
                // orientation, so the graphs get the whole page (ISSUE-DEC27.14-O350).
                if (isCompact) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            EventChip(stringResource(R.string.graphs_details), isOn = false, onClick = { isCompact = false })
                            cursorText()
                        }
                        GraphList(state, tickLabels, texts, isSummaryOpen, frame, Modifier.weight(1f).fillMaxWidth())
                    }
                } else if (maxWidth > maxHeight) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        Column(
                            modifier = Modifier.width(SIDE_COLUMN_WIDTH).fillMaxHeight().verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            // The narrow column has no room for the icons beside the title.
                            OverlayHeader(title = title, color = appColor, onClose = onClose, fontSize = 18.sp, actions = summaryButton)
                            pageLinks?.let { Row { PageLinkIcons(it, MenuPage.GRAPHS) } }
                            ViewPeriod.entries.chunked(2).forEach { pair ->
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    pair.forEach { option ->
                                        EventChip(option.label, isOn = window.isPeriod(option), modifier = Modifier.weight(1f), onClick = { onPeriod(option) })
                                    }
                                }
                            }
                            spanLabel()
                            if (isAway) {
                                EventChip(stringResource(R.string.graphs_now), isOn = false, modifier = Modifier.fillMaxWidth(), onClick = onNow)
                            }
                            cursorText()
                            notes()
                        }
                        Spacer(Modifier.width(8.dp))
                        GraphList(state, tickLabels, texts, isSummaryOpen, frame, Modifier.weight(1f).fillMaxHeight())
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        OverlayHeader(title = title, color = appColor, onClose = onClose, fontSize = 18.sp, pageLinks = pageLinks, page = MenuPage.GRAPHS, actions = summaryButton)
                        // The span label and Now stay in sight before the six periods, which scroll sideways where the
                        // phone is too narrow for them; after them a narrow phone cut them off (ISSUE-DEC24.13-O306).
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            spanLabel()
                            if (isAway) {
                                EventChip(stringResource(R.string.graphs_now), isOn = false, modifier = Modifier.testTag(GRAPH_NOW_TAG), onClick = onNow)
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState())
                            ) {
                                ViewPeriod.entries.forEach { option ->
                                    EventChip(option.label, isOn = window.isPeriod(option), onClick = { onPeriod(option) })
                                }
                            }
                        }
                        if (cursorFraction != null) {
                            Box(modifier = Modifier.padding(top = 4.dp)) { cursorText() }
                        }
                        notes()
                        GraphList(state, tickLabels, texts, isSummaryOpen, frame, Modifier.weight(1f).fillMaxWidth())
                    }
                }
            }
        }
    }
}

/**
 * The connection strip, Sitting, Distance from home points, then each section's panels, scrolling (ISSUE-NOV30.1-O180).
 * [isKeyShown]: the Summary button is on, so the seat strip's colour key shows too (ISSUE-DEC22.10-O267). In the
 * compact view (ISSUE-DEC23.7-O276) without section titles, the time labels once under the list.
 */
@Composable
private fun GraphList(state: GraphScreenState, tickLabels: List<Pair<Float, String>>, texts: Texts, isKeyShown: Boolean, frame: GraphFrame, modifier: Modifier) {
    // Composed after the header, so Back leaves the compact view before it closes the page.
    BackHandler(enabled = frame.isCompact, onBack = frame.onDetails)
    val appColor = LocalAppColor.current
    Column(modifier = modifier.timeWindowInput(frame)) {
        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
            state.connectionStrip?.let { strip ->
                item(key = "connection-strip") { ConnectionStripView(strip, state.monitorOffSpans, state.focusFraction, tickLabels, texts, frame) }
            }
            state.sitting?.let { sitting ->
                item(key = "sitting") {
                    SittingPanelView(sitting, state.sensorStoppedSpans, state.monitorOffSpans, state.focusFraction, tickLabels, texts, isKeyShown, frame)
                }
            }
            state.homeDistance?.let { panel ->
                item(key = "home-distance") { GraphPanelView(panel, state.sensorStoppedSpans, state.monitorOffSpans, state.focusFraction, tickLabels, texts, frame) }
            }
            state.sections.forEach { section ->
                if (!frame.isCompact) {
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
                items(section.panels, key = { "${section.title}-${it.title}" }) { panel ->
                    GraphPanelView(panel, section.stoppedSpans, state.monitorOffSpans, state.focusFraction, tickLabels, texts, frame)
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

/** The Sensor's service stops of the period, newest first, at most [MAX_STOPS_LISTED] (ISSUE-NOV15.6-O100 part 3). */
@Composable
private fun ServiceStopList(stops: List<ServiceStop>, texts: Texts, timeText: (Long) -> String) {
    if (stops.isEmpty()) return
    Column(modifier = Modifier.padding(top = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ShadingLegend(if (stops.size == 1) stringResource(R.string.graphs_stopped_once) else textResource(R.string.graphs_stopped_times, stops.size), Shading.STOPPED)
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

/**
 * The Sitting panel (ISSUE-NOV30.1-O180): a strip of the seat at each point above the breathing band across the
 * gravity and its dashed limit, with a line where each sitting period began and ended. The strip's colour key, up to
 * ten entries over three lines, shows only with [isKeyShown] (ISSUE-DEC22.10-O267).
 */
@Composable
private fun SittingPanelView(
    sitting: SittingPanel,
    stoppedSpans: List<GraphSpan>,
    monitorOffSpans: List<GraphSpan>,
    focusFraction: Float?,
    tickLabels: List<Pair<Float, String>>,
    texts: Texts,
    isKeyShown: Boolean,
    frame: GraphFrame
) {
    GraphPanelView(
        panel = sitting.breath,
        stoppedSpans = stoppedSpans,
        monitorOffSpans = monitorOffSpans,
        focusFraction = focusFraction,
        tickLabels = tickLabels,
        texts = texts,
        frame = frame,
        summary = sitting.summaryText.display(texts),
        extraLegend = if (!isKeyShown) emptyList() else SitGraphState.entries.map { stringResource(it.label) to sitColor(it) } +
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
            drawHatch(monitorOffSpans, MONITOR_OFF_COLOR)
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

/** The height of [value] in a graph [height] high, its scale [minY]..[maxY], from the top. */
internal fun tickY(minY: Float, maxY: Float, value: Float, height: Float): Float =
    height - (value - minY) / (maxY - minY) * height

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
private fun rememberAxisWidth(state: GraphScreenState): Dp {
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
 * What all graphs of the screen share (ISSUE-DEC23.7-O276): their scale column's width, the compact view, and the
 * cursor, at [cursorFraction] of the period, null when not set or outside it.
 */
private class GraphFrame(
    val axisWidth: Dp,
    val isCompact: Boolean,
    val cursorFraction: Float?,
    /** The cursor set at a share of the period's width; also opens the compact view. */
    val onCursor: (Float) -> Unit,
    val onDetails: () -> Unit,
    /** The window moved by a share of its width, a drag to the right going back in time (ISSUE-DEC24.2-O292). */
    val onPan: (Float) -> Unit = {},
    /** A pinch: the span times a factor around a share of its width, then moved by a share as the fingers moved. */
    val onZoom: (Float, Float, Float) -> Unit = { _, _, _ -> }
)

/**
 * A tap on a graph sets the cursor where it lands at once; a second tap soon after at the same place shows the details
 * instead ([TapPairing]): a double tap held every single tap back for its wait (ISSUE-DEC23.7-O276). A long press sets
 * the cursor too and a drag after it moves it; a plain drag moves the window ([timeWindowInput], ISSUE-DEC24.2-O292).
 */
@Composable
private fun Modifier.cursorInput(frame: GraphFrame): Modifier {
    val current by rememberUpdatedState(frame)
    val pairing = remember { TapPairing() }
    return this
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                // A long press is the cursor's drag, below.
                if (up.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis) return@awaitEachGesture
                up.consume()
                val isSecond = pairing.isSecondTap(
                    down.uptimeMillis, up.uptimeMillis, up.position, viewConfiguration.doubleTapTimeoutMillis, DOUBLE_TAP_SLOP.toPx()
                )
                if (isSecond) current.onDetails() else current.onCursor(up.position.x / size.width)
            }
        }
        .pointerInput(Unit) {
            detectDragGesturesAfterLongPress(onDragStart = { current.onCursor(it.x / size.width) }) { change, _ ->
                change.consume()
                current.onCursor(change.position.x / size.width)
            }
        }
}

/** Pairs a graph's taps into double taps (ISSUE-DEC23.7-O276); a third tap starts a new pair. */
internal class TapPairing {
    private var lastUpMs: Long? = null
    private var lastPosition = Offset.Zero

    /** Whether this tap starts within [timeoutMs] of the last one's end and within [slopPx] of it. */
    fun isSecondTap(downMs: Long, upMs: Long, position: Offset, timeoutMs: Long, slopPx: Float): Boolean {
        val previousUpMs = lastUpMs
        val isSecond = previousUpMs != null && downMs - previousUpMs <= timeoutMs && (position - lastPosition).getDistance() <= slopPx
        lastUpMs = if (isSecond) null else upMs
        lastPosition = position
        return isSecond
    }
}

private enum class WindowGesture { UNDECIDED, DRAG, CURSOR, PINCH }

/**
 * A pinch zooms the time axis and a drag sideways moves it (ISSUE-DEC24.2-O292), over the whole list, so the two
 * fingers may rest on different graphs; a drag sideways that starts on the cursor's line moves the cursor instead, as
 * a line is dragged by grabbing it (ISSUE-DEC24.14-O308). The list's events are seen here first ([PointerEventPass.Initial]) and taken
 * only once they are a pinch or a sideways drag: a drag up or down still scrolls the list, and a tap or a long press
 * still reaches the graph under the finger for the cursor.
 */
@Composable
private fun Modifier.timeWindowInput(frame: GraphFrame): Modifier {
    val current by rememberUpdatedState(frame)
    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val slop = viewConfiguration.touchSlop
            val longPressMs = viewConfiguration.longPressTimeoutMillis
            val minGap = MIN_PINCH_GAP.toPx()
            val grab = CURSOR_GRAB.toPx()
            var mode = WindowGesture.UNDECIDED
            var lastTimeMs = down.uptimeMillis
            var lastX = down.position.x
            var lastGap = 0f
            var lastCentre = 0f
            while (true) {
                // The graphs' plot, where the time axis runs: past the panel's padding and the scale column.
                val inset = (if (current.isCompact) COMPACT_PADDING else PANEL_PADDING).toPx()
                val plotStart = inset + (current.axisWidth + AXIS_GAP).toPx()
                val plotWidth = (size.width - inset - plotStart).coerceAtLeast(1f)
                val event = if (mode == WindowGesture.UNDECIDED) {
                    // A finger held still is a long press, the graph's cursor: left to it.
                    val remainingMs = longPressMs - (lastTimeMs - down.uptimeMillis)
                    if (remainingMs <= 0L) return@awaitEachGesture
                    withTimeoutOrNull(remainingMs) { awaitPointerEvent(PointerEventPass.Initial) } ?: return@awaitEachGesture
                } else {
                    awaitPointerEvent(PointerEventPass.Initial)
                }
                val pressed = event.changes.filter { it.pressed }
                if (pressed.isEmpty()) return@awaitEachGesture
                if (mode == WindowGesture.UNDECIDED && event.changes.any { it.isConsumed }) return@awaitEachGesture
                lastTimeMs = event.changes.maxOf { it.uptimeMillis }
                if (pressed.size >= 2) {
                    val gap = kotlin.math.abs(pressed[0].position.x - pressed[1].position.x)
                    val centre = (pressed[0].position.x + pressed[1].position.x) / 2f
                    if (mode == WindowGesture.PINCH && lastGap >= minGap && gap >= minGap) {
                        current.onZoom(lastGap / gap, ((centre - plotStart) / plotWidth).coerceIn(0f, 1f), (centre - lastCentre) / plotWidth)
                    }
                    mode = WindowGesture.PINCH
                    lastGap = gap
                    lastCentre = centre
                    event.changes.forEach { it.consume() }
                    continue
                }
                val change = pressed.first()
                when (mode) {
                    WindowGesture.UNDECIDED -> {
                        val dx = change.position.x - down.position.x
                        val dy = change.position.y - down.position.y
                        // Up or down: the list scrolls.
                        if (kotlin.math.abs(dy) > slop && kotlin.math.abs(dy) >= kotlin.math.abs(dx)) return@awaitEachGesture
                        if (kotlin.math.abs(dx) > slop) {
                            val onCursor = current.cursorFraction?.let { kotlin.math.abs(down.position.x - (plotStart + it * plotWidth)) <= grab } == true
                            mode = if (onCursor) WindowGesture.CURSOR else WindowGesture.DRAG
                            lastX = change.position.x
                            change.consume()
                            if (onCursor) current.onCursor(((change.position.x - plotStart) / plotWidth).coerceIn(0f, 1f))
                        }
                    }
                    WindowGesture.CURSOR -> {
                        current.onCursor(((change.position.x - plotStart) / plotWidth).coerceIn(0f, 1f))
                        change.consume()
                    }
                    WindowGesture.DRAG -> {
                        current.onPan((change.position.x - lastX) / plotWidth)
                        lastX = change.position.x
                        change.consume()
                    }
                    // One finger left after a pinch: nothing until it lifts.
                    WindowGesture.PINCH -> change.consume()
                }
            }
        }
    }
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
private enum class Shading { EMPTY, STOPPED, MONITOR_OFF }

@Composable
private fun ShadingLegend(label: String, shading: Shading) {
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

private fun DrawScope.drawPanel(panel: GraphPanel, appColor: Color) {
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

/** Times shaded in [color] (a Sensor service stop, the Monitor off); at least a pixel wide, so a short one in a week shows. */
private fun DrawScope.drawSpans(spans: List<GraphSpan>, color: Color) {
    spans.forEach { span ->
        val left = span.start * size.width
        drawRect(color, topLeft = Offset(left, 0f), size = Size(maxOf(1f, (span.end - span.start) * size.width), size.height))
    }
}

/** Times striped in [color] (the Monitor off, ISSUE-DEC22.7-O265); a span too narrow for a stripe still shows a pixel. */
private fun DrawScope.drawHatch(spans: List<GraphSpan>, color: Color) {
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

/** The cursor (ISSUE-DEC23.7-O276): gold and with longer dashes than the event's white line. */
private fun DrawScope.drawCursor(fraction: Float) {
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
internal fun graphLineWidth(tone: GraphTone, isBothPhones: Boolean): androidx.compose.ui.unit.Dp = when {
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

/** A panel's padding around its scale and plot; [COMPACT_PADDING] in the compact view. */
private val PANEL_PADDING = 6.dp

/** Fingers closer than this sideways give no zoom: a pinch along the time axis only. */
private val MIN_PINCH_GAP = 24.dp

/** How far from the cursor's line a drag still grabs it (ISSUE-DEC24.14-O308): about a fingertip. */
private val CURSOR_GRAB = 24.dp

/** The span label of a window no chip has, for the phone tests (ISSUE-DEC24.2-O292). */
const val GRAPH_SPAN_TAG = "graph_span"

/** The Now chip of a window away from now, for the phone tests. */
const val GRAPH_NOW_TAG = "graph_now"

/** A graph's drawing area, for the phone tests. */
const val GRAPH_PLOT_TAG = "graph_plot"

/** The cursor's time above the graphs, for the phone tests. */
const val GRAPH_CURSOR_TAG = "graph_cursor"
internal val CURSOR_COLOR = BrandGold

/** The lines' values at the cursor (ISSUE-DEC23.7-O276). */
internal const val GRAPH_VALUE_TAG = "graph-value"

/** The connection strip's title in the compact view (ISSUE-DEC23.7-O276). */
internal const val GRAPH_STRIP_TITLE_TAG = "graph-strip-title"
private val AXIS_GAP = 4.dp
private val COMPACT_GAP = 1.dp
private val COMPACT_PADDING = 3.dp
private val STRIP_HEIGHT = 10.dp

/** How far a second tap may land from the first to make a double tap. */
private val DOUBLE_TAP_SLOP = 48.dp

/** The cursor's values' distance from its line. */
private val READOUT_GAP = 3.dp
private val STRIP_GAP = 2.dp
private val SIT_START_COLOR = StatusYellow
private val SIT_END_COLOR = StatusOrange

/** The least room between two tick labels (ISSUE-NOV26.29-O165). */
private val TICK_LABEL_GAP = 8.dp
private val BAND_COLOR = StatusGreen
private val SHARED_BAND_KEY_COLOR = Color.White.copy(alpha = 0.35f)
private const val BAND_ALPHA = 0.18f
internal val STOPPED_COLOR = Slate500

/**
 * The Monitor not running, the same light stripes in the strip and every graph (ISSUE-DEC6.3-O207, ISSUE-DEC22.7-O265):
 * without a hue, so no line, band or strip colour is taken for it.
 */
internal val MONITOR_OFF_COLOR = Color(0xFFE2E8F0)
private val HATCH_GAP = 5.dp
private const val MAX_STOPS_LISTED = 3
private const val DAY_MS = 24 * 3_600_000L
private const val MINUTE_MS = 60_000L
