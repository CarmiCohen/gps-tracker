package com.jd.core.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jd.core.shared.InfoLine
import com.jd.core.shared.plainText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The Info screen follows the app's language (ISSUE-NOV25.22-O152): on a right-to-left screen the label stands at the
 * right, a value such as "4.2 V" still reads left to right and a Hebrew value right to left. The texts are built
 * as on a right-to-left phone whatever this phone's language; a whole value shows without isolate marks (ISSUE-DEC29.1-O365).
 */
@RunWith(AndroidJUnit4::class)
class InfoLineDirectionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun show(label: String, value: String) {
        composeRule.setContent {
            RevolutionTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    InfoLineRow(InfoLine(plainText(label), plainText(value)), isStale = false, texts = LocalContext.current.texts(rtl = true), onOpenSatellites = {})
                }
            }
        }
    }

    private fun direction(text: String): ResolvedTextDirection {
        val layouts = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText(text).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
        return layouts.single().getParagraphDirection(0)
    }

    @Test
    fun aNumberReadsLeftToRightAndTheLabelStandsAtTheRight() {
        show("סוללה", "4.2 V")
        assertEquals(ResolvedTextDirection.Ltr, direction("4.2 V"))
        assertEquals(ResolvedTextDirection.Rtl, direction("סוללה"))
        val label = composeRule.onNodeWithText("סוללה").getBoundsInRoot()
        val value = composeRule.onNodeWithText("4.2 V").getBoundsInRoot()
        assertTrue("label right of the value", label.left >= value.right)
    }

    @Test
    fun aHebrewValueReadsRightToLeft() {
        show("רשת", "סלולרי")
        assertEquals(ResolvedTextDirection.Rtl, direction("סלולרי"))
    }
}
