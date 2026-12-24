package com.jd.core.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jd.core.shared.GraphLine
import com.jd.core.shared.GraphPanel
import com.jd.core.shared.GraphScreenState
import com.jd.core.shared.GraphSection
import com.jd.core.shared.GraphTone
import com.jd.core.shared.GraphWindow
import com.jd.core.shared.ViewPeriod
import com.jd.core.shared.plainText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * ISSUE-DEC24.2-O292: a pinch zooms the Graphs' time axis to a span no chip has, named beside the chips, and a drag
 * sideways moves the window back in time. ISSUE-DEC24.2-O291: the Sensor app draws its own graphs in its green.
 */
@RunWith(AndroidJUnit4::class)
class GraphsZoomTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var window by mutableStateOf(GraphWindow(ViewPeriod.SIX_HOURS.durationMs))

    private fun panel(title: String) = GraphPanel(
        titleText = plainText(title),
        unit = "",
        lines = listOf(GraphLine(plainText(title), GraphTone.MAIN, List(60) { 50f })),
        bands = emptyList(),
        minY = 0f,
        maxY = 100f,
        summaryText = plainText("Newest 50")
    )

    /** On a phone [widthDp] wide at [fontScale], the S21FE's 339 dp at 1.3 for the narrow tests. */
    private fun show(appColor: Color = MonitorPurple, widthDp: Int? = null, fontScale: Float? = null) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale ?: density.fontScale)) {
                Box(if (widthDp != null) Modifier.width(widthDp.dp) else Modifier) { overlay(appColor) }
            }
        }
    }

    @Composable
    private fun overlay(appColor: Color) {
        run {
            val nowMs = System.currentTimeMillis()
            val endMs = window.endAt(nowMs)
            val state = GraphScreenState(
                startMs = endMs - window.spanMs,
                endMs = endMs,
                sections = listOf(GraphSection(plainText("SECTION"), listOf(panel("One"), panel("Two")))),
                window = window
            )
            RevolutionTheme(appColor = appColor) {
                GraphsOverlay(title = "Graphs", state = state, onPeriod = {}, onClose = {}, onWindow = { change -> window = change(window) })
            }
        }
    }

    @Test
    fun fingersSpreadApartZoomInToASpanNamedBesideTheChips() {
        show()
        composeRule.onAllNodesWithTag(GRAPH_PLOT_TAG)[0].performTouchInput {
            pinch(
                start0 = Offset(centerX - 20f, centerY), end0 = Offset(left + 10f, centerY),
                start1 = Offset(centerX + 20f, centerY), end1 = Offset(right - 10f, centerY),
                durationMillis = 400
            )
        }
        composeRule.waitForIdle()
        assertTrue("zoomed in: ${window.spanMs}", window.spanMs < ViewPeriod.SIX_HOURS.durationMs / 2)
        assertTrue(window.spanMs >= GraphWindow.MIN_ZOOM_SPAN_MS)
        assertNotNull(composeRule.onNodeWithTag(GRAPH_SPAN_TAG).fetchSemanticsNode())
    }

    @Test
    fun onANarrowPhoneTheSpanLabelAndNowStayWhole() {
        // ISSUE-DEC24.13-O306: after the six periods the S21FE showed `4 s` of `9 min 14 s`, the rest off the screen.
        window = GraphWindow(554_000L, System.currentTimeMillis() - 3_600_000L)
        show(widthDp = 339, fontScale = 1.3f)
        composeRule.waitForIdle()
        listOf(GRAPH_SPAN_TAG, GRAPH_NOW_TAG).forEach { tag ->
            val node = composeRule.onNodeWithTag(tag).fetchSemanticsNode()
            assertEquals("$tag shown whole", node.size.width.toFloat(), node.boundsInRoot.width, 1f)
        }
    }

    @Test
    fun aDragToTheRightGoesBackInTimeAndKeepsTheSpan() {
        show()
        val beforeMs = System.currentTimeMillis()
        composeRule.onAllNodesWithTag(GRAPH_PLOT_TAG)[1].performTouchInput {
            swipe(Offset(left + width * 0.2f, centerY), Offset(left + width * 0.7f, centerY), durationMillis = 300)
        }
        composeRule.waitForIdle()
        val endMs = window.endMs
        assertNotNull("no longer live", endMs)
        assertEquals("the span is kept", ViewPeriod.SIX_HOURS.durationMs, window.spanMs)
        val backMs = beforeMs - endMs!!
        // Half the plot's width, about 3 h of the 6 h; the drag's touch slop takes a little.
        assertTrue("moved back about 3 h: $backMs ms", abs(backMs - 3 * 3_600_000L) < 3_600_000L)
    }

    @Test
    fun aDragStartingOnTheCursorMovesTheCursorNotTheWindow() {
        // ISSUE-DEC24.14-O308: after a pinch, dragging the dashed line moved the whole window with it.
        show()
        val plot = composeRule.onAllNodesWithTag(GRAPH_PLOT_TAG)[1]
        plot.performTouchInput { click(Offset(left + width * 0.3f, centerY)) }
        // A tap is taken once no second tap of a double tap follows.
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.waitForIdle()
        val before = composeRule.onNodeWithTag(GRAPH_CURSOR_TAG).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
        plot.performTouchInput {
            swipe(Offset(left + width * 0.3f, centerY), Offset(left + width * 0.7f, centerY), durationMillis = 300)
        }
        composeRule.waitForIdle()
        assertTrue("the window stays live", window.isLive)
        val after = composeRule.onNodeWithTag(GRAPH_CURSOR_TAG).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
        assertNotEquals("the cursor moved", before, after)
    }

    @Test
    fun theSensorAppDrawsItsOwnGraphInItsGreen() {
        show(appColor = SensorGreen)
        val image = composeRule.onAllNodesWithTag(GRAPH_PLOT_TAG)[0].captureToImage().toPixelMap()
        fun near(a: Color, b: Color) = abs(a.red - b.red) < 0.15f && abs(a.green - b.green) < 0.15f && abs(a.blue - b.blue) < 0.15f
        var green = 0
        var purple = 0
        for (x in 0 until image.width) for (y in 0 until image.height) {
            val pixel = image[x, y]
            if (near(pixel, SensorGreen)) green++
            if (near(pixel, MonitorPurple)) purple++
        }
        assertTrue("its line in green: $green px", green > image.width / 2)
        assertEquals("no purple", 0, purple)
    }
}
