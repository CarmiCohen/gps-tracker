package com.jd.app.monitor

import android.app.LocaleManager
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.jd.core.shared.AlertSettings
import com.jd.core.ui.AppLanguage
import com.jd.core.ui.LANGUAGE_DIALOG_TAG
import com.jd.core.ui.LANGUAGE_ROW_TAG
import com.jd.core.ui.appLanguage
import com.jd.core.ui.HudState
import com.jd.core.ui.RevolutionTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Setup's Language row opens the Monitor's own dialog (ISSUE-DEC21.6-O259): the phone's language, English, עברית;
 * a choice is saved as Android's per-app language and the Monitor's texts follow it, Cancel changes nothing.
 */
@RunWith(AndroidJUnit4::class)
class LanguageDialogTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val locales get() = context.getSystemService(LocaleManager::class.java)

    /** The other tests check English texts (`HiltTestRunner` pins it for the run). */
    @After
    fun backToEnglish() {
        locales.applicationLocales = LocaleList.forLanguageTags("en")
    }

    private fun openLanguageDialog() {
        composeRule.setContent {
            RevolutionTheme {
                MonitorScreen(
                    localHudState = HudState(),
                    remoteHudState = HudState(),
                    localPosition = null,
                    trackerId = "T",
                    monitorId = "M",
                    relayUrl = "https://relay.example",
                    trail = emptyList(),
                    localTrail = emptyList(),
                    alertSettings = AlertSettings(),
                    isSirenPlaying = false,
                    onUpdateAlertSettings = {},
                    onUpdateAlarmVolume = {},
                    onTestSiren = {},
                    onReset = {},
                    onUpdateRelayUrl = {},
                    events = emptyList()
                )
            }
        }
        composeRule.onNodeWithContentDescription("Setup").performClick()
        composeRule.onNodeWithText("Language: English").performScrollTo().assertExists()
        composeRule.onNode(hasText("CHANGE") and hasAnyAncestor(hasTestTag(LANGUAGE_ROW_TAG))).performClick()
        composeRule.onNodeWithTag(LANGUAGE_DIALOG_TAG).assertExists()
        listOf("The phone's language", "English", "עברית").forEach { composeRule.onNodeWithText(it).assertExists() }
    }

    @Test
    fun choosingHebrewSavesItAndTheTextsFollow() {
        openLanguageDialog()
        composeRule.onNodeWithText("עברית").performClick()
        composeRule.waitUntil(5_000) { context.getString(com.jd.core.ui.R.string.language_title) == "שפה" }

        assertEquals(AppLanguage.HEBREW, appLanguage(context))
    }

    @Test
    fun choosingThePhonesLanguageClearsTheAppsOwn() {
        openLanguageDialog()
        composeRule.onNodeWithText("The phone's language").performClick()
        composeRule.waitUntil(5_000) { locales.applicationLocales.isEmpty }

        assertEquals(AppLanguage.PHONE, appLanguage(context))
    }

    @Test
    fun cancelKeepsTheLanguage() {
        openLanguageDialog()
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.waitForIdle()

        assertEquals(AppLanguage.ENGLISH, appLanguage(context))
        composeRule.onNodeWithText("Language: English").assertExists()
    }
}
