package com.jd.app.monitor

import android.app.NotificationManager
import android.content.Context
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.jd.core.shared.DuplicateSensorChange
import com.jd.core.shared.DuplicateSensorNotice
import com.jd.core.shared.EventLevel
import com.jd.core.shared.EventRecorder
import com.jd.core.shared.UserText
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * ISSUE-DEC15.6-O244: on the device, the Monitor takes the two-Sensors notice by the relay link or by push through one
 * path: the same notice by both roads posts once, the end removes it, and a restarted process told the end removes the
 * notification it no longer knows it posted. Needs the notification permission
 * (`adb shell pm grant com.jd.app.monitor android.permission.POST_NOTIFICATIONS`).
 */
@RunWith(AndroidJUnit4::class)
class DuplicateSensorNoticeDeviceTest {

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val events = mutableListOf<EventLevel>()
    private val eventLog = object : EventRecorder {
        override fun record(level: EventLevel, text: UserText, kind: String?, atMs: Long?): String {
            events += level
            return events.size.toString()
        }
    }

    private fun shown() = notifications.activeNotifications.singleOrNull { it.id == DUPLICATE_SENSOR_NOTIFICATION_ID }

    /** The system server applies notify and cancel asynchronously: wait until the list shows the expected state. */
    private fun awaitShown(what: String, ok: (StatusBarNotification?) -> Boolean): StatusBarNotification? {
        val end = SystemClock.uptimeMillis() + 5_000
        while (true) {
            val n = shown()
            if (ok(n)) return n
            if (SystemClock.uptimeMillis() > end) fail("$what; shown: ${n?.id}")
            SystemClock.sleep(20)
        }
    }

    @Before
    fun setUp() = createMonitorNotificationChannels(context)

    @After
    fun tearDown() = notifications.cancel(DUPLICATE_SENSOR_NOTIFICATION_ID)

    @Test
    fun theSameNoticeByBothRoadsIsPostedOnceAndItsEndRemovesIt() {
        val warning = DuplicateSensorWarning()
        assertEquals(DuplicateSensorChange.Raised(DuplicateSensorNotice("T", 2)), warning.take(context, eventLog, DuplicateSensorNotice("T", 2)))
        val posted = awaitShown("posted") { it != null }
        assertNotNull(posted)
        assertEquals(MonitorApp.DUPLICATE_CHANNEL_ID, posted!!.notification.channelId)

        assertEquals("the other road", DuplicateSensorChange.None, warning.take(context, eventLog, DuplicateSensorNotice("T", 2)))
        assertEquals("not posted again", posted.postTime, shown()!!.postTime)

        assertEquals(DuplicateSensorChange.Cleared("T"), warning.take(context, eventLog, DuplicateSensorNotice("T", 1)))
        awaitShown("the end removes it") { it == null }
        assertEquals(listOf(EventLevel.WARNING, EventLevel.INFO), events)
    }

    @Test
    fun aRestartedProcessToldTheEndRemovesTheNotification() {
        DuplicateSensorWarning().take(context, eventLog, DuplicateSensorNotice("T", 2))
        awaitShown("posted") { it != null }
        val restarted = DuplicateSensorWarning() // Its state knows of no warning.
        assertEquals(DuplicateSensorChange.None, restarted.take(context, eventLog, DuplicateSensorNotice("T", 1)))
        awaitShown("the end removes it") { it == null }
        assertEquals("no end event without a known warning", listOf(EventLevel.WARNING), events)
    }
}
