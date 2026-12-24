package com.jd.core.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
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

    private fun show(content: @Composable (PageLinks) -> Unit) {
        val links = PageLinks(isMap = true, setupTint = MonitorPurple) { tapped += it }
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 1.3f)) {
                RevolutionTheme { Box(Modifier.width(339.dp)) { content(links) } }
            }
        }
    }

    private fun assertLinks(title: String, own: MenuPage) {
        val text = composeRule.onNodeWithText(title).getBoundsInRoot()
        val layouts = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText(title).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        assertEquals("'$title' stays on one line", 1, layouts.single().lineCount)
        assertTrue("no icon of the page itself", composeRule.onAllNodes(androidx.compose.ui.test.hasTestTag(pageLinkTag(own))).fetchSemanticsNodes().isEmpty())
        MenuPage.entries.filter { it != own }.forEach { page ->
            val icon = composeRule.onNodeWithTag(pageLinkTag(page)).assertIsDisplayed().getBoundsInRoot()
            assertTrue("$page on the title's line", icon.top < text.bottom && icon.bottom > text.top)
            assertTrue("$page after the title", icon.left >= text.right)
            assertTrue("$page inside the screen: ${icon.right}", icon.right <= 339.dp)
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

    @Test
    fun eventsLinkTheOtherPages() {
        show { EventLogOverlay(events = emptyList(), showSource = true, onClear = {}, onClose = {}, pageLinks = it) }
        // The title is a resource, in the phone's language.
        val title = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.events_title)
        assertLinks(title, MenuPage.EVENTS)
    }
}
