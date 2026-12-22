package com.jd.core.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jd.core.shared.GraphScreenState
import com.jd.core.shared.InfoScreenState
import com.jd.core.shared.ViewPeriod
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Info and Graphs show their main menu icon before the title (Dec22.8), so each screen reads as the menu item it came from. */
@RunWith(AndroidJUnit4::class)
class OverlayHeaderIconTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun assertIconBeforeTitle(title: String) {
        composeRule.onNodeWithTag(OVERLAY_HEADER_ICON_TAG).assertIsDisplayed()
        val icon = composeRule.onNodeWithTag(OVERLAY_HEADER_ICON_TAG).getBoundsInRoot()
        val text = composeRule.onNodeWithText(title).getBoundsInRoot()
        assertTrue("icon before the title: icon ${icon.right}, title ${text.left}", icon.right <= text.left)
        assertTrue("icon on the title's line", icon.top < text.bottom && icon.bottom > text.top)
    }

    @Test
    fun infoShowsItsMenuIcon() {
        composeRule.setContent { RevolutionTheme { DeviceInfoOverlay("INFO", InfoScreenState(), onClose = {}) } }
        assertIconBeforeTitle("INFO")
    }

    @Test
    fun graphsShowItsMenuIcon() {
        composeRule.setContent {
            RevolutionTheme {
                GraphsOverlay(title = "GRAPHS", state = GraphScreenState(startMs = 0L, endMs = 3_600_000L, period = ViewPeriod.HOUR), period = ViewPeriod.HOUR, onPeriod = {}, onClose = {})
            }
        }
        assertIconBeforeTitle("GRAPHS")
    }
}
