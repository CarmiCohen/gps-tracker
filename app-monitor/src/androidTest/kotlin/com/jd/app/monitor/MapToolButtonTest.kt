package com.jd.app.monitor

import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jd.core.ui.RevolutionTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** ISSUE-DEC13.2-O235: a map button shows whether its choice is on, so SENSOR or LOCAL is visibly the chosen one. */
@RunWith(AndroidJUnit4::class)
class MapToolButtonTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun choosingSensorOrLocalMarksOnlyTheChosenOne() {
        composeRule.setContent {
            RevolutionTheme {
                var mode by remember { mutableStateOf(MapFollowMode.AUTO) }
                Row {
                    MapToolButton(label = "SENSOR", symbol = "S", onClick = { mode = MapFollowMode.TRACKER }, color = Color.Green, selected = mode == MapFollowMode.TRACKER)
                    MapToolButton(label = "LOCAL", symbol = "L", onClick = { mode = MapFollowMode.VIEWER }, color = Color.Blue, selected = mode == MapFollowMode.VIEWER)
                }
            }
        }
        val sensor = composeRule.onNodeWithText("SENSOR")
        val local = composeRule.onNodeWithText("LOCAL")
        sensor.assertIsNotSelected(); local.assertIsNotSelected()

        sensor.performClick()
        sensor.assertIsSelected(); local.assertIsNotSelected()

        local.performClick()
        local.assertIsSelected(); sensor.assertIsNotSelected()
    }

    @Test
    fun anActionButtonIsNeverMarkedAndStillClicks() {
        var clicks = 0
        composeRule.setContent {
            RevolutionTheme {
                MapToolButton(label = "IN", symbol = "+", onClick = { clicks++ }, color = Color.Magenta)
            }
        }
        val zoomIn = composeRule.onNodeWithText("IN")
        zoomIn.assertIsNotSelected()
        zoomIn.performClick()
        zoomIn.assertIsNotSelected()
        assertEquals(1, clicks)
    }

    /** ISSUE-DEC22.6-O262: a zoom button is its magnifier alone; its name only describes it. */
    @Test
    fun aZoomButtonShowsNoTextAndIsNamedForTalkBack() {
        var clicks = 0
        composeRule.setContent {
            RevolutionTheme {
                MapToolButton(icon = MapZoomIcons.ZoomIn, label = "Zoom in", onClick = { clicks++ }, color = Color.Magenta, showLabel = false)
            }
        }
        composeRule.onNodeWithText("Zoom in").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Zoom in").performClick()
        assertEquals(1, clicks)
    }
}
