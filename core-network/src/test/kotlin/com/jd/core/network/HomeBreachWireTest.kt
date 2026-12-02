package com.jd.core.network

import com.jd.core.shared.LocationUpdate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** ISSUE-DEC2.11-O194: the home-area breach travels on live rows as `breach`; absent means not known. */
class HomeBreachWireTest {

    @Test
    fun `the breach travels on live rows and is not known from backfill or old Sensors`() {
        val out = LocationUpdate(deviceId = "T", timestamp = 1L, isHomeBreached = true)
        assertEquals(true, LocationRowWire.decode(LocationRowWire.encode(out, "T", live = true)).isHomeBreached)
        val home = out.copy(isHomeBreached = false)
        assertEquals(false, LocationRowWire.decode(LocationRowWire.encode(home, "T", live = true)).isHomeBreached)
        val backfill = LocationRowWire.encode(out, "T", live = false)
        assertFalse(backfill.has("breach"))
        assertNull(LocationRowWire.decode(backfill).isHomeBreached)
    }
}
