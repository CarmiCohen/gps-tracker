package com.jd.core.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The Events list and the Graphs follow the app's language (ISSUE-NOV25.22-O152): on a right-to-left screen a period
 * chip such as "24 h" still reads left to right, while a Hebrew filter reads right to left.
 */
@RunWith(AndroidJUnit4::class)
class EventChipDirectionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun direction(label: String): ResolvedTextDirection {
        composeRule.setContent {
            RevolutionTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    EventChip(label, isOn = false, onClick = {})
                }
            }
        }
        val layouts = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText(label).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
        return layouts.single().getParagraphDirection(0)
    }

    @Test
    fun aPeriodReadsLeftToRightOnARightToLeftScreen() {
        assertEquals(ResolvedTextDirection.Ltr, direction("24 h"))
    }

    @Test
    fun aHebrewFilterReadsRightToLeft() {
        assertEquals(ResolvedTextDirection.Rtl, direction("הכל"))
    }
}
