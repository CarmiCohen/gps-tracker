package com.jd.app.sensor

import android.content.Intent
import com.jd.core.shared.SilenceCause
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Chapter 250 (ISSUE-NOV22.10-O137): which system broadcast makes the Sensor say its last word. */
class LastWordsTest {

    private fun word(
        action: String?,
        airplane: Boolean = false,
        sim: String? = null,
        simSlot: Int = 0,
        cellularSlot: Int? = null,
        battery: Int? = 50,
        plugged: Boolean = false
    ) = lastWordFor(action, airplane, sim, simSlot, cellularSlot, battery, plugged)

    @Test
    fun aShutdownIsAShutdownOrAnEmptyBattery() {
        assertEquals(SilenceCause.SHUTDOWN, word(Intent.ACTION_SHUTDOWN))
        assertEquals(SilenceCause.BATTERY_EMPTY, word(Intent.ACTION_SHUTDOWN, battery = 2))
        assertEquals(SilenceCause.SHUTDOWN, word(Intent.ACTION_SHUTDOWN, battery = 2, plugged = true))
    }

    @Test
    fun airplaneModeOnlyWhenSwitchedOn() {
        assertEquals(SilenceCause.AIRPLANE_MODE, word(Intent.ACTION_AIRPLANE_MODE_CHANGED, airplane = true))
        assertNull(word(Intent.ACTION_AIRPLANE_MODE_CHANGED, airplane = false))
    }

    @Test
    fun aRemovedSimOnlyOnMobileData() {
        assertEquals(SilenceCause.SIM_REMOVED, word(ACTION_SIM_STATE_CHANGED, sim = "ABSENT", cellularSlot = 0))
        assertNull("On Wi-Fi the Sensor stays connected", word(ACTION_SIM_STATE_CHANGED, sim = "ABSENT", cellularSlot = null))
        assertNull(word(ACTION_SIM_STATE_CHANGED, sim = "READY", cellularSlot = 0))
    }

    // ISSUE-DEC25.9-O322: a dual-SIM phone's other slot is not the data's SIM.
    @Test
    fun theOtherSlotsSimIsNotTheDatasSim() {
        assertNull(word(ACTION_SIM_STATE_CHANGED, sim = "ABSENT", simSlot = 0, cellularSlot = 1))
        assertEquals(SilenceCause.SIM_REMOVED, word(ACTION_SIM_STATE_CHANGED, sim = "ABSENT", simSlot = 1, cellularSlot = 1))
    }

    @Test
    fun aSlotNotKnownOnEitherSideMatches() {
        assertEquals(SilenceCause.SIM_REMOVED, word(ACTION_SIM_STATE_CHANGED, sim = "ABSENT", simSlot = NO_SLOT, cellularSlot = 1))
        assertEquals(SilenceCause.SIM_REMOVED, word(ACTION_SIM_STATE_CHANGED, sim = "ABSENT", simSlot = 0, cellularSlot = NO_SLOT))
        assertEquals("Android's default-slot value is not a slot", SilenceCause.SIM_REMOVED,
            word(ACTION_SIM_STATE_CHANGED, sim = "ABSENT", simSlot = Int.MAX_VALUE, cellularSlot = 1))
    }

    // ISSUE-DEC25.9-O322: the Redmi drops the data 135 ms before the SIM broadcast; the network lost last counts.
    @Test
    fun theCellularNetworkLostBeforeTheBroadcastStillCounts() {
        val path = DataPathWatch()
        path.onDefaultNetwork(isCellular = true, slot = 1)
        // The cellular network is lost; no other network becomes the default.
        assertEquals(SilenceCause.SIM_REMOVED, word(ACTION_SIM_STATE_CHANGED, sim = "ABSENT", simSlot = 1, cellularSlot = path.cellularSlot))
    }

    @Test
    fun wiFiAfterMobileDataEndsTheDataSim() {
        val path = DataPathWatch()
        path.onDefaultNetwork(isCellular = true, slot = 1)
        path.onDefaultNetwork(isCellular = false, slot = NO_SLOT)
        assertNull(path.cellularSlot)
        assertNull(word(ACTION_SIM_STATE_CHANGED, sim = "ABSENT", simSlot = 1, cellularSlot = path.cellularSlot))
    }

    @Test
    fun aCellularSlotNotKnownIsKeptAsNotKnown() {
        val path = DataPathWatch()
        assertNull("Nothing heard yet", path.cellularSlot)
        path.onDefaultNetwork(isCellular = true, slot = -1)
        assertEquals(NO_SLOT, path.cellularSlot)
        path.onDefaultNetwork(isCellular = true, slot = Int.MAX_VALUE)
        assertEquals(NO_SLOT, path.cellularSlot)
    }

    @Test
    fun theReceiverListensToExactlyTheseBroadcasts() {
        assertEquals(listOf(Intent.ACTION_SHUTDOWN, Intent.ACTION_AIRPLANE_MODE_CHANGED, ACTION_SIM_STATE_CHANGED), LAST_WORD_ACTIONS)
        assertNull(word(Intent.ACTION_BATTERY_CHANGED))
        assertNull(word(null))
    }
}
