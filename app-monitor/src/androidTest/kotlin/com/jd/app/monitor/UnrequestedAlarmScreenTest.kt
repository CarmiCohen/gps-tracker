package com.jd.app.monitor

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * ISSUE-DEC17.4-O250: the installed Monitor's live alarm starts its alarm screen during a run, with no test's Hilt
 * component; [HiltTestRunner] closes it instead of letting the run crash. No HiltAndroidRule here, as in that case.
 */
@RunWith(AndroidJUnit4::class)
class UnrequestedAlarmScreenTest {

    @Test
    fun anAlarmScreenNoTestAskedForClosesWithoutCrashingTheRun() {
        UnrequestedScreen.created = CountDownLatch(1)
        val context = InstrumentationRegistry.getInstrumentation().targetContext

        context.startActivity(Intent(context, AlarmOverlayActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

        assertTrue("The stand-in screen opened", UnrequestedScreen.created.await(10, TimeUnit.SECONDS))
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
    }
}
