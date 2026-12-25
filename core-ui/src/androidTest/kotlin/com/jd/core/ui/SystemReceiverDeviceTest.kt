package com.jd.core.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * ISSUE-DEC25.8-O320: the phone's sticky SIM_STATE_CHANGED reaches a receiver registered by [registerSystemReceiver].
 * Below Android 13 ContextCompat's unexported flag drops it ("Permission Denial" in the log); the Redmi (Android 12)
 * is the phone that shows the difference. Skipped where the phone keeps no sticky SIM state (the A15, Android 14).
 */
@RunWith(AndroidJUnit4::class)
class SystemReceiverDeviceTest {

    @Test
    fun theStickySimStateReachesTheReceiver() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val received = CountDownLatch(1)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = received.countDown()
        }
        val sticky = registerSystemReceiver(context, receiver, IntentFilter(SIM_STATE_CHANGED))
        try {
            assumeTrue("The phone keeps no sticky SIM state to deliver", sticky != null)
            assertTrue("The SIM state did not reach the receiver", received.await(10, TimeUnit.SECONDS))
        } finally {
            context.unregisterReceiver(receiver)
        }
    }

    private companion object {
        const val SIM_STATE_CHANGED = "android.intent.action.SIM_STATE_CHANGED"
    }
}
