package com.jd.core.ui

import android.content.res.Configuration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.test.platform.app.InstrumentationRegistry
import com.jd.core.shared.UserText
import com.jd.core.shared.UserTextKey
import java.util.Locale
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
import com.jd.core.shared.GraphWindow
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
            // A title from strings.xml, as on a real screen: a plain value would be isolated (ISSUE-NOV25.22-O152).
            titleText = UserText(UserTextKey.GRAPHS_VIBRATION),
            unit = "g",
            lines = listOf(GraphLine(plainText("שיא"), GraphTone.MAIN, listOf(0.2f, 0.4f))),
            bands = emptyList(),
            minY = 0f,
            maxY = 7.5f,
            summaryText = plainText("0.4 g")
        )
        val state = GraphScreenState(
            startMs = 0L, endMs = 3_600_000L, sections = listOf(GraphSection(plainText("תנועה"), listOf(panel))),
            window = GraphWindow(ViewPeriod.HOUR.durationMs)
        )
        // Hebrew whatever the phone's language, so the title is Hebrew (רטט).
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val config = Configuration(base.resources.configuration).apply { setLocale(Locale.forLanguageTag("iw")) }
        val hebrew = base.createConfigurationContext(config)
        composeRule.setContent {
            RevolutionTheme(appColor = MonitorPurple) {
                CompositionLocalProvider(
                    LocalContext provides hebrew,
                    LocalConfiguration provides config,
                    LocalLayoutDirection provides LayoutDirection.Rtl
                ) {
                    GraphsOverlay(title = "גרפים", state = state, onPeriod = {}, onClose = {})
                }
            }
        }
    }

    private fun direction(text: String): ResolvedTextDirection {
        val layouts = mutableListOf<TextLayoutResult>()
        // Substring: on a Hebrew phone a plain value is wrapped in direction isolates (ISSUE-NOV25.22-O152).
        composeRule.onNodeWithText(text, substring = true).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
        return layouts.single().getParagraphDirection(0)
    }

    @Test
    fun theTitleStandsAtTheRightAndTheSummaryReadsLeftToRight() {
        assertEquals(ResolvedTextDirection.Rtl, direction("רטט (g)"))
        assertEquals(ResolvedTextDirection.Ltr, direction("0.4 g"))
        val width = composeRule.onRoot().getBoundsInRoot().right
        val title = composeRule.onNodeWithText("רטט (g)").getBoundsInRoot()
        val summary = composeRule.onNodeWithText("0.4 g", substring = true).getBoundsInRoot()
        assertTrue("title at the right, was at ${title.left} of $width", title.left > width / 2)
        // ISSUE-DEC22.7-O265: the summary on its own line under the title.
        assertTrue("summary under the title", summary.top >= title.bottom)
    }

    @Test
    fun theScaleStaysAtTheLeft() {
        val width = composeRule.onRoot().getBoundsInRoot().right
        // The scale 0 to 7.5 is labelled 0, 3, 6 (ISSUE-DEC23.7-O276).
        val scale = composeRule.onNodeWithText("6").getBoundsInRoot()
        assertTrue("scale at the left, was at ${scale.left} of $width", scale.left < width / 4)
    }
}
