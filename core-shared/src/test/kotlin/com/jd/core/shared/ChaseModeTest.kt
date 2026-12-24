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

    /** ISSUE-DEC25.16-O264: a resend of the held command is told apart; a stored command survives a restart in the breach. */
    @Test
    fun `a command sent again is repeated, and a restored command holds in the breach until home again`() {
        val chase = ChaseMode()
        chase.update(isBreached = true, batteryPercent = 95, hasPower = true, newCommand = ChaseCommand.ON)
        assertNull(chase.update(isBreached = true, batteryPercent = 95, hasPower = true, newCommand = ChaseCommand.ON))
        assertEquals(ChaseMode.CommandResult.REPEATED, chase.commandResult)
        assertTrue(chase.isOn)

        val restarted = ChaseMode()
        restarted.restore(ChaseCommand.ON)
        assertEquals("The forced chase goes on", ChaseMode.Change.STARTED,
            restarted.update(isBreached = true, batteryPercent = 95, hasPower = true))
        assertEquals(ChaseMode.Change.ENDED_HOME, restarted.update(isBreached = false, batteryPercent = 95, hasPower = true))
        assertEquals(ChaseCommand.AUTO, restarted.command)

        val restartedHome = ChaseMode()
        restartedHome.restore(ChaseCommand.OFF)
        assertNull(restartedHome.update(isBreached = false, batteryPercent = 40, hasPower = false))
        assertEquals("A stored command ends at home", ChaseCommand.AUTO, restartedHome.command)
    }

    private fun sensorRow(timestamp: Long, breached: Boolean?, command: ChaseCommand = ChaseCommand.AUTO) =
        LocationUpdate(deviceId = "S", timestamp = timestamp, isHomeBreached = breached, chaseCommand = command)

    @Test
    fun `the Monitor sends the command again while live rows report another one, until a later row reports it`() {
        val delivery = ChaseCommandDelivery()
        assertNull("Nothing chosen", delivery.onRow(sensorRow(0L, true), 0L))
        delivery.chose(ChaseCommand.ON, 100_000L)
        assertNull("Not before the resend interval", delivery.onRow(sensorRow(100_500L, true), 101_000L))
        assertNull("A backfill row tells nothing", delivery.onRow(sensorRow(200_000L, null), 200_000L))
        assertEquals("The Sensor back online with its held rows", ChaseCommand.ON,
            delivery.onRow(sensorRow(90_000L, true), 100_000L + ChaseCommandDelivery.RESEND_MS))
        assertNull("Once per interval", delivery.onRow(sensorRow(91_000L, true), 100_000L + ChaseCommandDelivery.RESEND_MS + 1_000L))
        assertNull("An old row reporting it does not confirm", delivery.onRow(sensorRow(95_000L, true, ChaseCommand.ON), 300_000L))
        assertEquals(ChaseCommand.ON, delivery.wanted)
        assertNull(delivery.onRow(sensorRow(300_000L, true, ChaseCommand.ON), 300_000L))
        assertNull("Confirmed", delivery.wanted)
        assertNull(delivery.onRow(sensorRow(400_000L, true), 400_000L))
    }

    @Test
    fun `home again ends the command, and an old row at home sends nothing`() {
        val delivery = ChaseCommandDelivery()
        delivery.chose(ChaseCommand.OFF, 100_000L)
        assertNull("An old row at home", delivery.onRow(sensorRow(50_000L, false), 500_000L))
        assertEquals(ChaseCommand.OFF, delivery.wanted)
        assertNull(delivery.onRow(sensorRow(500_000L, false), 500_000L))
        assertNull("Home again: automatic, nothing to send", delivery.wanted)

        delivery.chose(ChaseCommand.ON, 600_000L)
        delivery.clear()
        assertNull("A new pairing drops it", delivery.onRow(sensorRow(900_000L, true), 900_000L))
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
