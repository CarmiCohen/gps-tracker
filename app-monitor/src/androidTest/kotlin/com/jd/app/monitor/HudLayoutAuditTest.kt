package com.jd.app.monitor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import com.jd.core.ui.HUD_TAG_ACCURACY
import com.jd.core.ui.HUD_TAG_AGE
import com.jd.core.ui.HUD_TAG_BATTERY
import com.jd.core.ui.HUD_TAG_ID
import com.jd.core.ui.HUD_TAG_SPEED
import com.jd.core.ui.HUD_TAG_TEMPERATURE
import com.jd.core.ui.HudLed
import com.jd.core.ui.hudColumns
import org.junit.Assert.assertEquals
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jd.core.ui.HudState
import com.jd.core.ui.LedState
import com.jd.core.ui.ownLeds
import com.jd.core.ui.HudStatusBar
import com.jd.core.ui.RevolutionTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Verifies Chapter 118.1 and 118.3: the HUD stays left-to-right and compact mode is shorter. */
@RunWith(AndroidJUnit4::class)
class HudLayoutAuditTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun hudStaysLeftToRightUnderRtlLayout() {
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                HudStatusBar(hudState = monitorLine)
            }
        }

        // TRK is the last LED since Nov19.5 (WDG and DAT are gone).
        val intLeft = composeRule.onNodeWithText("INT").getUnclippedBoundsInRoot().left
        val trkLeft = composeRule.onNodeWithText("TRK").getUnclippedBoundsInRoot().left
        assertTrue("INT must stay left of TRK under RTL", intLeft < trkLeft)
    }

    @Test
    fun speedStaysVisibleAtTheLargestSystemFont() {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                RevolutionTheme {
                    Box(Modifier.width(360.dp)) {
                        HudStatusBar(monitorLine.copy(speedKmh = 0f), compact = true)
                    }
                }
            }
        }

        val speed = composeRule.onNodeWithText("0.0 km/h").getUnclippedBoundsInRoot()
        assertTrue("Speed must keep its width", speed.right > speed.left)
        assertTrue("Speed must stay on screen", speed.right.value <= 360f)
    }

    @Test
    fun menuBarKeepsEveryActionVisibleWithLongIds() {
        composeRule.setContent {
            RevolutionTheme {
                Box(Modifier.width(320.dp)) {
                    MonitorMenuBar({}, {}, {}, {})
                }
            }
        }

        listOf("Setup", "Events", "Info", "Graphs").forEach { // no close X since ISSUE-NOV25.22-O151
            val bounds = composeRule.onNodeWithContentDescription(it).getUnclippedBoundsInRoot()
            assertTrue("$it must stay visible", bounds.right > bounds.left && bounds.right.value <= 320f)
        }
    }

    /**
     * The compact line is shorter and only as tall as its numbers plus its 1 dp gaps and the LED boxes' 1 dp padding
     * (the LEDs have the numbers' font since ISSUE-DEC24.3-O293): no inherited line height. Its
     * numbers are fitted to the free width (ISSUE-DEC1.1-O183), so a fixed share of the standard line, which grows
     * with the font scale instead, held only at the A15's font 1.3 (ISSUE-DEC17.4-O250); on a 384 dp phone at font 1.0.
     */
    @Test
    fun compactHudIsShorterThanStandardHud() {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1f)) {
                RevolutionTheme {
                    Column(Modifier.width(384.dp)) {
                        HudStatusBar(monitorLine, Modifier.testTag("standard"))
                        HudStatusBar(monitorLine, Modifier.testTag("compact"), compact = true)
                    }
                }
            }
        }

        val standard = composeRule.onNodeWithTag("standard").getUnclippedBoundsInRoot()
        val compact = composeRule.onNodeWithTag("compact").getUnclippedBoundsInRoot()
        val compactHeight = (compact.bottom - compact.top).value
        val standardHeight = (standard.bottom - standard.top).value
        val numbers = composeRule.onAllNodesWithTag(HUD_TAG_BATTERY).fetchSemanticsNodes()
            .map { it.boundsInRoot }
            .single { with(composeRule.density) { it.top.toDp() } >= compact.top }
        val numbersHeight = with(composeRule.density) { numbers.height.toDp() }.value
        assertTrue("Compact ${compactHeight}dp shorter than standard ${standardHeight}dp", compactHeight < standardHeight)
        assertTrue(
            "Compact ${compactHeight}dp only its numbers ${numbersHeight}dp, the 1 dp gaps and the LED padding",
            compactHeight <= numbersHeight + 2f + 2f + 0.5f
        )
    }

    /**
     * ISSUE-NOV25.25-O158: the Monitor's and the Sensor's lines form columns, also with the Sensor's line all `--`,
     * GPS its only LED, on a narrow phone at the capped large font; the Monitor's ID, age and speed wider than their
     * usual cells, which the shared [hudColumns] widen for both lines (ISSUE-DEC24.3-O293).
     */
    @Test
    fun monitorAndSensorFieldsStandInColumns() {
        val monitor = monitorLine.copy(selfId = "M-S21x", batteryLevel = 100, isCharging = true, tempCelsius = 29f,
            accuracyMeters = 5f, telemetryAgeSec = 1234L, speedKmh = 12.3f)
        val sensor = HudState(selfId = "T2", leds = listOf(HudLed("GPS", LedState.UNKNOWN)))
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.3f)) {
                RevolutionTheme {
                    Column(Modifier.width(333.dp)) {
                        val columns = hudColumns(listOf(monitor, sensor))
                        HudStatusBar(monitor, compact = true, columns = columns)
                        HudStatusBar(sensor, compact = true, columns = columns)
                    }
                }
            }
        }

        val gps = composeRule.onAllNodesWithText("GPS")
        assertEquals("GPS left", gps[0].getUnclippedBoundsInRoot().left.value, gps[1].getUnclippedBoundsInRoot().left.value, 0.5f)
        val leftAligned = listOf(HUD_TAG_ID)
        val rightAligned = listOf(HUD_TAG_BATTERY, HUD_TAG_TEMPERATURE, HUD_TAG_ACCURACY, HUD_TAG_AGE, HUD_TAG_SPEED)
        leftAligned.forEach { tag ->
            val (a, b) = composeRule.onAllNodesWithTag(tag).let { it[0].getUnclippedBoundsInRoot() to it[1].getUnclippedBoundsInRoot() }
            assertEquals("$tag left", a.left.value, b.left.value, 0.5f)
        }
        rightAligned.forEach { tag ->
            val (a, b) = composeRule.onAllNodesWithTag(tag).let { it[0].getUnclippedBoundsInRoot() to it[1].getUnclippedBoundsInRoot() }
            assertEquals("$tag right", a.right.value, b.right.value, 0.5f)
            assertTrue("$tag on screen", a.right.value <= 333f && b.right.value <= 333f)
        }
    }

    /**
     * The line's one font (ISSUE-DEC24.3-O293) grows into the free space: on a 384 dp phone the room left between the
     * LEDs and the numbers is under one half-sp step of the whole line, about 4% of its width at 12 sp.
     */
    @Test
    fun numbersFillTheSpaceAfterTheLeds() {
        val line = monitorLine.copy(selfId = "V", batteryLevel = 100, tempCelsius = 29f, accuracyMeters = 5f,
            telemetryAgeSec = 12L, speedKmh = 12.3f)
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1f)) {
                RevolutionTheme { Box(Modifier.width(384.dp)) { HudStatusBar(line, compact = true) } }
            }
        }

        val lastLed = composeRule.onNodeWithText("TRK").getUnclippedBoundsInRoot()
        val battery = composeRule.onNodeWithTag(HUD_TAG_BATTERY).getUnclippedBoundsInRoot()
        val speed = composeRule.onNodeWithTag(HUD_TAG_SPEED).getUnclippedBoundsInRoot()
        assertTrue("Gap LEDs to numbers ${battery.left - lastLed.right}", (battery.left - lastLed.right).value < 384f * 0.05f)
        assertEquals("LED labels as tall as the numbers", (battery.bottom - battery.top).value, (lastLed.bottom - lastLed.top).value, 0.5f)
        assertTrue("Speed on screen", speed.right.value <= 384f)
        assertEquals("Speed as tall as the numbers", (battery.bottom - battery.top).value, (speed.bottom - speed.top).value, 0.5f)
        val id = composeRule.onNodeWithTag(HUD_TAG_ID).getUnclippedBoundsInRoot()
        assertEquals("ID as tall as the LED labels", (lastLed.bottom - lastLed.top).value, (id.bottom - id.top).value, 0.5f)
    }

    /**
     * ISSUE-DEC1.2-O185: the state strip's widest chips stay clear of the settings toggle on a 360 dp phone at the capped
     * large font; since ISSUE-DEC22.7-O264 every chip is shown, the strip wrapping onto more lines, the chase chip last.
     */
    @Test
    fun stateStripStaysClearOfTheSettingsToggle() {
        val chips = listOf(
            StateChip("FORCED OFF", ChipStyle.ALARM),
            StateChip("POWER OFF", ChipStyle.ALARM),
            StateChip("BATT LOW", ChipStyle.ALARM),
            StateChip("VIBRATION", ChipStyle.NEW_EVENT),
            StateChip("FENCE", ChipStyle.NEW_EVENT),
            StateChip("SITTING 125m", ChipStyle.SITTING),
            StateChip("AUTO CHASE", ChipStyle.CHASE_IDLE)
        )
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                RevolutionTheme {
                    Box(Modifier.width(360.dp)) {
                        Box(Modifier.align(androidx.compose.ui.Alignment.TopCenter)
                            .padding(start = 8.dp, end = STATE_STRIP_END_GAP, top = 8.dp)) {
                            StateStrip(chips, onTap = {})
                        }
                    }
                }
            }
        }

        val strip = composeRule.onNodeWithTag(STATE_STRIP_TAG).getUnclippedBoundsInRoot()
        assertTrue("Strip right ${strip.right} clear of the toggle", strip.right.value <= 360f - STATE_STRIP_END_GAP.value)
        chips.forEach { chip ->
            val box = composeRule.onNodeWithText(chip.label, useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertTrue("${chip.label} inside the strip", box.left >= strip.left && box.right <= strip.right && box.bottom <= strip.bottom)
        }
        val first = composeRule.onNodeWithText("FORCED OFF", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val chase = composeRule.onNodeWithText("AUTO CHASE", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("Wrapped onto another line", chase.top >= first.bottom)
    }

    /** ISSUE-DEC24.10-O303: on the map in landscape the HUD's font grows no larger than 10 sp, also at font scale 1.3. */
    @Test
    fun aWideHudUnderTheLandscapeCapStaysAtTenSp() {
        fun ledFontOnScreen(capped: Boolean): Float {
            composeRule.setContent {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, 1.3f)) {
                    RevolutionTheme {
                        com.jd.core.ui.MaxTextSize(MAP_LANDSCAPE_MAX_TEXT_SP, enabled = capped) {
                            Box(Modifier.width(800.dp)) { HudStatusBar(monitorLine, compact = true) }
                        }
                    }
                }
            }
            val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            composeRule.onNodeWithText("INT", useUnmergedTree = true).fetchSemanticsNode()
                .config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!(layouts)
            return layouts.single().layoutInput.style.fontSize.value * 1.3f
        }
        val shown = ledFontOnScreen(capped = true)
        assertTrue("Capped: $shown", shown <= MAP_LANDSCAPE_MAX_TEXT_SP + 0.01f)
    }

    private val monitorLine = HudState(
        leds = ownLeds(isInternet = true, isRelayConnected = true, gps = LedState.OK, peerLabel = "TRK", peer = LedState.NOT_OK)
    )
}
