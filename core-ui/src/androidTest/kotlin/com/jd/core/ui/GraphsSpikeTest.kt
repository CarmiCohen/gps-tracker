package com.jd.core.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jd.core.shared.GraphLine
import com.jd.core.shared.GraphPanel
import com.jd.core.shared.GraphScreenState
import com.jd.core.shared.GraphSection
import com.jd.core.shared.GraphTone
import com.jd.core.shared.GraphWindow
import com.jd.core.shared.ViewPeriod
import com.jd.core.shared.plainText
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * ISSUE-DEC22.10-O267: points above a graph's scale (a spike over the usual values) are drawn dashed on its top edge,
 * the usual values solid at their height.
 */
@RunWith(AndroidJUnit4::class)
class GraphsSpikeTest {

    @get:Rule
    val composeRule = createComposeRule()

    /** 60 points: 0 to 19 and 40 to 59 at 300 (the middle of 0 to 600), 20 to 39 at 9555, above the scale. */
    private val points: List<Float?> = List(60) { if (it in 20..39) 9555f else 300f }

    private fun isLine(color: Color) = listOf(color.red - MonitorPurple.red, color.green - MonitorPurple.green, color.blue - MonitorPurple.blue)
        .all { abs(it) < 0.2f }

    /** The share of line-coloured pixels in [row] over the points [from]..[to]. */
    private fun PixelMap.share(row: Int, from: Int, to: Int): Float {
        val step = width / 60f
        val columns = ((from * step).roundToInt()..((to + 1) * step).roundToInt().coerceAtMost(width - 1))
        return columns.count { isLine(this[it, row]) }.toFloat() / columns.count()
    }

    @Test
    fun aSpikeIsDashedOnTheTopEdgeAndTheUsualValuesSolidAtTheirHeight() {
        var inset = 0
        val panel = GraphPanel(
            titleText = plainText("Latency"),
            unit = "ms",
            lines = listOf(GraphLine(plainText("Round trip"), GraphTone.MAIN, points)),
            bands = emptyList(),
            minY = 0f,
            maxY = 600f,
            summaryText = plainText("Newest 300 · range 300 to 9555")
        )
        val state = GraphScreenState(
            startMs = 0L, endMs = 3_600_000L, sections = listOf(GraphSection(plainText("CONNECTION"), listOf(panel))),
            window = GraphWindow(ViewPeriod.HOUR.durationMs)
        )
        composeRule.setContent {
            inset = with(LocalDensity.current) { (graphLineWidth(GraphTone.MAIN, false).toPx() / 2).toInt() }
            RevolutionTheme(appColor = MonitorPurple) {
                GraphsOverlay(title = "Graphs", state = state, onPeriod = {}, onClose = {})
            }
        }
        val image = composeRule.onAllNodesWithTag(GRAPH_PLOT_TAG)[0].captureToImage().toPixelMap()
        val middle = image.height / 2
        val left = image.share(middle, 2, 17)
        val right = image.share(middle, 42, 57)
        assertTrue("the usual values solid at mid-height: $left, $right", left > 0.9f && right > 0.9f)
        val top = image.share(inset, 22, 37)
        assertTrue("the spike dashed on the top edge: $top", top in 0.25f..0.85f)
        assertTrue("no spike at mid-height", image.share(middle, 22, 37) < 0.1f)
    }
}
