package com.jd.app.monitor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-NOV27.30-O172: a paired Monitor starts its session after a reboot or an app update, an unpaired one does not. */
class MonitorBootReceiverTest {

    @Test
    fun aPairedMonitorStartsAfterARebootOrAnUpdate() {
        assertTrue(MonitorBootReceiver.startsSessionOn("android.intent.action.BOOT_COMPLETED", "T2"))
        assertTrue(MonitorBootReceiver.startsSessionOn("android.intent.action.MY_PACKAGE_REPLACED", "T2"))
    }

    /** ISSUE-DEC27.16-O354: a reboot starts the session before the first unlock. */
    @Test
    fun aPairedMonitorStartsBeforeTheFirstUnlock() {
        assertTrue(MonitorBootReceiver.startsSessionOn("android.intent.action.LOCKED_BOOT_COMPLETED", "T2"))
        assertFalse(MonitorBootReceiver.startsSessionOn("android.intent.action.LOCKED_BOOT_COMPLETED", null))
        assertEquals("System reboot, before the first unlock", MonitorBootReceiver.startReason("android.intent.action.LOCKED_BOOT_COMPLETED", wasForceStopped = false))
        // Android 15 sends it after a force-stop too.
        assertEquals("Start after a force-stop", MonitorBootReceiver.startReason("android.intent.action.LOCKED_BOOT_COMPLETED", wasForceStopped = true))
    }

    @Test
    fun anUnpairedMonitorStaysStopped() {
        assertFalse(MonitorBootReceiver.startsSessionOn("android.intent.action.BOOT_COMPLETED", null))
        assertFalse(MonitorBootReceiver.startsSessionOn("android.intent.action.MY_PACKAGE_REPLACED", null))
    }

    @Test
    fun otherBroadcastsStartNothing() {
        assertFalse(MonitorBootReceiver.startsSessionOn(null, "T2"))
        assertFalse(MonitorBootReceiver.startsSessionOn("android.intent.action.PACKAGE_REPLACED", "T2"))
    }

    /** ISSUE-DEC2.3-O191: Android 15's `BOOT_COMPLETED` after a force-stop is not logged as a reboot. */
    @Test
    fun theLogNamesWhatStartedTheSession() {
        assertEquals("System reboot", MonitorBootReceiver.startReason("android.intent.action.BOOT_COMPLETED", wasForceStopped = false))
        assertEquals("Start after a force-stop", MonitorBootReceiver.startReason("android.intent.action.BOOT_COMPLETED", wasForceStopped = true))
        assertEquals("App update", MonitorBootReceiver.startReason("android.intent.action.MY_PACKAGE_REPLACED", wasForceStopped = false))
    }
}
