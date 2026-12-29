package com.jd.core.network

import com.jd.core.shared.LocationUpdate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** ISSUE-DEC2.11-O194: the home-area breach travels on every row as `breach`; absent means not known. */
@RunWith(RobolectricTestRunner::class)
class HomeBreachWireTest {

    @Test
    fun `the breach travels on live and backfilled rows, left out while not known`() {
        val out = LocationUpdate(deviceId = "T", timestamp = 1L, isHomeBreached = true)
        assertEquals(true, LocationRowWire.decode(LocationRowWire.encode(out, "T", live = true)).isHomeBreached)
        val home = out.copy(isHomeBreached = false)
        assertEquals(false, LocationRowWire.decode(LocationRowWire.encode(home, "T", live = true)).isHomeBreached)
        // The buffer keeps the breach, so a backfilled row colours the trail by its own (ISSUE-DEC24.20-O315).
        assertEquals(true, LocationRowWire.decode(LocationRowWire.encode(out, "T", live = false)).isHomeBreached)
        val unknown = LocationRowWire.encode(out.copy(isHomeBreached = null), "T", live = false)
        assertFalse(unknown.has("breach"))
        assertNull(LocationRowWire.decode(unknown).isHomeBreached)
    }

    @Test
    fun `chase mode travels on live and backfilled rows, left out while off`() {
        // ISSUE-DEC22.7-O264; on backfill too since ISSUE-DEC24.20-O315.
        val chase = LocationUpdate(deviceId = "T", timestamp = 1L, isChaseMode = true)
        assertEquals(true, LocationRowWire.decode(LocationRowWire.encode(chase, "T", live = true)).isChaseMode)
        assertFalse(LocationRowWire.encode(chase.copy(isChaseMode = false), "T", live = true).has("chase"))
        assertTrue(LocationRowWire.decode(LocationRowWire.encode(chase, "T", live = false)).isChaseMode)
    }

    @Test
    fun `the chase command travels on live rows only, left out on automatic`() {
        // ISSUE-DEC22.7-O264 stage 2.
        val forced = LocationUpdate(deviceId = "T", timestamp = 1L, chaseCommand = com.jd.core.shared.ChaseCommand.OFF)
        assertEquals(com.jd.core.shared.ChaseCommand.OFF, LocationRowWire.decode(LocationRowWire.encode(forced, "T", live = true)).chaseCommand)
        assertFalse(LocationRowWire.encode(forced.copy(chaseCommand = com.jd.core.shared.ChaseCommand.AUTO), "T", live = true).has("chaseCmd"))
        assertEquals(com.jd.core.shared.ChaseCommand.AUTO, LocationRowWire.decode(LocationRowWire.encode(forced, "T", live = false)).chaseCommand)
    }
}
