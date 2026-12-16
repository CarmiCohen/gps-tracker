package com.jd.app.monitor

import com.jd.core.network.PushMessage
import com.jd.core.network.SensorSilence
import com.jd.core.shared.DuplicateSensorNotice
import com.jd.core.shared.SensorSetupReport
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-DEC15.4-O243: the Monitor warns only of its followed Sensor; ISSUE-DEC15.6-O244: which pushes start its session. */
class DuplicateSensorNoticeTest {

    @Test
    fun onlyTheFollowedSensorIsAnnounced() {
        val notice = DuplicateSensorNotice("T", 2)
        assertTrue(isFollowedSensorNotice(notice, "T"))
        assertFalse(isFollowedSensorNotice(notice, "U"))
        assertFalse("Unpaired", isFollowedSensorNotice(notice, null))
    }

    @Test
    fun aPushedTwoSensorsWarningStartsTheSessionAndItsEndDoesNot() {
        assertTrue(pushStartsSession(PushMessage.Duplicate(DuplicateSensorNotice("T", 2))))
        assertFalse("the end only removes the notification", pushStartsSession(PushMessage.Duplicate(DuplicateSensorNotice("T", 1))))
        assertFalse(pushStartsSession(PushMessage.Duplicate(DuplicateSensorNotice("T", 0))))
        assertTrue("a silence notice still does", pushStartsSession(PushMessage.Silence(SensorSilence("T", 5000L, 7L, 35004L))))
        assertFalse("a setup report still does not", pushStartsSession(PushMessage.Setup(SensorSetupReport(trackerId = "T", sentAtMs = 1L))))
    }
}
