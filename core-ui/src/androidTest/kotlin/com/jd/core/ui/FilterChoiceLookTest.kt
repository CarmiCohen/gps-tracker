package com.jd.core.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.jd.core.shared.EventFilter
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The Events' three filters look alike: Alarms is no longer red (ISSUE-DEC24.10-O300). */
@RunWith(AndroidJUnit4::class)
class FilterChoiceLookTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun textColor(filter: EventFilter): Color {
        val layouts = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText(context.getString(filterLabel(filter)))
            .fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
        return layouts.single().layoutInput.style.color
    }

    private fun show(chosen: EventFilter) {
        composeRule.setContent {
            RevolutionTheme(appColor = MonitorPurple) {
                Row { EventFilter.entries.forEach { FilterChoice(it, chosen, onChoose = {}) } }
            }
        }
    }

    @Test
    fun anUnchosenAlarmsFilterLooksLikeTheOtherUnchosenOne() {
        show(EventFilter.MAIN)
        assertEquals(textColor(EventFilter.ALL), textColor(EventFilter.ALARMS))
    }

    @Test
    fun aChosenAlarmsFilterIsInTheAppsColour() {
        show(EventFilter.ALARMS)
        assertEquals(MonitorPurple, textColor(EventFilter.ALARMS))
    }
}
