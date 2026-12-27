package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-DEC27.12-O349: the Sensor knows when each level condition began, also across a restart. */
class LevelSpellsTest {

    private fun started(stored: Map<LevelCondition, LevelSince> = emptyMap(), atMs: Long = 1_000L) =
        LevelSpells().apply { restore(stored, atMs) }

    @Test
    fun aSpellBeganWhenTheConditionStartedToHold() {
        val spells = started()
        spells.judge(LevelCondition.POWER_OFF, holds = false, nowMs = 2_000L)
        assertTrue(spells.judge(LevelCondition.POWER_OFF, holds = true, nowMs = 5_000L, beganAtMs = 4_200L))
        assertFalse("Held: no change", spells.judge(LevelCondition.POWER_OFF, holds = true, nowMs = 9_000L))
        assertEquals(mapOf(LevelCondition.POWER_OFF to LevelSince(4_200L)), spells.current())
        assertTrue(spells.judge(LevelCondition.POWER_OFF, holds = false, nowMs = 10_000L))
        assertTrue(spells.current().isEmpty())
    }

    @Test
    fun withoutABetterStartTheJudgmentsTimeCounts() {
        val spells = started()
        spells.judge(LevelCondition.LOW_BATTERY, holds = false, nowMs = 2_000L)
        spells.judge(LevelCondition.LOW_BATTERY, holds = true, nowMs = 3_000L)
        assertEquals(LevelSince(3_000L), spells.current()[LevelCondition.LOW_BATTERY])
    }

    @Test
    fun aSpellKeptBeforeARestartGoesOnWhileItStillHolds() {
        val spells = started(mapOf(LevelCondition.POWER_OFF to LevelSince(200L)))
        spells.judge(LevelCondition.POWER_OFF, holds = true, nowMs = 2_000L)
        assertEquals(LevelSince(200L), spells.current()[LevelCondition.POWER_OFF])
    }

    @Test
    fun aConditionHoldingAtStartWithoutAKeptSpellCountsFromTheStart() {
        val spells = started(atMs = 1_000L)
        spells.judge(LevelCondition.POWER_OFF, holds = true, nowMs = 2_000L)
        assertEquals(LevelSince(1_000L, isFromStart = true), spells.current()[LevelCondition.POWER_OFF])
    }

    @Test
    fun aKeptSpellThatNoLongerHoldsIsDroppedAndStoredSo() {
        val spells = started(mapOf(LevelCondition.POWER_OFF to LevelSince(200L)))
        assertTrue("The store must forget it", spells.judge(LevelCondition.POWER_OFF, holds = false, nowMs = 2_000L))
        spells.judge(LevelCondition.POWER_OFF, holds = true, nowMs = 3_000L)
        assertEquals("A new spell, not the old one", LevelSince(3_000L), spells.current()[LevelCondition.POWER_OFF])
    }

    @Test
    fun theLevelsClearWithAMargin() {
        assertTrue(isLowBattery(LOW_BATTERY_BELOW - 1, wasLow = false))
        assertFalse(isLowBattery(LOW_BATTERY_BELOW, wasLow = false))
        assertTrue(isLowBattery(LOW_BATTERY_BELOW, wasLow = true))
        assertFalse(isLowBattery(LOW_BATTERY_CLEARS_AT, wasLow = true))
        assertFalse(isLowBattery(null, wasLow = true))
        assertTrue(isHighTemperature(HIGH_TEMPERATURE_ABOVE + 1, wasHigh = false))
        assertFalse(isHighTemperature(HIGH_TEMPERATURE_ABOVE, wasHigh = false))
        assertTrue(isHighTemperature(HIGH_TEMPERATURE_ABOVE, wasHigh = true))
        assertFalse(isHighTemperature(HIGH_TEMPERATURE_CLEARS_AT, wasHigh = true))
    }
}
