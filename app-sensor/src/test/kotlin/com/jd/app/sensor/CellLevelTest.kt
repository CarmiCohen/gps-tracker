package com.jd.app.sensor

import org.junit.Assert.assertEquals
import org.junit.Test

/** ISSUE-DEC1.2-O184: the cellular level the jamming check reads; without a ready SIM nothing is known. */
class CellLevelTest {

    @Test
    fun aReadySimInServiceGivesItsLevel() {
        assertEquals(CellLevel(-87, false), CellLevel.of(isSimReady = true, isInService = true, dbm = -87))
    }

    @Test
    fun aReadySimOutOfServiceIsNoService() {
        assertEquals(CellLevel(null, true), CellLevel.of(isSimReady = true, isInService = false, dbm = -87))
    }

    @Test
    fun noSimNoServiceStateYetOrAnUnavailableReadingIsNotKnown() {
        assertEquals(CellLevel.UNKNOWN, CellLevel.of(isSimReady = false, isInService = false, dbm = null))
        assertEquals(CellLevel.UNKNOWN, CellLevel.of(isSimReady = true, isInService = null, dbm = -87))
        assertEquals(CellLevel(null, false), CellLevel.of(isSimReady = true, isInService = true, dbm = Int.MAX_VALUE))
    }
}
