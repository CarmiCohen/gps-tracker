package com.jd.app.monitor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jd.core.shared.GraphLine
import com.jd.core.shared.GraphPanel
import com.jd.core.shared.GraphScreenState
import com.jd.core.shared.GraphSection
import com.jd.core.shared.GraphTone
import com.jd.core.shared.ViewPeriod
import com.jd.core.shared.plainText
import com.jd.core.ui.GraphsOverlay
import com.jd.core.ui.RevolutionTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** ISSUE-NOV25.25-O161: in landscape the Graphs' periods and notes form a side column beside the panels, as the Events list. */
@RunWith(AndroidJUnit4::class)
class GraphsLayoutTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val state = GraphScreenState(
        startMs = 0L,
        endMs = ViewPeriod.DAY.durationMs,
        sections = listOf(
            GraphSection(
                plainText("SENSOR"),
                listOf(
                    GraphPanel(
                        plainText("Battery"), "%", listOf(GraphLine(plainText("Level"), GraphTone.MAIN, listOf(50f, 60f))), emptyList(), null, 0f, 100f,
                        plainText("60%")
                    )
                )
            )
        ),
        noteText = plainText("A note"),
        focusMs = ViewPeriod.DAY.durationMs / 2
    )

    private fun show(width: Dp, height: Dp) {
        composeRule.setContent {
            RevolutionTheme {
                // Required, so a landscape size is kept on a phone held upright.
                Box(Modifier.requiredSize(width, height)) {
                    GraphsOverlay(title = "GRAPHS", state = state, period = ViewPeriod.DAY, onPeriod = {}, onClose = {})
                }
            }
        }
    }

    private fun bounds(text: String) = composeRule.onNodeWithText(text, substring = true).getUnclippedBoundsInRoot()

    @Test
    fun inLandscapeThePeriodsAndNotesAreBesideThePanels() {
        show(760.dp, 360.dp)
        val panel = bounds("Battery")
        listOf("GRAPHS", "1 h", "7 d", "Now", "A note", "Around the event").forEach {
            assertTrue("$it ${bounds(it)} should be left of the panels $panel", bounds(it).right <= panel.left)
        }
        // The panels start near the top, not below the periods.
        assertTrue("Panel top ${panel.top}", panel.top < bounds("7 d").top)
    }

    @Test
    fun inPortraitThePeriodsAndNotesAreAboveThePanels() {
        show(360.dp, 760.dp)
        val panel = bounds("Battery")
        listOf("GRAPHS", "1 h", "7 d", "Now", "A note").forEach {
            assertTrue("$it should be above the panels", bounds(it).bottom <= panel.top)
        }
    }
}
