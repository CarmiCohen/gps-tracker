package com.jd.app.sensor

import com.jd.core.shared.LevelCondition
import com.jd.core.shared.LevelSince
import com.jd.core.shared.LevelSpells
import com.jd.core.shared.isHighTemperature
import com.jd.core.shared.isLowBattery

/**
 * The battery as the newest broadcast told it, as one value, so a reader never mixes two broadcasts
 * (ISSUE-DEC27.16-O352 (19)). [batteryLevel] and [tempCelsius] are null while not known, as in the rows (SIMP-NOV17.7-S1);
 * [isPluggedIn]: a charger is connected, even if the battery is held (ISSUE-NOV17.15-O114).
 */
data class PowerReading(
    val batteryLevel: Int? = null,
    val isCharging: Boolean = false,
    val isPluggedIn: Boolean = false,
    val tempCelsius: Float? = null
) {
    val hasPower: Boolean get() = isCharging || isPluggedIn
}

/**
 * The phone's power from its battery broadcasts: written by the battery receiver (main thread), read on any thread.
 * [lostAtMs] is the newest unplug seen while running, wall time, for the power spell's start (ISSUE-DEC27.12-O349).
 */
class PowerWatch {
    @Volatile var reading = PowerReading()
        private set
    /** The first battery broadcast has been read. */
    @Volatile var isKnown = false
        private set
    @Volatile var lostAtMs: Long? = null
        private set

    /** One broadcast's extras: level and scale, `EXTRA_STATUS`, `EXTRA_PLUGGED` and the temperature in tenths, [Int.MIN_VALUE] without one. */
    fun onBattery(level: Int, scale: Int, status: Int, plugged: Int, tempTenths: Int, nowMs: Long) {
        val power = batteryPower(status, plugged)
        if (isKnown && reading.isPluggedIn && !power.isPluggedIn) lostAtMs = nowMs
        reading = PowerReading(
            batteryLevel = if (level >= 0 && scale > 0) level * 100 / scale else null,
            isCharging = power.isCharging,
            isPluggedIn = power.isPluggedIn,
            tempCelsius = if (tempTenths != Int.MIN_VALUE) tempTenths / 10.0f else null
        )
        isKnown = true
    }
}

/**
 * Judges the level conditions at [nowMs] (ISSUE-DEC27.12-O349): the fix from [hasFix], the others from [power]. A value
 * not yet known is not judged, so a spell kept from before a restart is not lost to the first tick. Returns the open
 * spells for the row, and whether the spells to store changed. Sensing loop only.
 */
fun LevelSpells.judgeRow(hasFix: Boolean, power: PowerWatch, nowMs: Long): Pair<Map<LevelCondition, LevelSince>, Boolean> {
    val reading = power.reading
    var isChanged = judge(LevelCondition.NO_GPS_FIX, !hasFix, nowMs)
    if (power.isKnown) {
        isChanged = judge(LevelCondition.POWER_OFF, !reading.isPluggedIn, nowMs, power.lostAtMs) || isChanged
    }
    reading.batteryLevel?.let { level ->
        val isLow = isLowBattery(level, isOpen(LevelCondition.LOW_BATTERY))
        isChanged = judge(LevelCondition.LOW_BATTERY, isLow, nowMs) || isChanged
    }
    reading.tempCelsius?.let { celsius ->
        val isHigh = isHighTemperature(celsius, isOpen(LevelCondition.HIGH_TEMPERATURE))
        isChanged = judge(LevelCondition.HIGH_TEMPERATURE, isHigh, nowMs) || isChanged
    }
    return current() to isChanged
}
