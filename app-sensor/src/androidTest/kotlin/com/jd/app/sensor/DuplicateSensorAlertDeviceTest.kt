package com.jd.app.sensor

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.jd.core.shared.DuplicateSensorChange
import com.jd.core.shared.DuplicateSensorNotice
import com.jd.core.shared.EventLevel
import com.jd.core.shared.EventRecorder
import com.jd.core.shared.UserText
import com.jd.core.ui.DUPLICATE_SENSOR_BANNER_TAG
import com.jd.core.ui.DuplicateSensorBanner
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * ISSUE-DEC15.6-O244: on the device, the Sensor's two-Sensors warning posts an ongoing notification on its high
 * channel, a changed count updates it, the end removes it; the red banner shows the count and leads to the ID setting.
 * Needs the notification permission (`adb shell pm grant com.jd.app.sensor android.permission.POST_NOTIFICATIONS`).
 */
@RunWith(AndroidJUnit4::class)
class DuplicateSensorAlertDeviceTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val events = mutableListOf<Pair<EventLevel, String>>()
    private val eventLog = object : EventRecorder {
        override fun record(level: EventLevel, text: UserText, kind: String?, atMs: Long?): String {
            events += level to text.message()
            return events.size.toString()
        }
    }

    private fun shown() = notifications.activeNotifications.singleOrNull { it.id == DUPLICATE_SENSOR_NOTIFICATION_ID }

    private fun title(n: StatusBarNotification?) = n?.notification?.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()

    /** The system server applies notify and cancel asynchronously: wait until the list shows the expected state. */
    private fun awaitShown(what: String, ok: (StatusBarNotification?) -> Boolean): StatusBarNotification? {
        val end = SystemClock.uptimeMillis() + 5_000
        while (true) {
            val n = shown()
            if (ok(n)) return n
            if (SystemClock.uptimeMillis() > end) fail("$what; shown: ${title(n)}")
            SystemClock.sleep(20)
        }
    }

    @After
    fun tearDown() = notifications.cancel(DUPLICATE_SENSOR_NOTIFICATION_ID)

    @Test
    fun theWarningChannelIsHeadsUp() {
        // SensorApp creates it at start, as the instrumented app's Application.
        assertEquals(NotificationManager.IMPORTANCE_HIGH, notifications.getNotificationChannel(SensorApp.DUPLICATE_CHANNEL_ID).importance)
    }

    @Test
    fun aWarningIsPostedUpdatedAndRemoved() {
        announceDuplicateSensorChange(context, eventLog, DuplicateSensorChange.Raised(DuplicateSensorNotice("T", 2)))
        val raised = awaitShown("posted") { it != null }
        assertNotNull("posted", raised)
        assertEquals(SensorApp.DUPLICATE_CHANNEL_ID, raised!!.notification.channelId)
        assertTrue("stays until the end", raised.isOngoing)
        assertEquals("2 phones are the Sensor 'T'", title(raised))
        assertEquals(EventLevel.WARNING, events.single().first)

        announceDuplicateSensorChange(context, eventLog, DuplicateSensorChange.Changed(DuplicateSensorNotice("T", 3)))
        awaitShown("updated to 3") { title(it) == "3 phones are the Sensor 'T'" }

        announceDuplicateSensorChange(context, eventLog, DuplicateSensorChange.None)
        assertEquals("nothing to announce: no event", 2, events.size)

        announceDuplicateSensorChange(context, eventLog, DuplicateSensorChange.Cleared("T"))
        awaitShown("the end removes it") { it == null }
        assertEquals(EventLevel.INFO, events.last().first)
    }

    @Test
    fun theBannerShowsTheCountAndLeadsToTheIdSetting() {
        var opened = 0
        compose.setContent {
            DuplicateSensorBanner(DuplicateSensorNotice("T", 2), "Their rows mix.", actionLabel = "Change ID", onAction = { opened++ })
        }
        compose.onNodeWithTag(DUPLICATE_SENSOR_BANNER_TAG).assertIsDisplayed()
        compose.onNodeWithText("2 phones are the Sensor 'T'").assertIsDisplayed()
        compose.onNodeWithText("Change ID").performClick()
        assertEquals(1, opened)
    }
}
