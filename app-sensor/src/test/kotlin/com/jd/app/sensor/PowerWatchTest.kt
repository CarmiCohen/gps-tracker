package com.jd.app.sensor

import android.os.BatteryManager
import com.jd.core.shared.LevelCondition
import com.jd.core.shared.LevelSince
import com.jd.core.shared.LevelSpells
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-DEC27.16-O352 (19): the battery read as one value, and the level spells judged from it. */
class PowerWatchTest {

    private fun PowerWatch.broadcast(level: Int, plugged: Boolean, tempTenths: Int = 300, nowMs: Long = 0L) = onBattery(
        level = level, scale = 100,
        status = if (plugged) BatteryManager.BATTERY_STATUS_CHARGING else BatteryManager.BATTERY_STATUS_DISCHARGING,
        plugged = if (plugged) BatteryManager.BATTERY_PLUGGED_AC else 0,
        tempTenths = tempTenths, nowMs = nowMs
    )

    @Test
    fun oneBroadcastIsOneReading() {
        val power = PowerWatch()
        assertFalse(power.isKnown)
        assertEquals(PowerReading(), power.reading)

        power.broadcast(level = 57, plugged = true, tempTenths = 314)
        assertTrue(power.isKnown)
        assertEquals(PowerReading(batteryLevel = 57, isCharging = true, isPluggedIn = true, tempCelsius = 31.4f), power.reading)
        assertTrue(power.reading.hasPower)

        power.onBattery(level = -1, scale = 100, status = -1, plugged = 0, tempTenths = Int.MIN_VALUE, nowMs = 0L)
        assertEquals(PowerReading(), power.reading)
    }

    @Test
    fun anUnplugIsTimedOnlyAfterAPluggedReading() {
        val power = PowerWatch()
        power.broadcast(level = 80, plugged = false, nowMs = 1_000L)
        assertNull("Unplugged at the start: no unplug seen", power.lostAtMs)
        power.broadcast(level = 80, plugged = true, nowMs = 2_000L)
        power.broadcast(level = 80, plugged = false, nowMs = 3_000L)
        assertEquals(3_000L, power.lostAtMs)
    }

    @Test
    fun theLevelSpellsAreJudgedFromTheReading() {
        val power = PowerWatch()
        val spells = LevelSpells()
        val (before, _) = spells.judgeRow(hasFix = true, power = power, nowMs = 500L)
        assertTrue("Nothing known yet: no power spell", before.isEmpty())

        power.broadcast(level = 80, plugged = true, nowMs = 1_000L)
        power.broadcast(level = 15, plugged = false, tempTenths = 470, nowMs = 2_000L)
        val (open, isChanged) = spells.judgeRow(hasFix = false, power = power, nowMs = 5_000L)
        assertTrue(isChanged)
        assertEquals(LevelSince(2_000L), open[LevelCondition.POWER_OFF])
        assertEquals(setOf(LevelCondition.POWER_OFF, LevelCondition.NO_GPS_FIX, LevelCondition.LOW_BATTERY, LevelCondition.HIGH_TEMPERATURE), open.keys)

        val (_, isChangedAgain) = spells.judgeRow(hasFix = false, power = power, nowMs = 6_000L)
        assertFalse(isChangedAgain)
    }
}
