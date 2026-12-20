package com.jd.app.monitor

import android.content.pm.ServiceInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ISSUE-NOV27.2-O170: the Monitor's own trail stayed almost empty (83 rows in 48 h on the S21FE) with a green GPS LED,
 * as it was recorded by the screen only and the session service had no location type; Android feeds no locations to an
 * app in the background without one.
 */
class OwnTrailSessionTest {
    private val dataSync = ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
    private val location = ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
    private val remoteMessaging = 0x200 // FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING
    private val api33 = 33

    @Test
    fun aFirstStartWithPermissionTriesLocationThenDataSync() {
        assertEquals(listOf(dataSync or location, dataSync), MonitorSessionService.sessionForegroundTypes(api33, true, isForeground = false))
    }

    @Test
    fun aFirstStartWithoutPermissionUsesDataSyncOnly() {
        assertEquals(listOf(dataSync), MonitorSessionService.sessionForegroundTypes(api33, false, isForeground = false))
    }

    @Test
    fun aRunningSessionOnlyTriesToGainLocation() {
        assertEquals(listOf(dataSync or location), MonitorSessionService.sessionForegroundTypes(api33, true, isForeground = true))
        assertEquals(emptyList<Int>(), MonitorSessionService.sessionForegroundTypes(api33, false, isForeground = true))
    }

    /** ISSUE-NOV27.30-O172: on API 34+ the base is remoteMessaging, allowed after a reboot, never dataSync. */
    @Test
    fun fromApi34TheBaseIsRemoteMessaging() {
        for (sdk in listOf(34, 35, 36)) {
            assertEquals(listOf(remoteMessaging or location, remoteMessaging), MonitorSessionService.sessionForegroundTypes(sdk, true, isForeground = false))
            assertEquals(listOf(remoteMessaging), MonitorSessionService.sessionForegroundTypes(sdk, false, isForeground = false))
            MonitorSessionService.sessionForegroundTypes(sdk, true, isForeground = false).forEach { assertEquals(0, it and dataSync) }
        }
    }

    /** ISSUE-NOV29.36-O176: a boot, push or sticky start takes location only with `Allow all the time`. */
    @Test
    fun aBackgroundStartTakesLocationOnlyWithAllTheTime() {
        for (sdk in listOf(30, 34, 36)) {
            assertTrue(MonitorSessionService.takesLocation(sdk, true, hasBackgroundLocation = true, startedInBackground = true))
            assertFalse(MonitorSessionService.takesLocation(sdk, true, hasBackgroundLocation = false, startedInBackground = true))
        }
    }

    @Test
    fun aStartFromTheScreenTakesLocationWithAnyGrant() {
        assertTrue(MonitorSessionService.takesLocation(36, true, hasBackgroundLocation = false, startedInBackground = false))
        assertFalse(MonitorSessionService.takesLocation(36, false, hasBackgroundLocation = false, startedInBackground = false))
    }

    /** Android 10 has no while-in-use limit for a location service started in the background. */
    @Test
    fun belowAndroid11ABackgroundStartNeedsNoAllTheTime() {
        assertTrue(MonitorSessionService.takesLocation(29, true, hasBackgroundLocation = false, startedInBackground = true))
        assertFalse(MonitorSessionService.takesLocation(29, false, hasBackgroundLocation = false, startedInBackground = true))
    }

    @Test
    fun noRowsAreFiledUnderAPlaceholderId() {
        assertFalse(OwnTrailRecorder.isRealMonitorId(com.jd.core.shared.ForensicIdentity.PENDING_ID))
        assertFalse(OwnTrailRecorder.isRealMonitorId("PENDING_IDENTITY"))
        assertFalse(OwnTrailRecorder.isRealMonitorId(" "))
        assertTrue(OwnTrailRecorder.isRealMonitorId("V"))
    }
}
