package com.jd.app.monitor

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jd.core.shared.ChaseCommand
import com.jd.core.ui.RevolutionTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * ISSUE-DEC22.7-O264 stage 2: a tap on the strip's chase chip opens the chase command, not the strip's own target, and
 * the dialog sends the picked command.
 */
@RunWith(AndroidJUnit4::class)
class ChaseCommandUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun theChaseChipOpensTheCommandAndTheOtherChipsTheStripTarget() {
        var stripTaps = 0
        var chaseTaps = 0
        composeRule.setContent {
            RevolutionTheme {
                StateStrip(
                    listOf(StateChip("FENCE", ChipStyle.NEW_EVENT), StateChip("AUTO CHASE", ChipStyle.CHASE_IDLE)),
                    onTap = { stripTaps++ },
                    onChaseTap = { chaseTaps++ }
                )
            }
        }
        composeRule.onNodeWithTag(CHASE_CHIP_TAG).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(0, 1), listOf(stripTaps, chaseTaps))
        // The strip's clickable merges its texts: the unmerged text node is the FENCE chip itself, not the strip's centre.
        composeRule.onNodeWithText("FENCE", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(1, 1), listOf(stripTaps, chaseTaps))
    }

    @Test
    fun theDialogShowsTheThreeCommandsAndSendsThePickedOne() {
        val picked = mutableListOf<ChaseCommand>()
        composeRule.setContent {
            RevolutionTheme { ChaseDialog(current = ChaseCommand.AUTO, onChoose = { picked += it }, onDismiss = {}) }
        }
        val activity = composeRule.activity
        composeRule.onNodeWithTag(CHASE_DIALOG_TAG).assertIsDisplayed()
        listOf(R.string.chase_auto, R.string.chase_on, R.string.chase_off).forEach {
            composeRule.onNodeWithText(activity.getString(it)).assertIsDisplayed()
        }
        composeRule.onNodeWithText(activity.getString(R.string.chase_off)).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(ChaseCommand.OFF), picked)
    }
}
