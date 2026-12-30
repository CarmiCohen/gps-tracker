package com.jd.core.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// The Graphs screen's touch input: the cursor, the drag and the pinch of its time axis (ISSUE-DEC27.16-O352 (19)).

/**
 * What all graphs of the screen share (ISSUE-DEC23.7-O276): their scale column's width, the compact view, and the
 * cursor, at [cursorFraction] of the period, null when not set or outside it.
 */
internal class GraphFrame(
    val axisWidth: Dp,
    val isCompact: Boolean,
    val cursorFraction: Float?,
    /** The cursor set at a share of the period's width. */
    val onCursor: (Float) -> Unit,
    val onDetails: () -> Unit,
    /** The window moved by a share of its width, a drag to the right going back in time (ISSUE-DEC24.2-O292). */
    val onPan: (Float) -> Unit = {},
    /** A pinch: the span times a factor around a share of its width, then moved by a share as the fingers moved. */
    val onZoom: (Float, Float, Float) -> Unit = { _, _, _ -> }
)

/**
 * A tap on a graph, short or held, sets the cursor where it lands (ISSUE-DEC23.7-O276); a drag moves the window, or
 * the cursor when it starts on its line ([timeWindowInput]). No double tap or long press (ISSUE-DEC27.15-O351).
 */
@Composable
internal fun Modifier.cursorInput(frame: GraphFrame): Modifier {
    val current by rememberUpdatedState(frame)
    return pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown()
            val up = waitForUpOrCancellation() ?: return@awaitEachGesture
            up.consume()
            current.onCursor(up.position.x / size.width)
        }
    }
}

private enum class WindowGesture { UNDECIDED, DRAG, CURSOR, PINCH }

/**
 * A pinch zooms the time axis and a drag sideways moves it (ISSUE-DEC24.2-O292), over the whole list, so the two
 * fingers may rest on different graphs; a drag sideways that starts on the cursor's line moves the cursor instead, as
 * a line is dragged by grabbing it (ISSUE-DEC24.14-O308). The list's events are seen here first ([PointerEventPass.Initial]) and taken
 * only once they are a pinch or a sideways drag: a drag up or down still scrolls the list, and a tap still reaches the
 * graph under the finger for the cursor.
 */
@Composable
internal fun Modifier.timeWindowInput(frame: GraphFrame): Modifier {
    val current by rememberUpdatedState(frame)
    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val slop = viewConfiguration.touchSlop
            val minGap = MIN_PINCH_GAP.toPx()
            val grab = CURSOR_GRAB.toPx()
            var mode = WindowGesture.UNDECIDED
            var lastX = down.position.x
            var lastGap = 0f
            var lastCentre = 0f
            while (true) {
                // The graphs' plot, where the time axis runs: past the panel's padding and the scale column.
                val inset = (if (current.isCompact) COMPACT_PADDING else PANEL_PADDING).toPx()
                val plotStart = inset + (current.axisWidth + AXIS_GAP).toPx()
                val plotWidth = (size.width - inset - plotStart).coerceAtLeast(1f)
                // A finger held still before it moves still drags: there is no long press (ISSUE-DEC27.15-O351).
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val pressed = event.changes.filter { it.pressed }
                if (pressed.isEmpty()) return@awaitEachGesture
                if (mode == WindowGesture.UNDECIDED && event.changes.any { it.isConsumed }) return@awaitEachGesture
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

/** Fingers closer than this sideways give no zoom: a pinch along the time axis only. */
private val MIN_PINCH_GAP = 24.dp

/** How far from the cursor's line a drag still grabs it (ISSUE-DEC24.14-O308): about a fingertip. */
private val CURSOR_GRAB = 24.dp
