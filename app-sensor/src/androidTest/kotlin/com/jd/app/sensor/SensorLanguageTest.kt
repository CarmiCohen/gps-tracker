package com.jd.app.sensor

import android.app.LocaleManager
import android.content.res.Configuration
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.jd.core.ui.AppLanguage
import com.jd.core.ui.HudState
import com.jd.core.ui.LANGUAGE_DIALOG_TAG
import com.jd.core.ui.LANGUAGE_ROW_TAG
import com.jd.core.ui.RevolutionTheme
import com.jd.core.ui.appLanguage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

/**
 * The Sensor's own language (ISSUE-DEC23.2-O272): the Setup dialog's Language row opens the shared dialog, a choice is
 * saved as Android's per-app language and the Sensor's texts follow it; in Hebrew the console reads right to left.
 */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 33)
class SensorLanguageTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val locales get() = context.getSystemService(LocaleManager::class.java)

    /** The other tests check English texts (`HiltTestRunner` pins it for the run). */
    @After
    fun backToEnglish() {
        locales.applicationLocales = LocaleList.forLanguageTags("en")
    }

    private val tapped = mutableListOf<com.jd.core.ui.MenuPage>()

    @androidx.compose.runtime.Composable
    private fun Console(showSetupDialog: Boolean) {
        SensorAdminConsole(
            hudState = HudState(),
            isServiceRunning = true,
            serviceUptimeText = "00:01:04",
            trackerId = "S-A15",
            lastMonitorId = null,
            relayUrl = "https://relay.example",
            onSettingsClick = {},
            onEventsClick = {},
            onInfoClick = {},
            onGraphsClick = {},
            onOpenPhoneSetup = {},
            showSetupDialog = showSetupDialog,
            onSetupDialog = {},
            pageLinks = com.jd.core.ui.PageLinks(isMap = false, setupTint = com.jd.core.ui.SensorGreen) { tapped += it }
        )
    }

    private fun openLanguageDialog() {
        composeRule.setContent { RevolutionTheme { Console(showSetupDialog = true) } }
        composeRule.onNodeWithText("Language: English").assertExists()
        composeRule.onNode(hasText("CHANGE") and hasAnyAncestor(hasTestTag(LANGUAGE_ROW_TAG))).performClick()
        composeRule.onNodeWithTag(LANGUAGE_DIALOG_TAG).assertExists()
        listOf("The phone's language", "English", "עברית").forEach { composeRule.onNodeWithText(it).assertExists() }
    }

    @Test
    fun choosingHebrewSavesItAndTheSensorsTextsFollow() {
        openLanguageDialog()
        composeRule.onNodeWithText("עברית").performClick()
        composeRule.waitUntil(5_000) { context.getString(R.string.sensor_setup_title) == "הגדרות החיישן" }

        assertEquals(AppLanguage.HEBREW, appLanguage(context))
    }

    /** The Setup dialog's title carries the other pages' icons, as the pages' headers (ISSUE-DEC24.7-O297). */
    @Test
    fun setupDialogTitleLinksTheOtherPages() {
        composeRule.setContent { RevolutionTheme(appColor = com.jd.core.ui.SensorGreen) { Console(showSetupDialog = true) } }
        composeRule.onNodeWithTag(com.jd.core.ui.SETUP_DIALOG_TITLE_TAG).assertTextEquals("Sensor Setup")
        composeRule.onNodeWithTag(com.jd.core.ui.pageLinkTag(com.jd.core.ui.MenuPage.SETUP)).assertDoesNotExist()
        val others = com.jd.core.ui.MenuPage.entries.filter { it != com.jd.core.ui.MenuPage.SETUP }
        others.forEach { composeRule.onNodeWithTag(com.jd.core.ui.pageLinkTag(it)).performClick() }
        assertEquals(others, tapped)
        // Info is the title's icon only; Settings keeps its button (ISSUE-DEC24.8-O298).
        composeRule.onNodeWithText("INFO").assertDoesNotExist()
        composeRule.onNodeWithText("SETTINGS").assertExists()
    }

    @Test
    fun cancelKeepsTheLanguage() {
        openLanguageDialog()
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.waitForIdle()

        assertEquals(AppLanguage.ENGLISH, appLanguage(context))
    }

    /** The console in Hebrew: the Sensor's own and core-ui's texts in Hebrew, laid out right to left. */
    @Test
    fun theConsoleInHebrewShowsHebrewTexts() {
        val hebrew = Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag("iw")) }
        val hebrewContext = context.createConfigurationContext(hebrew)
        composeRule.setContent {
            CompositionLocalProvider(
                LocalContext provides hebrewContext,
                LocalConfiguration provides hebrew,
                LocalLayoutDirection provides LayoutDirection.Rtl
            ) {
                RevolutionTheme { Console(showSetupDialog = false) }
            }
        }
        composeRule.onNodeWithText("ניהול החיישן").assertExists()
        composeRule.onNodeWithText("השירות: פועל").assertExists()
        composeRule.onNodeWithText("עצור את השירות").assertExists()
        composeRule.onNodeWithContentDescription("הגדרות").assertExists()
        composeRule.onNodeWithContentDescription("גרפים").assertExists()
    }
}
