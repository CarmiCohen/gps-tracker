package com.jd.core.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jd.core.shared.GraphScreenState
import com.jd.core.shared.GraphWindow
import com.jd.core.shared.SensorOutage
import com.jd.core.shared.ServiceStop
import com.jd.core.shared.ViewPeriod
import com.jd.core.shared.durationText
import com.jd.core.shared.graphSpanText
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// The Graphs screen's texts above the graphs: the span, the cursor's time, the notes and the Summary
// (ISSUE-DEC27.16-O352 (19)).

/** A span no chip has, from a pinch, named beside the chips. */
@Composable
internal fun GraphSpanLabel(window: GraphWindow) {
    if (ViewPeriod.entries.none { window.isPeriod(it) }) {
        Text(
            graphSpanText(window.spanMs),
            color = LocalAppColor.current,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.testTag(GRAPH_SPAN_TAG)
        )
    }
}

/** The cursor's time (ISSUE-DEC23.7-O276), shown while the cursor is inside the period. */
@Composable
internal fun GraphCursorText(cursorMs: Long?, cursorFraction: Float?, format: SimpleDateFormat) {
    cursorMs?.takeIf { cursorFraction != null }?.let {
        Text(
            textResource(R.string.graphs_cursor, format.format(Date(it))),
            color = CURSOR_COLOR,
            fontSize = 11.sp,
            modifier = Modifier.testTag(GRAPH_CURSOR_TAG)
        )
    }
}

/**
 * The event's time and a stale-data warning, which stay as the graphs mislead without them; with [isSummaryOpen] the
 * key, the outages, service stops and Monitor off time (ISSUE-DEC22.7-O265).
 */
@Composable
internal fun GraphNotes(state: GraphScreenState, texts: Texts, isSummaryOpen: Boolean, timeFormat: SimpleDateFormat) {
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
        SensorOutageList(state.sensorOutages, texts) { timeFormat.format(Date(it)) }
        ServiceStopList(state.serviceStops, texts) { timeFormat.format(Date(it)) }
        if (state.monitorOffMs > 0) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                ShadingLegend(textResource(R.string.graphs_monitor_off_period, durationText(state.monitorOffMs)), Shading.MONITOR_OFF)
            }
        }
    }
}

/**
 * This Monitor's times without a real-time connection to its Sensor, newest first, at most [MAX_STOPS_LISTED], with their
 * count and total, in the strip's red: the same spans the Events list tells (ISSUE-DEC29.2-O368).
 */
@Composable
private fun SensorOutageList(outages: List<SensorOutage>, texts: Texts, timeText: (Long) -> String) {
    if (outages.isEmpty()) return
    Column(modifier = Modifier.padding(top = 4.dp)) {
        val header = if (outages.size == 1) stringResource(R.string.graphs_outages_once)
        else textResource(R.string.graphs_outages_times, outages.size, durationText(outages.sumOf { it.endMs - it.startMs }))
        Text(header, color = Rose500, fontSize = 11.sp)
        outages.takeLast(MAX_STOPS_LISTED).reversed().forEach {
            Text(it.describeText(timeText).display(texts), color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp, modifier = Modifier.padding(start = 11.dp))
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

private const val MAX_STOPS_LISTED = 3
