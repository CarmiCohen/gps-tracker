package com.jd.app.sensor

import org.junit.Assert.assertEquals
import org.junit.Test

/** The console's ID line ends in an ellipsis only when the ID is cut (ISSUE-DEC25.7-O318). */
class AdminIdTextTest {

    @Test
    fun `a short ID shows whole, without an ellipsis`() {
        assertEquals("X", adminIdText("X"))
        assertEquals("S-A15", adminIdText("S-A15"))
    }

    @Test
    fun `an ID of exactly the limit shows whole`() {
        val id = "A".repeat(ADMIN_ID_MAX_CHARS)
        assertEquals(id, adminIdText(id))
    }

    @Test
    fun `a longer ID is cut at the limit and ends in an ellipsis`() {
        assertEquals("ABCDEFGHIJKL…", adminIdText("ABCDEFGHIJKLMNOP"))
    }
}
