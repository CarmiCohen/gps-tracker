package com.jd.app.monitor

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import android.media.AudioTrack
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.jd.core.ui.RevolutionTheme
import com.jd.core.ui.texts
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Verifies Chapter 129.4 and 129.6 on the device: the real siren plays and stops, a forced maximum volume is restored,
 * the alarm channel cannot be lowered, and the alarm screen acknowledges (ISSUE-NOV5.2-O11).
 * The siren plays at gain 0, so the test phone stays silent.
 */
@RunWith(AndroidJUnit4::class)
class MonitorAlarmDeviceTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val siren = SirenPlayer(context)
    private val silent = SirenSound("Siren", gain = 0f, useAlarmStream = true, forceMaxVolume = false, vibrate = false)

    // The phone's own alarm volume, put back after each test.
    private val phoneAlarmVolume = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)

    @After
    fun tearDown() {
        siren.stop()
        audioManager.setStreamVolume(AudioManager.STREAM_ALARM, phoneAlarmVolume, 0)
    }

    @Test
    fun theSirenPlaysInALoopUntilStopped() {
        siren.play(silent)

        assertTrue(siren.isPlaying.value)
        assertEquals(AudioTrack.PLAYSTATE_PLAYING, siren.trackPlayState)
        Thread.sleep(2_500) // longer than one loop of the wave
        assertEquals(AudioTrack.PLAYSTATE_PLAYING, siren.trackPlayState)

        siren.stop()
        assertFalse(siren.isPlaying.value)
        assertNull(siren.trackPlayState)
    }

    @Test
    fun playingTheSameSoundAgainKeepsOneSiren() {
        siren.play(silent)
        siren.play(silent)
        assertEquals(silent, siren.currentSound)

        val pulse = silent.copy(waveType = "Pulse")
        siren.play(pulse)
        assertEquals(pulse, siren.currentSound)
        assertEquals(AudioTrack.PLAYSTATE_PLAYING, siren.trackPlayState)
    }

    @Test
    fun aForcedMaximumVolumeIsRestoredWhenTheSirenStops() {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        val before = if (phoneAlarmVolume in 1 until max) phoneAlarmVolume else max - 1
        audioManager.setStreamVolume(AudioManager.STREAM_ALARM, before, 0)

        siren.play(silent.copy(forceMaxVolume = true))
        assertEquals(max, audioManager.getStreamVolume(AudioManager.STREAM_ALARM))

        siren.stop()
        assertEquals(before, audioManager.getStreamVolume(AudioManager.STREAM_ALARM))
    }

    @Test
    fun theAlarmChannelIsHighAndTheLoweredLegacyChannelIsRemoved() {
        // The state found on installed phones: the shared channel lowered to low importance.
        notifications.createNotificationChannel(
            NotificationChannel(MonitorApp.LEGACY_CHANNEL_ID, "Critical Theft Alerts", NotificationManager.IMPORTANCE_LOW)
        )

        createMonitorNotificationChannels(context)

        assertNull(notifications.getNotificationChannel(MonitorApp.LEGACY_CHANNEL_ID))
        val alarm = notifications.getNotificationChannel(MonitorApp.ALARM_CHANNEL_ID)
        assertNotNull(alarm)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, alarm.importance)
        assertNull(alarm.sound)
        assertEquals(NotificationManager.IMPORTANCE_LOW, notifications.getNotificationChannel(MonitorApp.SESSION_CHANNEL_ID).importance)
    }

    @Test
    fun theAlarmScreenNamesEachAlarmAndAcknowledges() {
        var acknowledged = 0
        val pending = listOf(
            Alarm(AlarmType.POWER_DISCONNECTED, raisedAtMs = 0L, isActive = true, isAcknowledged = false),
            Alarm(AlarmType.TILT_ALERT, raisedAtMs = 0L, isActive = false, isAcknowledged = false)
        )
        composeRule.setContent {
            RevolutionTheme { AlarmAlertScreen(pending, trackerId = "T", onAcknowledge = { acknowledged++ }) }
        }

        composeRule.onNodeWithText("ALARM").assertExists()
        // The app's launcher name tells which Monitor copy alarms (ISSUE-DEC22.6-O262).
        composeRule.onNodeWithTag(ALARM_APP_NAME_TAG).assertTextEquals(com.jd.core.ui.appListName(context))
        composeRule.onNodeWithText(pending[0].description("T", context.texts())).assertExists()
        assertTrue(pending[0].descriptionText("T").english()!!.startsWith("Sensor T power disconnected since "))
        assertTrue(pending[1].descriptionText("T").english()!!.endsWith("(event ended)"))
        composeRule.onNodeWithText("ACKNOWLEDGE ALARM").performClick()
        assertEquals(1, acknowledged)
    }

    @Test
    fun silenceOnTheAlarmScreenOnlySilencesAndKeepsTheAlarmsShown() {
        var acknowledged = 0
        var silenced = 0
        val pending = listOf(Alarm(AlarmType.TILT_ALERT, raisedAtMs = 0L, isActive = true, isAcknowledged = false))
        composeRule.setContent {
            RevolutionTheme { AlarmAlertScreen(pending, trackerId = "T", onAcknowledge = { acknowledged++ }, onSilence = { silenced++ }) }
        }

        composeRule.onNodeWithText("SILENCE SIREN").performClick()
        assertEquals(1, silenced)
        assertEquals(0, acknowledged)
        composeRule.onNodeWithText(pending[0].description("T", context.texts())).assertExists()
    }

    /** ISSUE-DEC1.6-O188: in landscape three alarms squeezed ACKNOWLEDGE into a blank bar; the screen now scrolls. */
    @Test
    fun acknowledgeStaysReachableBehindManyAlarms() {
        var acknowledged = 0
        val pending = AlarmType.entries.take(12).map { Alarm(it, raisedAtMs = 0L, isActive = true, isAcknowledged = false) }
        composeRule.setContent {
            RevolutionTheme { AlarmAlertScreen(pending, trackerId = "T", onAcknowledge = { acknowledged++ }) }
        }

        composeRule.onNodeWithText("ACKNOWLEDGE ALARM").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(1, acknowledged)
    }

    /** ISSUE-DEC24.10-O302: over another app the alarm offers two acknowledgements: back, or open the Monitor. */
    @Test
    fun overAnotherAppTheAlarmAcknowledgesAndGoesBackOrOpensTheApp() {
        var back = 0
        var opened = 0
        val pending = listOf(Alarm(AlarmType.TILT_ALERT, raisedAtMs = 0L, isActive = true, isAcknowledged = false))
        composeRule.setContent {
            RevolutionTheme { AlarmAlertScreen(pending, trackerId = "T", onAcknowledge = { back++ }, onAcknowledgeAndOpen = { opened++ }) }
        }

        composeRule.onNodeWithText(context.getString(R.string.alarm_acknowledge)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.alarm_acknowledge_back)).performScrollTo().performClick()
        assertEquals(1 to 0, back to opened)
        composeRule.onNodeWithText(context.getString(R.string.alarm_acknowledge_open)).performScrollTo().performClick()
        assertEquals(1 to 1, back to opened)
    }

    /** ISSUE-DEC24.10-O302: in the Monitor itself the alarm keeps its one acknowledgement. */
    @Test
    fun inTheMonitorTheAlarmHasOneAcknowledgement() {
        val pending = listOf(Alarm(AlarmType.TILT_ALERT, raisedAtMs = 0L, isActive = true, isAcknowledged = false))
        composeRule.setContent {
            RevolutionTheme { AlarmAlertScreen(pending, trackerId = "T", onAcknowledge = {}) }
        }

        composeRule.onNodeWithText(context.getString(R.string.alarm_acknowledge)).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.alarm_acknowledge_back)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.alarm_acknowledge_open)).assertDoesNotExist()
    }

    /** ISSUE-DEC24.10-O302: opening the app brings the map's own task to the front, as the launcher does. */
    @Test
    fun openingTheAppTargetsTheMapInItsOwnTask() {
        val intent = openMonitorIntent(context)
        assertEquals(MonitorActivity::class.java.name, intent.component?.className)
        assertTrue(intent.flags and android.content.Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertTrue(intent.hasCategory(android.content.Intent.CATEGORY_LAUNCHER))
    }
}
