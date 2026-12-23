package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-DEC22.7-O264: chase mode's start, end, battery steps and row batches. */
class ChaseModeTest {

    @Test
    fun `it starts only during a breach below 90 percent without power`() {
        val chase = ChaseMode()
        assertNull("At home", chase.update(isBreached = false, batteryPercent = 40, hasPower = false))
        assertNull("90 % and above: normal", chase.update(isBreached = true, batteryPercent = 90, hasPower = false))
        assertNull("On power", chase.update(isBreached = true, batteryPercent = 40, hasPower = true))
        assertNull("Battery not known", chase.update(isBreached = true, batteryPercent = null, hasPower = false))
        assertFalse(chase.isOn)
        assertEquals(ChaseMode.Change.STARTED, chase.update(isBreached = true, batteryPercent = 89, hasPower = false))
        assertTrue(chase.isOn)
        assertNull("Once", chase.update(isBreached = true, batteryPercent = 60, hasPower = false))
    }

    @Test
    fun `it ends home again or on power, and starts again when power goes during the breach`() {
        val chase = ChaseMode()
        chase.update(isBreached = true, batteryPercent = 50, hasPower = false)
        assertEquals(ChaseMode.Change.ENDED_POWER, chase.update(isBreached = true, batteryPercent = 50, hasPower = true))
        assertEquals(ChaseMode.Change.STARTED, chase.update(isBreached = true, batteryPercent = 50, hasPower = false))
        assertEquals(ChaseMode.Change.ENDED_HOME, chase.update(isBreached = false, batteryPercent = 50, hasPower = false))
        assertFalse(chase.isOn)
    }

    /** Stage 2: the Monitor's command forces it during a breach only and lasts until home again. */
    @Test
    fun `the Monitor's command forces it on or off during a breach, home again it is automatic`() {
        val chase = ChaseMode()
        assertNull(chase.update(isBreached = false, batteryPercent = 95, hasPower = true, newCommand = ChaseCommand.ON))
        assertEquals("Ignored at home", ChaseMode.CommandResult.AT_HOME, chase.commandResult)
        assertEquals(ChaseCommand.AUTO, chase.command)

        assertEquals("On above 90 % and on power", ChaseMode.Change.STARTED,
            chase.update(isBreached = true, batteryPercent = 95, hasPower = true, newCommand = ChaseCommand.ON))
        assertEquals(ChaseMode.CommandResult.TAKEN, chase.commandResult)
        assertNull("Holds", chase.update(isBreached = true, batteryPercent = 95, hasPower = true))
        assertNull("No command on this tick", chase.commandResult)
        assertEquals("Automatic again ends it", ChaseMode.Change.ENDED_BY_MONITOR,
            chase.update(isBreached = true, batteryPercent = 95, hasPower = true, newCommand = ChaseCommand.AUTO))

        assertEquals(ChaseMode.Change.STARTED, chase.update(isBreached = true, batteryPercent = 40, hasPower = false))
        assertEquals("Off keeps all detection below 90 %", ChaseMode.Change.ENDED_BY_MONITOR,
            chase.update(isBreached = true, batteryPercent = 40, hasPower = false, newCommand = ChaseCommand.OFF))
        assertNull("Holds", chase.update(isBreached = true, batteryPercent = 30, hasPower = false))
        assertEquals(ChaseCommand.OFF, chase.command)

        assertNull("Home again", chase.update(isBreached = false, batteryPercent = 30, hasPower = false))
        assertEquals(ChaseCommand.AUTO, chase.command)
        assertEquals("The next breach is automatic", ChaseMode.Change.STARTED, chase.update(isBreached = true, batteryPercent = 30, hasPower = false))
        chase.update(isBreached = true, batteryPercent = 30, hasPower = false, newCommand = ChaseCommand.ON)
        assertEquals("A forced chase ends home again", ChaseMode.Change.ENDED_HOME, chase.update(isBreached = false, batteryPercent = 30, hasPower = false))
        assertEquals(ChaseCommand.AUTO, chase.command)
    }

    @Test
    fun `the fix interval grows as the battery drops, and a fix stays current one interval and a margin`() {
        assertEquals(5_000L, ChaseMode.chaseIntervalMs(89))
        assertEquals(5_000L, ChaseMode.chaseIntervalMs(50))
        assertEquals(15_000L, ChaseMode.chaseIntervalMs(49))
        assertEquals(15_000L, ChaseMode.chaseIntervalMs(20))
        assertEquals(30_000L, ChaseMode.chaseIntervalMs(19))
        assertEquals(30_000L, ChaseMode.chaseIntervalMs(1))
        assertTrue(ChaseMode.chaseFixCurrentMs(30_000L) > 30_000L)
    }

    private fun row(seq: Long, critical: Boolean = false) = LocationUpdate(sequenceId = seq, isCritical = critical)

    @Test
    fun `rows go in batches no more than 30 s apart, the first and an alarm row at once`() {
        val batch = ChaseRowBatch()
        assertEquals("The first row at once", listOf(0L), batch.offer(row(0), 0L, 5_000L).map { it.sequenceId })
        for (i in 1L..5L) assertTrue(batch.offer(row(i), i * 5_000L, 5_000L).isEmpty())
        assertEquals((1L..6L).toList(), batch.offer(row(6), 30_000L, 5_000L).map { it.sequenceId })
        assertTrue(batch.offer(row(7), 35_000L, 5_000L).isEmpty())
        assertEquals("An alarm row takes the held ones", listOf(7L, 8L), batch.offer(row(8, critical = true), 37_000L, 5_000L).map { it.sequenceId })
        // At the 30 s step every row is due: never longer apart than the relay's 35 s silence limit.
        assertEquals(listOf(9L), batch.offer(row(9), 67_000L, 30_000L).map { it.sequenceId })
        assertEquals(listOf(10L), batch.offer(row(10), 97_000L, 30_000L).map { it.sequenceId })
    }

    @Test
    fun `the end of chase mode takes the held rows, and the next chase sends its first row at once`() {
        val batch = ChaseRowBatch()
        batch.offer(row(0), 0L, 15_000L)
        batch.offer(row(1), 15_000L, 15_000L)
        assertEquals(listOf(1L), batch.drain().map { it.sequenceId })
        assertTrue(batch.drain().isEmpty())
        assertEquals(listOf(2L), batch.offer(row(2), 16_000L, 15_000L).map { it.sequenceId })
    }
}
