package com.jd.core.ui

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * ISSUE-DEC22.10-O268: a period chip changes a frame or more before the state of the new period arrives. In that gap
 * the time axis followed the chip's step over the old span: 7 d with the 1 min step is 60 480 tick labels a graph, a
 * frame of 13 s and an ANR on the A15. The axis follows the span the state was built over (ISSUE-DEC24.2-O292).
 */
@RunWith(AndroidJUnit4::class)
class GraphsPeriodSwitchTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun countTexts(regex: Regex): Int = composeRule.onAllNodes(
        SemanticsMatcher("text matches $regex") { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { regex.matches(it.text) } == true
        }
    ).fetchSemanticsNodes().size

    @Test
    fun aWeekStateShownWhileTheMinuteChipIsChosenKeepsTheWeeksAxis() {
        val week = ViewPeriod.WEEK.durationMs
        val panel = GraphPanel(
            plainText("Battery"), "%", listOf(GraphLine(plainText("Level"), GraphTone.MAIN, listOf(50f, 60f))), emptyList(), 0f, 100f,
            plainText("60")
        )
        val state = GraphScreenState(
            startMs = 1_800_000_000_000L - week,
            endMs = 1_800_000_000_000L,
            sections = listOf(GraphSection(plainText("PHONE HEALTH"), listOf(panel))),
            // A window record out of step with the span built: the axis must follow the span.
            window = GraphWindow(ViewPeriod.MINUTE.durationMs)
        )
        val startedMs = System.currentTimeMillis()
        composeRule.setContent {
            RevolutionTheme(appColor = MonitorPurple) {
                GraphsOverlay(title = "GRAPHS", state = state, onPeriod = {}, onClose = {})
            }
        }
        composeRule.waitForIdle()
        val tookMs = System.currentTimeMillis() - startedMs
        val days = countTexts(Regex("""\d\d/\d\d"""))
        assertTrue("The week's day labels, at most one a day: $days", days in 1..8)
        assertEquals("No labels of the 1 min step (HH:mm:ss)", 0, countTexts(Regex("""\d\d:\d\d:\d\d""")))
        assertTrue("Drawn in a normal time, took $tookMs ms", tookMs < 5_000L)
    }
}
