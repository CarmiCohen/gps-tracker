package com.jd.app.monitor

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jd.core.ui.RevolutionTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.max
import kotlin.math.min

/** The pairing screen draws the theme's background and its title reads on it (ISSUE-DEC2.2-O190). */
@RunWith(AndroidJUnit4::class)
class PairingScreenColorsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun contrast(a: Color, b: Color): Float {
        val la = a.luminance() + 0.05f
        val lb = b.luminance() + 0.05f
        return max(la, lb) / min(la, lb)
    }

    private fun checkTheme(dark: Boolean) {
        var background = Color.Unspecified
        composeRule.setContent {
            RevolutionTheme(appColor = com.jd.core.ui.MonitorPurple, darkTheme = dark, dynamicColor = false) {
                background = MaterialTheme.colorScheme.background
                PairingWizard(relayUrl = "wss://relay.example", monitorId = "V1", onPair = {}, onUpdateRelayUrl = {})
            }
        }
        val screen = composeRule.onNodeWithTag(PAIRING_SCREEN_TAG).captureToImage().toPixelMap()
        assertEquals("Screen corner", background, screen[1, 1])

        val title = composeRule.onNodeWithText("Welcome to the Monitor").captureToImage().toPixelMap()
        val best = (0 until title.width).maxOf { x -> (0 until title.height).maxOf { y -> contrast(title[x, y], background) } }
        assertTrue("Title contrast $best", best >= 4.5f)
    }

    @Test
    fun darkTheme_titleReadsOnTheThemeBackground() = checkTheme(dark = true)

    @Test
    fun lightTheme_titleReadsOnTheThemeBackground() = checkTheme(dark = false)
}
