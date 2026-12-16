package com.jd.app.monitor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jd.core.shared.GeofenceConfig
import com.jd.core.ui.RevolutionTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The map's bottom panels at the largest system font on a 339 dp wide map (the S21FE at its display size): no word
 * broken, the titles on one line, and with the gear closed full width above the version name and the scale.
 */
@RunWith(AndroidJUnit4::class)
class MapBottomPanelLayoutTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val mapWidth = 339.dp
    private val mapHeight = 600.dp

    private fun showPanel(buttonsVisible: Boolean, panel: @androidx.compose.runtime.Composable (Modifier) -> Unit) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                RevolutionTheme {
                    Box(Modifier.size(mapWidth, mapHeight).testTag("map")) {
                        MapBottomPanel(buttonsVisible) { placement -> panel(placement.testTag("panel")) }
                    }
                }
            }
        }
    }

    private fun SemanticsNodeInteraction.layout(): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.first()
    }

    @Test
    fun daysBarKeepsViewingWholeWithTheButtonsShown() {
        showPanel(buttonsVisible = true) { ViewedDaysBar(listOf(ViewedDay("Dec14", emptyList())), {}, {}, it) }
        val layout = composeRule.onNodeWithText("Viewing", substring = true).layout()
        assertTrue("'Viewing:' must not be broken", layout.getLineEnd(0) >= "Viewing:".length)
    }

    @Test
    fun radiusEditorTitleAndLabelOnOneLineWithTheButtonsShown() {
        showPanel(buttonsVisible = true) { HomeRadiusEditor(50.0, {}, {}, it) }
        assertEquals(1, composeRule.onNodeWithText("RADIUS: 50 m").layout().lineCount)
        assertEquals(1, composeRule.onNodeWithText("Metres").layout().lineCount)
    }

    @Test
    fun homeEditorTitleOnOneLineWithTheButtonsShown() {
        showPanel(buttonsVisible = true) { HomePointEditor(GeofenceConfig(), {}, {}, it) }
        assertEquals(1, composeRule.onNodeWithText("HOME", substring = true).layout().lineCount)
    }

    @Test
    fun withTheGearClosedThePanelIsFullWidthAboveTheVersionNameAndScale() {
        showPanel(buttonsVisible = false) { HomeRadiusEditor(50.0, {}, {}, it) }
        val map = composeRule.onNodeWithTag("map").getUnclippedBoundsInRoot()
        val panel = composeRule.onNodeWithTag("panel").getUnclippedBoundsInRoot()
        assertEquals("Start", 8f, (panel.left - map.left).value, 0.5f)
        assertEquals("Bottom gap", MAP_LOWER_BUTTONS_BOTTOM.value, (map.bottom - panel.bottom).value, 0.5f)
    }
}
