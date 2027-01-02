package com.jd.core.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jd.core.shared.EventEntry
import com.jd.core.shared.EventFilter
import com.jd.core.shared.EventLevel
import com.jd.core.shared.EventSource
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The Monitor's Events page opens with the Sensor checkbox off: the Sensor's own events appear only once it is ticked. */
@RunWith(AndroidJUnit4::class)
class EventSensorChoiceTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val nowMs = System.currentTimeMillis()
    private val events = listOf(
        EventEntry("s", nowMs - 2_000L, EventSource.SENSOR, EventLevel.ALARM, "Sensor alarm row"),
        EventEntry("m", nowMs - 1_000L, EventSource.MONITOR, EventLevel.ALARM, "Monitor alarm row")
    )

    @Test
    fun sensorEventsHiddenUntilTheCheckboxIsTicked() {
        composeRule.setContent {
            RevolutionTheme(appColor = MonitorPurple) {
                Box(Modifier.width(339.dp).height(600.dp)) {
                    EventLogOverlay(events = events, showSource = true, initialFilter = EventFilter.ALARMS, onClear = {}, onClose = {})
                }
            }
        }
        composeRule.onNodeWithText("Monitor alarm row").assertIsDisplayed()
        composeRule.onNodeWithText("Sensor alarm row").assertDoesNotExist()
        composeRule.onNodeWithTag(SENSOR_CHECKBOX_TAG).performClick()
        composeRule.onNodeWithText("Sensor alarm row").assertIsDisplayed()
    }
}
