package com.jd.core.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jd.core.shared.GraphScreenState
import com.jd.core.shared.InfoScreenState
import com.jd.core.shared.ViewPeriod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The Events, Info and Graphs pages carry the menu's icons on their header line (Dec23.2): the main screen's and the
 * other pages', not their own; a tap names its page. Checked on a phone as narrow as the S21FE, at its font scale.
 */
@RunWith(AndroidJUnit4::class)
class OverlayHeaderIconTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val tapped = mutableListOf<MenuPage>()

    private fun show(appColor: Color = MonitorPurple, width: Dp = SCREEN_WIDTH, content: @Composable (PageLinks) -> Unit) {
        val links = PageLinks(isMap = appColor == MonitorPurple, setupTint = appColor) { tapped += it }
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 1.3f)) {
                RevolutionTheme(appColor = appColor) { Box(Modifier.width(width)) { content(links) } }
            }
        }
    }

    private fun assertLinks(title: String, own: MenuPage, width: Dp = SCREEN_WIDTH) {
        val text = composeRule.onNodeWithText(title).getBoundsInRoot()
        val layouts = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText(title).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        assertEquals("'$title' stays on one line", 1, layouts.single().lineCount)
        assertTrue("no icon of the page itself", composeRule.onAllNodes(androidx.compose.ui.test.hasTestTag(pageLinkTag(own))).fetchSemanticsNodes().isEmpty())
        MenuPage.entries.filter { it != own }.forEach { page ->
            val icon = composeRule.onNodeWithTag(pageLinkTag(page)).assertIsDisplayed().getBoundsInRoot()
            assertTrue("$page on the title's line", icon.top < text.bottom && icon.bottom > text.top)
            assertTrue("$page after the title", icon.left >= text.right)
            assertTrue("$page inside the screen: ${icon.right}", icon.right <= width)
            composeRule.onNodeWithTag(pageLinkTag(page)).performClick()
        }
        assertEquals(MenuPage.entries.filter { it != own }, tapped)
    }

    @Test
    fun infoLinksTheOtherPages() {
        show { DeviceInfoOverlay("INFO", InfoScreenState(), onClose = {}, pageLinks = it) }
        assertLinks("INFO", MenuPage.INFO)
    }

    @Test
    fun graphsLinkTheOtherPages() {
        show {
            GraphsOverlay(
                title = "GRAPHS",
                state = GraphScreenState(startMs = 0L, endMs = 3_600_000L, window = com.jd.core.shared.GraphWindow(ViewPeriod.HOUR.durationMs)),
                onPeriod = {},
                onClose = {},
                pageLinks = it
            )
        }
        assertLinks("GRAPHS", MenuPage.GRAPHS)
    }

    /**
     * The Setup dialog's title as the pages' headers, in each app's own colour (ISSUE-DEC24.7-O297): in the dialog's
     * title style and content width on the S21FE, the whole title on one line beside the icons (ISSUE-DEC24.9-O299).
     */
    private fun assertSetupTitle(appColor: Color, text: String) {
        show(appColor, DIALOG_WIDTH) {
            ProvideTextStyle(MaterialTheme.typography.headlineSmall) { SetupDialogTitle(text, it) }
        }
        assertLinks(text, MenuPage.SETUP, DIALOG_WIDTH)
        val layouts = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText(text).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        assertTrue("'$text' shown whole", !layouts.single().isLineEllipsized(0))
        val title = composeRule.onNodeWithTag(SETUP_DIALOG_TITLE_TAG).captureToImage().toPixelMap()
        val pixels = (0 until title.width).flatMap { x -> (0 until title.height).map { y -> title[x, y] } }
        assertTrue("the title drawn in $appColor", pixels.any { it == appColor })
        assertTrue("no white in the title", pixels.none { it == Color.White })
    }

    @Test
    fun monitorSetupTitleLinksTheOtherPagesInPurple() = assertSetupTitle(MonitorPurple, "Monitor Setup")

    @Test
    fun sensorSetupTitleLinksTheOtherPagesInGreen() = assertSetupTitle(SensorGreen, "Sensor Setup")

    @Test
    fun hebrewMonitorSetupTitleStaysOnOneLine() = assertSetupTitle(MonitorPurple, "הגדרות המוניטור")

    @Test
    fun hebrewSensorSetupTitleStaysOnOneLine() = assertSetupTitle(SensorGreen, "הגדרות החיישן")

    @Test
    fun eventsLinkTheOtherPages() {
        show { EventLogOverlay(events = emptyList(), showSource = true, onClear = {}, onClose = {}, pageLinks = it) }
        // The title is a resource, in the phone's language.
        val title = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.events_title)
        assertLinks(title, MenuPage.EVENTS)
    }

    private companion object {
        /** The S21FE's screen, and its Setup dialog's content (the dialog's margins and padding taken off). */
        val SCREEN_WIDTH = 339.dp
        val DIALOG_WIDTH = 272.dp
    }
}
