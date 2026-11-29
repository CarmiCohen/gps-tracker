package com.jd.app.monitor

import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jd.core.shared.AlertSettings
import com.jd.core.ui.AlarmSoundOverlay
import com.jd.core.ui.AlertManagementOverlay
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The Alerts and Siren setup screens have no empty gaps between their rows (Nov29.42). */
@RunWith(AndroidJUnit4::class)
class CompactSetupScreensTest {

    @get:Rule
    val composeRule = createComposeRule()

    /** Space between [upper]'s bottom and [lower]'s top. */
    private fun gap(upper: String, lower: String): Dp {
        val up = composeRule.onNodeWithText(upper).performScrollTo().getBoundsInRoot()
        val low = composeRule.onNodeWithText(lower).performScrollTo().getBoundsInRoot()
        return low.top - up.bottom
    }

    @Test
    fun alertsScreen_sectionFollowsTheOneToggleRowWithoutAGap() {
        composeRule.setContent { AlertManagementOverlay(AlertSettings(), {}, {}) }
        // Between the two headings there is one toggle row (at most 56 dp) and nothing else.
        val g = gap("SYSTEM INTEGRITY ALARMS", "TAMPER SUSPICION")
        assertTrue("Gap $g", g <= 57.dp)
    }

    @Test
    fun sirenScreen_chipsFollowTheHeadingWithoutAGap() {
        composeRule.setContent { AlarmSoundOverlay(AlertSettings(useCustomVolume = false), false, {}, {}, {}, {}) }
        // Between the heading and the note there is only the chip row (48 dp touch height).
        val g = gap("VOLUME CONTROL MODE", "Using system alarm stream volume levels.")
        assertTrue("Gap $g", g <= 49.dp)
    }
}
