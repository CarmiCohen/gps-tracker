package com.jd.app.monitor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jd.core.ui.RevolutionTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The map's version label: level with the scale bar's bottom and below the lower button rows at any system font. */
@RunWith(AndroidJUnit4::class)
class MapVersionLabelLayoutTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val mapHeight = 300.dp

    private fun labelAtFontScale(fontScale: Float): Pair<Float, Float> {
        var scaleBottomDp = 0f
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                scaleBottomDp = SCALE_BAR_OFFSET_PX / density.density
                RevolutionTheme {
                    Box(Modifier.size(360.dp, mapHeight).testTag("map")) {
                        MapVersionLabel("Dec16.5", Modifier.align(AbsoluteAlignment.BottomLeft))
                    }
                }
            }
        }
        // Relative to the map box: the root can start under the status bar.
        val map = composeRule.onNodeWithTag("map").getUnclippedBoundsInRoot()
        val bounds = composeRule.onNodeWithTag(MAP_VERSION_LABEL_TAG).getUnclippedBoundsInRoot()
        return (bounds.top - map.top).value to (map.bottom.value - bounds.bottom.value - scaleBottomDp)
    }

    @Test
    fun labelStaysBelowTheLowerButtonsAtTheLargestSystemFont() {
        val (top, _) = labelAtFontScale(2f)
        val buttonsBottom = mapHeight.value - MAP_LOWER_BUTTONS_BOTTOM.value
        assertTrue("Label top $top must be below the buttons' bottom $buttonsBottom", top >= buttonsBottom)
    }

    @Test
    fun labelBottomIsLevelWithTheScaleBar() {
        val (_, offFromScale) = labelAtFontScale(1.3f)
        assertEquals("Label bottom must be level with the scale bar's bottom", 0f, offFromScale, 0.5f)
    }
}
