package com.jd.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.jd.core.shared.GraphSpan
import com.jd.core.shared.SeatGraphState
import com.jd.core.shared.SitGraphState
import com.jd.core.shared.SittingPanel

// The Graphs screen's Sitting panel, its seat strips and their colour key (ISSUE-DEC27.16-O352 (19)).

/**
 * The Sitting panel (ISSUE-NOV30.1-O180): a strip of the seat at each point above the breathing band across the
 * gravity and its dashed limit, with a line where each sitting period began and ended. The strip's colour key, up to
 * ten entries over three lines, shows only with [isKeyShown] (ISSUE-DEC22.10-O267).
 */
@Composable
internal fun SittingPanelView(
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

private val SIT_START_COLOR = StatusYellow
private val SIT_END_COLOR = StatusOrange
