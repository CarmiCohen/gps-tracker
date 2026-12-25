package com.jd.app.sensor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-DEC24.20-O313: what needs external storage waits for the phone's first unlock, and runs once. */
class UnlockGateTest {

    @Test
    fun `work waits for the unlock and runs once`() {
        val gate = UnlockGate()
        val ran = mutableListOf<String>()
        gate.whenUnlocked { ran += "seat" }
        gate.whenUnlocked { ran += "recorder" }
        assertFalse(gate.isUnlocked)
        assertEquals(emptyList<String>(), ran)

        gate.onUnlocked()
        assertTrue(gate.isUnlocked)
        assertEquals(listOf("seat", "recorder"), ran)

        gate.onUnlocked() // The broadcast after the check found the phone unlocked already.
        assertEquals(2, ran.size)
    }

    @Test
    fun `work asked for after the unlock runs at once`() {
        val gate = UnlockGate()
        gate.onUnlocked()
        var ran = 0
        gate.whenUnlocked { ran++ }
        assertEquals(1, ran)
    }
}
