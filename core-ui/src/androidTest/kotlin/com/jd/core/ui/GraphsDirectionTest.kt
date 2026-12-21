package com.jd.core.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jd.core.shared.GraphLine
import com.jd.core.shared.GraphPanel
import com.jd.core.shared.GraphScreenState
import com.jd.core.shared.GraphSection
import com.jd.core.shared.GraphTone
import com.jd.core.shared.ViewPeriod
import com.jd.core.shared.plainText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The Graphs screen follows the app's language (ISSUE-NOV25.22-O152): on a right-to-left screen a panel's title stands
 * at the right and its summary of numbers reads left to right, while the scale and the time axis keep their
 * left-to-right order, the oldest time at the left.
 */
@RunWith(AndroidJUnit4::class)
class GraphsDirectionTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun show() {
        val panel = GraphPanel(
            titleText = plainText("רטט"),
            unit = "g",
            lines = listOf(GraphLine(plainText("שיא"), GraphTone.MAIN, listOf(0.2f, 0.4f))),
            band = emptyList(),
            bandLabelText = null,
            minY = 0f,
            maxY = 7.5f,
            summaryText = plainText("0.4 g")
        )
        val state = GraphScreenState(startMs = 0L, endMs = 3_600_000L, sections = listOf(GraphSection(plainText("תנועה"), listOf(panel))))
        composeRule.setContent {
            RevolutionTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    GraphsOverlay(title = "גרפים", state = state, period = ViewPeriod.HOUR, onPeriod = {}, onClose = {})
                }
            }
        }
    }

    private fun direction(text: String): ResolvedTextDirection {
        val layouts = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText(text).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
        return layouts.single().getParagraphDirection(0)
    }

    @Test
    fun theTitleStandsAtTheRightAndTheSummaryReadsLeftToRight() {
        assertEquals(ResolvedTextDirection.Rtl, direction("רטט (g)"))
        assertEquals(ResolvedTextDirection.Ltr, direction("0.4 g"))
        val title = composeRule.onNodeWithText("רטט (g)").getBoundsInRoot()
        val summary = composeRule.onNodeWithText("0.4 g").getBoundsInRoot()
        assertTrue("title right of the summary", title.left >= summary.right)
    }

    @Test
    fun theScaleStaysAtTheLeft() {
        val width = composeRule.onRoot().getBoundsInRoot().right
        val scale = composeRule.onNodeWithText("7.5").getBoundsInRoot()
        assertTrue("scale at the left, was at ${scale.left} of $width", scale.left < width / 4)
    }
}
