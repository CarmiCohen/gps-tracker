package com.jd.app.monitor

import com.jd.core.shared.DuplicateSensorNotice
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-DEC15.4-O243: the Monitor warns only of its followed Sensor. */
class DuplicateSensorNoticeTest {

    @Test
    fun onlyTheFollowedSensorIsAnnounced() {
        val notice = DuplicateSensorNotice("T", 2)
        assertTrue(isFollowedSensorNotice(notice, "T"))
        assertFalse(isFollowedSensorNotice(notice, "U"))
        assertFalse("Unpaired", isFollowedSensorNotice(notice, null))
    }
}
