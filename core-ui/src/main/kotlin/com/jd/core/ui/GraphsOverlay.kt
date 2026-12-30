package com.jd.core.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.materialIcon
import androidx.compose.material.icons.materialPath
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.jd.core.shared.GraphScreenState
import com.jd.core.shared.GraphWindow
import com.jd.core.shared.ViewPeriod
import com.jd.core.shared.graphTickStepMs
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
 *
 * Split by feature (ISSUE-DEC27.16-O352 (19)): this file holds the screen's state and layout; the texts above the
 * graphs are in `GraphsSummary.kt`, the panels in `GraphPanels.kt` and `GraphSitting.kt`, the touch input in `GraphInput.kt` and the
 * drawing in `GraphDrawing.kt`.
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
    // Compact chip opens the compact view, the Details chip in its place or Back close it (ISSUE-DEC27.15-O351).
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
    // The screen follows the app's direction, each text its own letters' (a summary of numbers reads left to right on
    // a right-to-left screen); the graphs' time axis runs left to right in either (ISSUE-NOV25.22-O152).
    Surface(modifier = Modifier.fillMaxSize(), color = Slate900, contentColor = Color.White) {
        // Lines as high as their own text (ISSUE-DEC22.7-O265): the theme's 24 sp spread the legends wide apart.
        ProvideTextStyle(LocalTextStyle.current.copy(textDirection = TextDirection.ContentOrLtr, lineHeight = 1.25.em)) {
            val frame = GraphFrame(
                axisWidth = rememberAxisWidth(state),
                isCompact = isCompact,
                cursorFraction = cursorFraction,
                onCursor = { cursorMs = state.timeAt(it) },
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
                            GraphCursorText(cursorMs, cursorFraction, cursorFormat)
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
                            GraphSpanLabel(window)
                            if (isAway) {
                                EventChip(stringResource(R.string.graphs_now), isOn = false, modifier = Modifier.fillMaxWidth(), onClick = onNow)
                            }
                            EventChip(stringResource(R.string.graphs_compact), isOn = false, modifier = Modifier.fillMaxWidth(), onClick = { isCompact = true })
                            GraphCursorText(cursorMs, cursorFraction, cursorFormat)
                            GraphNotes(state, texts, isSummaryOpen, timeFormat)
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
                            GraphSpanLabel(window)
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
                        // The Compact chip where the compact view shows Details, beside the cursor's time.
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(top = 4.dp)
                        ) {
                            EventChip(stringResource(R.string.graphs_compact), isOn = false, onClick = { isCompact = true })
                            GraphCursorText(cursorMs, cursorFraction, cursorFormat)
                        }
                        GraphNotes(state, texts, isSummaryOpen, timeFormat)
                        GraphList(state, tickLabels, texts, isSummaryOpen, frame, Modifier.weight(1f).fillMaxWidth())
                    }
                }
            }
        }
    }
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

/** The span label of a window no chip has, for the phone tests (ISSUE-DEC24.2-O292). */
const val GRAPH_SPAN_TAG = "graph_span"

/** The Now chip of a window away from now, for the phone tests. */
const val GRAPH_NOW_TAG = "graph_now"

/** A graph's drawing area, for the phone tests. */
const val GRAPH_PLOT_TAG = "graph_plot"

/** The cursor's time above the graphs, for the phone tests. */
const val GRAPH_CURSOR_TAG = "graph_cursor"

/** The lines' values at the cursor (ISSUE-DEC23.7-O276). */
internal const val GRAPH_VALUE_TAG = "graph-value"

/** The connection strip's title in the compact view (ISSUE-DEC23.7-O276). */
internal const val GRAPH_STRIP_TITLE_TAG = "graph-strip-title"
private const val DAY_MS = 24 * 3_600_000L
private const val MINUTE_MS = 60_000L
