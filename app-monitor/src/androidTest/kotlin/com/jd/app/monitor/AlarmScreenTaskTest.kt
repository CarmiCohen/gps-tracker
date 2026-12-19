package com.jd.app.monitor

import android.content.ComponentName
import android.content.pm.ActivityInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * ISSUE-DEC19.0-O256: the alarm screen runs in a task of its own, apart from the map's, so removing it once acknowledged
 * brings back the screen shown before the alarm instead of sending the Monitor to the background.
 */
@RunWith(AndroidJUnit4::class)
class AlarmScreenTaskTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    // The flags-object overload needs API 33; the Redmi runs API 31.
    @Suppress("DEPRECATION")
    private fun info(activity: Class<*>): ActivityInfo =
        context.packageManager.getActivityInfo(ComponentName(context, activity), 0)

    @Test
    fun theAlarmScreenHasATaskOfItsOwnApartFromTheMap() {
        val alarm = info(AlarmOverlayActivity::class.java)
        val map = info(MonitorActivity::class.java)
        assertEquals(ActivityInfo.LAUNCH_SINGLE_INSTANCE, alarm.launchMode)
        assertNotEquals("The map's task affinity", map.taskAffinity, alarm.taskAffinity)
        assertTrue("Not listed in Recents", alarm.flags and ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS != 0)
    }
}
