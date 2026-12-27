package com.jd.core.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jd.core.shared.ConnectionStrip
import com.jd.core.shared.GraphLine
import com.jd.core.shared.LinkPoint
import com.jd.core.shared.GraphPanel
import com.jd.core.shared.GraphScreenState
import com.jd.core.shared.GraphSection
import com.jd.core.shared.GraphTone
import com.jd.core.shared.GraphWindow
import com.jd.core.shared.ViewPeriod
import com.jd.core.shared.plainText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * ISSUE-DEC23.7-O276: a tap on a graph sets a gold dashed cursor at one time across all graphs, lined up although
 * their scales differ in width. ISSUE-DEC27.15-O351: only the Compact chip shows them compact without their texts, and
 * the Details chip in its place or Back return to the detailed view; no double tap or long press.
 */
@RunWith(AndroidJUnit4::class)
class GraphsCursorTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var closes = 0

    private fun panel(title: String, maxY: Float, summary: String) = GraphPanel(
        titleText = plainText(title),
        unit = "",
        lines = listOf(GraphLine(plainText(title), GraphTone.MAIN, List(60) { maxY / 2 }, decimals = 4)),
        bands = emptyList(),
        minY = 0f,
        maxY = maxY,
        summaryText = plainText(summary)
    )

    private fun show() {
        // Scales of different widths: 600 against 0.025.
        val state = GraphScreenState(
            startMs = 0L,
            endMs = 3_600_000L,
            sections = listOf(GraphSection(plainText("SECTION"), listOf(panel("Latency", 600f, SUMMARY), panel("Vibration", 0.025f, "Newest 0.0125")))),
            connectionStrip = ConnectionStrip(List(60) { LinkPoint.CONNECTED }, plainText("Connected 100 %")),
            window = GraphWindow(ViewPeriod.HOUR.durationMs)
        )
        composeRule.setContent {
            RevolutionTheme(appColor = MonitorPurple) {
                GraphsOverlay(title = "Graphs", state = state, onPeriod = {}, onClose = { closes++ })
            }
        }
    }

    private fun plot(index: Int): SemanticsNodeInteraction = composeRule.onAllNodesWithTag(GRAPH_PLOT_TAG)[index]

    private fun isCursor(color: Color) = listOf(color.red - CURSOR_COLOR.red, color.green - CURSOR_COLOR.green, color.blue - CURSOR_COLOR.blue)
        .all { abs(it) < 0.15f }

    /** The share of rows with the cursor's colour within 2 px of [fraction] of the width. */
    private fun PixelMap.cursorShare(fraction: Float): Float {
        val center = (fraction * width).roundToInt()
        val columns = (center - 2..center + 2).filter { it in 0 until width }
        return (0 until height).count { row -> columns.any { isCursor(this[it, row]) } }.toFloat() / height
    }

    private fun tapFirstPlot(fraction: Float) {
        plot(0).performTouchInput { click(Offset(width * fraction, height / 2f)) }
        composeRule.waitForIdle()
    }

    /** The chips' texts in the phone's language: an English literal fails on a Hebrew phone (O275). */
    private val details: String get() = composeRule.activity.getString(R.string.graphs_details)
    private val compact: String get() = composeRule.activity.getString(R.string.graphs_compact)

    private fun openCompact() {
        composeRule.onNodeWithText(compact).performClick()
        composeRule.waitForIdle()
    }

    /** Shown texts are wrapped in direction marks, so they are matched as a part. */
    private fun isSummaryShown(): Boolean = composeRule.onAllNodesWithText(SUMMARY, substring = true).fetchSemanticsNodes().isNotEmpty()

    private fun isDetailsChipShown(): Boolean = composeRule.onAllNodesWithText(details).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun aTapSetsTheCursorAcrossAllGraphsLinedUpAndTheCompactChipSqueezesThem() {
        show()
        assertTrue("the detailed view shows the summaries", isSummaryShown())
        assertFalse("no Details chip in the detailed view", isDetailsChipShown())
        val detailedGap = plot(1).getBoundsInRoot().top - plot(0).getBoundsInRoot().top
        assertTrue("no strip title inside the strip in the detailed view", composeRule.onAllNodesWithTag(GRAPH_STRIP_TITLE_TAG).fetchSemanticsNodes().isEmpty())

        tapFirstPlot(0.25f)
        composeRule.onNodeWithTag(GRAPH_CURSOR_TAG).assertIsDisplayed()
        assertTrue("a tap keeps the detailed view", isSummaryShown())

        openCompact()
        assertFalse("the compact view hides the summaries", isSummaryShown())
        assertTrue("Details takes the Compact chip's place", composeRule.onAllNodesWithText(compact).fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithTag(GRAPH_STRIP_TITLE_TAG).assertIsDisplayed()
        val values = composeRule.onAllNodesWithTag(GRAPH_VALUE_TAG, useUnmergedTree = true).fetchSemanticsNodes()
            .map { node -> node.config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString { it.text } }
        assertEquals("each graph's value at the cursor", listOf("300.0000", "0.0125"), values)
        composeRule.onNodeWithText(details).assertIsDisplayed()
        composeRule.onNodeWithTag(GRAPH_CURSOR_TAG).assertIsDisplayed()
        val compactGap = plot(1).getBoundsInRoot().top - plot(0).getBoundsInRoot().top
        assertTrue("the graphs come closer: $detailedGap to $compactGap", compactGap < detailedGap * 0.8f)

        val first = plot(0).getBoundsInRoot()
        val second = plot(1).getBoundsInRoot()
        assertEquals("the plots start at one x", first.left.value, second.left.value, 0.5f)
        assertEquals("the plots are as wide", (first.right - first.left).value, (second.right - second.left).value, 0.5f)
        listOf(0, 1).forEach { index ->
            val share = plot(index).captureToImage().toPixelMap().cursorShare(0.25f)
            assertTrue("the cursor crosses graph $index at the tap: $share", share > 0.3f)
        }
    }

    @Test
    fun aHeldTapSetsTheCursorADoubleTapKeepsTheViewAndDetailsAndBackRestoreTheDetails() {
        show()
        tapFirstPlot(0.2f)
        val tapTime = composeRule.onNodeWithTag(GRAPH_CURSOR_TAG).text()

        // Held past a long press's timeout: a tap like any other, no cursor drag after it.
        plot(1).performTouchInput {
            down(Offset(width * 0.8f, height / 2f))
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100L)
            up()
        }
        composeRule.waitForIdle()
        assertNotEquals("the held tap moved the cursor", tapTime, composeRule.onNodeWithTag(GRAPH_CURSOR_TAG).text())
        listOf(0, 1).forEach { index ->
            val image = plot(index).captureToImage().toPixelMap()
            assertTrue("graph $index: the cursor at the held tap", image.cursorShare(0.8f) > 0.3f && image.cursorShare(0.2f) < 0.05f)
        }

        openCompact()
        plot(0).performTouchInput { doubleClick() }
        composeRule.waitForIdle()
        assertFalse("a double tap keeps the compact view", isSummaryShown())

        composeRule.onNodeWithText(details).performClick()
        composeRule.waitForIdle()
        assertTrue("the Details chip shows the summaries", isSummaryShown())
        assertFalse("the chip goes with the compact view", isDetailsChipShown())
        composeRule.onNodeWithText(compact).assertIsDisplayed()
        composeRule.onNodeWithTag(GRAPH_CURSOR_TAG).assertIsDisplayed()

        plot(0).performTouchInput { doubleClick() }
        composeRule.waitForIdle()
        assertTrue("a double tap keeps the detailed view", isSummaryShown())

        openCompact()
        assertFalse(isSummaryShown())
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        assertTrue("Back shows the summaries", isSummaryShown())
        assertEquals("the first Back leaves the compact view only", 0, closes)
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals("the second Back closes the page", 1, closes)
    }

    /** ISSUE-DEC27.14-O350: the compact view keeps only the Details chip and the cursor's time above the graphs. */
    @Test
    fun theCompactViewHidesTheHeaderAndPeriodsKeepingDetailsAndTheCursorTime() {
        show()
        val summaryChip = composeRule.activity.getString(R.string.graphs_summary)
        fun isShown(text: String) = composeRule.onAllNodesWithText(text, substring = true, ignoreCase = true).fetchSemanticsNodes().isNotEmpty()
        val headerTexts = listOf("Graphs", summaryChip, ViewPeriod.HOUR.label)
        headerTexts.forEach { assertTrue("the detailed view shows $it", isShown(it)) }

        tapFirstPlot(0.5f)
        openCompact()
        headerTexts.forEach { assertFalse("the compact view hides $it", isShown(it)) }
        composeRule.onNodeWithText(details).assertIsDisplayed()
        composeRule.onNodeWithTag(GRAPH_CURSOR_TAG).assertIsDisplayed()

        composeRule.onNodeWithText(details).performClick()
        composeRule.waitForIdle()
        headerTexts.forEach { assertTrue("Details brings back $it", isShown(it)) }
    }

    private fun SemanticsNodeInteraction.text(): String =
        fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString { it.text }

    private companion object {
        const val SUMMARY = "Newest 300"
    }
}
