package com.jd.app.monitor

import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** ISSUE-DEC19.0-O257: the map's saved choices survive the red alarm screen drawn in its place. */
@RunWith(AndroidJUnit4::class)
class MapUnderAlarmTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun aChoiceMadeOnTheMapIsKeptAfterTheAlarmScreenCloses() {
        var isAlarmShown by mutableStateOf(false)
        composeRule.setContent {
            MapUnderAlarm(isAlarmShown, alarm = { Text("ALARM") }) {
                var areButtonsShown by rememberSaveable { mutableStateOf(true) }
                Button(onClick = { areButtonsShown = !areButtonsShown }) {
                    Text(if (areButtonsShown) "buttons shown" else "buttons hidden")
                }
            }
        }
        composeRule.onNodeWithText("buttons shown").performClick()
        composeRule.onNodeWithText("buttons hidden").assertExists()

        isAlarmShown = true
        composeRule.onNodeWithText("ALARM").assertExists()
        composeRule.onNodeWithText("buttons hidden").assertDoesNotExist()

        isAlarmShown = false
        composeRule.onNodeWithText("buttons hidden").assertExists()
    }
}
