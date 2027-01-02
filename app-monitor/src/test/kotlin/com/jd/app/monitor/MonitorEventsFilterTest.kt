package com.jd.app.monitor

import com.jd.core.shared.EventFilter
import org.junit.Assert.assertEquals
import org.junit.Test

/** The Monitor's Events page opens on Alarms, whichever control opened it. */
class MonitorEventsFilterTest {

    @Test
    fun eventsPageOpensOnAlarms() {
        assertEquals(EventFilter.ALARMS, MONITOR_EVENTS_FILTER)
    }
}
