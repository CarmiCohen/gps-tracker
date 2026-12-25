package com.jd.core.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.jd.core.shared.EventEntry
import com.jd.core.shared.EventLevel
import com.jd.core.shared.EventSource
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The Events list shows its newest row (ISSUE-DEC25.7-O319): the list kept its first row by key, so a row arriving, or
 * the rows a filter change added above, landed above the screen; seen on the A15 when All hid the `Ended:` and
 * `Sensor online` lines of a Sensor's return.
 */
@RunWith(AndroidJUnit4::class)
class EventListNewestTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val baseMs = System.currentTimeMillis() - 3_600_000L
    private val events = mutableStateOf((0 until ROWS).map { info(it) })

    private fun info(index: Int) =
        EventEntry("e$index", baseMs + index * 1_000L, EventSource.MONITOR, EventLevel.INFO, "Info row $index")

    private fun show() {
        composeRule.setContent {
            RevolutionTheme(appColor = MonitorPurple) {
                Box(Modifier.width(339.dp).height(600.dp)) {
                    EventLogOverlay(events = events.value, showSource = true, onClear = {}, onClose = {})
                }
            }
        }
        composeRule.onNodeWithText("Info row ${ROWS - 1}").assertIsDisplayed()
    }

    @Test
    fun rowArrivingAtTheTopIsShown() {
        show()
        events.value = events.value + info(ROWS)
        composeRule.onNodeWithText("Info row $ROWS").assertIsDisplayed()
    }

    @Test
    fun filterChangeOpensAtTheNewestRow() {
        events.value = events.value + EventEntry("d", baseMs + ROWS * 1_000L, EventSource.MONITOR, EventLevel.DETAIL, "Newest detail")
        show()
        val all = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.events_filter_all)
        composeRule.onNodeWithText(all).performClick()
        composeRule.onNodeWithText("Newest detail").assertIsDisplayed()
    }

    @Test
    fun listScrolledDownKeepsItsPlace() {
        show()
        composeRule.onNodeWithTag(EVENTS_LIST_TAG).performScrollToIndex(ROWS - 20)
        composeRule.onNodeWithText("Info row 19").assertIsDisplayed()
        events.value = events.value + info(ROWS)
        composeRule.onNodeWithText("Info row 19").assertIsDisplayed()
        composeRule.onNodeWithText("Info row $ROWS").assertDoesNotExist()
    }

    private companion object {
        const val ROWS = 40
    }
}
