package com.jd.core.shared

import kotlinx.serialization.Serializable

const val LOW_BATTERY_BELOW = 20
const val HIGH_TEMPERATURE_ABOVE = 46f

// A raised alarm needs a clear margin to end, so a value at the limit does not raise it again and again.
const val LOW_BATTERY_CLEARS_AT = 22
const val HIGH_TEMPERATURE_CLEARS_AT = 44f

/** A lasting condition the Monitor raises a level alarm for, judged on the Sensor too so it knows its start (ISSUE-DEC27.12-O349). */
enum class LevelCondition(val wire: String) {
    POWER_OFF("pwr"),
    NO_GPS_FIX("gps"),
    LOW_BATTERY("batt"),
    HIGH_TEMPERATURE("temp");

    companion object {
        fun ofWire(wire: String): LevelCondition? = entries.firstOrNull { it.wire == wire }
    }
}

/** The battery is low: below [LOW_BATTERY_BELOW], or while already low, below [LOW_BATTERY_CLEARS_AT]. */
fun isLowBattery(level: Int?, wasLow: Boolean): Boolean =
    level != null && level < (if (wasLow) LOW_BATTERY_CLEARS_AT else LOW_BATTERY_BELOW)

/** The temperature is high: above [HIGH_TEMPERATURE_ABOVE], or while already high, above [HIGH_TEMPERATURE_CLEARS_AT]. */
fun isHighTemperature(celsius: Float?, wasHigh: Boolean): Boolean =
    celsius != null && celsius > (if (wasHigh) HIGH_TEMPERATURE_CLEARS_AT else HIGH_TEMPERATURE_ABOVE)

/**
 * When a condition began, Sensor wall time. [isFromStart]: it already held when the Sensor's service started with no
 * spell kept from before, so its true start is unknown and [atMs] is the service's start.
 */
@Serializable
data class LevelSince(val atMs: Long, val isFromStart: Boolean = false)

/**
 * The Sensor's open spells of each [LevelCondition] (ISSUE-DEC27.12-O349). [restore] gives the spells kept before a
 * restart; the first judgment of a condition after it keeps its kept spell if the condition still holds, otherwise
 * the spell counts from the start. Thread-safe.
 */
class LevelSpells {
    private var startMs: Long? = null
    private var kept: Map<LevelCondition, LevelSince> = emptyMap()
    private val judged = mutableSetOf<LevelCondition>()
    private var open: Map<LevelCondition, LevelSince> = emptyMap()

    @Synchronized
    fun restore(stored: Map<LevelCondition, LevelSince>, startMs: Long) {
        this.startMs = startMs
        kept = stored
    }

    @Synchronized
    fun isOpen(condition: LevelCondition): Boolean = condition in open

    /**
     * Judges [condition] at [nowMs]; [beganAtMs] is when it began if known better than now (the unplug's broadcast).
     * True when the spells to store changed, also when a kept spell is dropped.
     */
    @Synchronized
    fun judge(condition: LevelCondition, holds: Boolean, nowMs: Long, beganAtMs: Long? = null): Boolean {
        val isFirst = judged.add(condition)
        val wasKept = isFirst && condition in kept
        val before = open
        open = when {
            !holds -> open - condition
            condition in open -> open
            isFirst && beganAtMs == null -> open + (condition to (kept[condition] ?: LevelSince(startMs ?: nowMs, isFromStart = true)))
            else -> open + (condition to LevelSince(minOf(beganAtMs ?: nowMs, nowMs)))
        }
        if (isFirst) kept = kept - condition
        return open != before || wasKept
    }

    @Synchronized
    fun current(): Map<LevelCondition, LevelSince> = open
}
