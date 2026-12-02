package com.jd.app.monitor

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jd.core.ui.SAFE_AREA_TAG
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * ISSUE-DEC2.0-O189: on targetSdk 35 the Monitor's window reaches under the system bars, and its screens are laid
 * out exactly in the safe area between them, with light navigation bar icons over the black bar background.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class EdgeToEdgeLayoutTest {

    @get:Rule(order = 0)
    var hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MonitorActivity>()

    @Before
    fun init() {
        hiltRule.inject()
    }

    @Test
    fun screensFillTheSafeAreaBetweenTheSystemBars() {
        composeRule.waitForIdle()
        val decor = composeRule.activity.window.decorView
        val insets = ViewCompat.getRootWindowInsets(decor)!!
            .getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        assertTrue("edge-to-edge must report a status bar inset", insets.top > 0)

        val area = composeRule.onNodeWithTag(SAFE_AREA_TAG).fetchSemanticsNode().boundsInWindow
        fun near(expected: Int, actual: Float, what: String) =
            assertTrue("$what: expected $expected px, found $actual", abs(expected - actual) <= 1f)
        near(insets.top, area.top, "safe area top")
        near(insets.left, area.left, "safe area left")
        near(decor.width - insets.right, area.right, "safe area right")
        near(decor.height - insets.bottom, area.bottom, "safe area bottom")
    }

    @Test
    fun navigationBarIconsStayLight() {
        composeRule.waitForIdle()
        val activity = composeRule.activity
        val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        assertFalse("the navigation bar's icons must be light over the black bar", controller.isAppearanceLightNavigationBars)
    }
}
