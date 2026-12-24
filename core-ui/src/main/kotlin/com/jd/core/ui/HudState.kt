package com.jd.core.ui

import androidx.compose.runtime.Immutable
import java.util.Locale

/** Shown in place of any HUD value that is not known. */
const val NO_VALUE = "--"

/** The speed unit, drawn in a tiny font after the number (Nov19.6). */
const val SPEED_UNIT = "km/h"

/** From this accuracy on, the HUD shows whole meters, `±13m` instead of `±12.5m` (Nov19.6). */
const val WHOLE_METER_ACCURACY = 9.95f

/**
 * HudState: Master state data model for HUD across Monitor and Sensor applications.
 * Adheres to Requirement R960 and HUD LED Specifications (v9.3.6).
 * A null reading means the value is not known, so the HUD never shows an invented number.
 */
@Immutable
data class HudState(
    val selfId: String = "--", // the ID of the phone this HUD describes (ISSUE-NOV17.7-O105)
    val isRelayConnected: Boolean = false,  // this phone's relay connection
    val isPeerActive: Boolean = false,      // the other app is heard (the Monitor's map center)
    // The speed drawn in gray, not white: the Monitor's own line while its Sensor is not heard. Set by the caller
    // (SIMP-NOV19.5-S1; was the `appMode` string, and the never-set satsUsed and satsView went with it).
    val isSpeedDimmed: Boolean = false,
    val leds: List<HudLed> = emptyList(),   // the LEDs this line shows, green, red or gray (Nov19.5, HudLeds.kt)
    val trackerState: String = NO_VALUE,    // "MOVING", "STATIONARY", "PARKING", or NO_VALUE
    val speedKmh: Float? = null,
    val batteryLevel: Int? = null,
    val isCharging: Boolean = false,
    val tempCelsius: Float? = null,
    val satsUsed: Int = 0,
    val satsView: Int = 0,
    val accuracyMeters: Float = 0f,
    val telemetryAgeSec: Long = -1L,
    val sequenceId: Long = 0L,
    val isChaseMode: Boolean = false, // the heard Sensor runs only its location (ISSUE-DEC22.7-O264)
    // The heard Sensor is outside its home area, and the Monitor's chase command holding there (O264 stage 2).
    val isHomeBreached: Boolean = false,
    val chaseCommand: com.jd.core.shared.ChaseCommand = com.jd.core.shared.ChaseCommand.AUTO
) {
    /** The speed number alone; [HudStatusBar] draws [SPEED_UNIT] after it in a tiny font. */
    val speedNumberText: String
        get() = speedKmh?.let { String.format(Locale.US, "%.1f", it) } ?: NO_VALUE

    val speedText: String
        get() = "$speedNumberText $SPEED_UNIT"

    /**
     * The ID of the phone this HUD describes, alone (Nov19.3; was `This phone: V` / `Sensor: T`, ISSUE-NOV17.7-O105):
     * the line's color already tells which phone it is. Shown as typed: lowercase and Hebrew IDs stay so (ISSUE-DEC22.6-O262).
     */
    val idText: String
        get() = selfId.take(HUD_ID_MAX_CHARS)

    /**
     * No icons and no labels (Nov19.6; icons since ISSUE-NOV17.7-O106): the `%`, `°`, `±` and `s` tell the values
     * apart, `42%⚡ 34° ±5.0m 0s` (spaces, not pipes, since Nov25.4). An accuracy of [WHOLE_METER_ACCURACY] or more drops its decimal: `±13m`.
     */
    val telemetryText: String
        get() = "$batteryText$chargeMark $temperatureText $accuracyText $ageText"

    // One text per HUD cell (ISSUE-NOV25.25-O158): HudStatusBar draws each in its own fixed-width cell.
    val batteryText: String
        get() = batteryLevel?.let { "$it%" } ?: NO_VALUE

    /** The charging mark after the battery, empty when not charging or the level is not known. */
    val chargeMark: String
        get() = if (batteryLevel != null && isCharging) CHARGE_MARK else ""

    val temperatureText: String
        get() = tempCelsius?.let { String.format(Locale.US, "%.0f°", it) } ?: NO_VALUE

    val accuracyText: String
        get() = when {
            accuracyMeters <= 0f -> NO_VALUE
            accuracyMeters >= WHOLE_METER_ACCURACY -> String.format(Locale.US, "±%.0fm", accuracyMeters)
            else -> String.format(Locale.US, "±%.1fm", accuracyMeters)
        }

    /** Seconds, whole hours from [AGE_HOURS_FROM_SEC] on (a Monitor standing still), so the age keeps its cell. */
    val ageText: String
        get() = when {
            telemetryAgeSec < 0 -> NO_VALUE
            telemetryAgeSec < AGE_HOURS_FROM_SEC -> "${telemetryAgeSec}s"
            else -> "${telemetryAgeSec / 3600}h"
        }
}

const val CHARGE_MARK = "⚡"

const val AGE_HOURS_FROM_SEC = 10_000L

/**
 * The widest usual value of each HUD field (ISSUE-NOV25.25-O158): every line gives the field a cell this wide, so the
 * Monitor's and the Sensor's fields stand in columns, also when a value is `--`. A longer value widens its cell.
 */
const val HUD_ID_MAX_CHARS = 6

/**
 * The ID, age and speed cells hold the usual values, not the longest, so the whole line's font is larger; a longer
 * value widens its cell for that moment (ISSUE-DEC24.3-O293).
 */
val HUD_ID_TEMPLATE = "WWW"
const val HUD_BATTERY_TEMPLATE = "100%"
const val HUD_TEMPERATURE_TEMPLATE = "99°"
const val HUD_ACCURACY_TEMPLATE = "±99.9m"
const val HUD_AGE_TEMPLATE = "999s"
const val HUD_SPEED_TEMPLATE = "99.9"

/**
 * The cell widths that HUD lines shown together share, so their fields stay in columns (ISSUE-DEC24.3-O293): each is
 * the usual template, or the longest of the lines' values when one is wider (the HUD's font is monospace).
 */
@Immutable
data class HudColumns(
    val id: String = HUD_ID_TEMPLATE,
    val accuracy: String = HUD_ACCURACY_TEMPLATE,
    val age: String = HUD_AGE_TEMPLATE,
    val speed: String = HUD_SPEED_TEMPLATE,
) {
    val telemetry: String get() = "$HUD_BATTERY_TEMPLATE$CHARGE_MARK $HUD_TEMPERATURE_TEMPLATE $accuracy $age"
}

fun hudColumns(lines: List<HudState>): HudColumns {
    fun widest(usual: String, values: List<String>) = (listOf(usual) + values).maxBy { it.length }
    return HudColumns(
        id = widest(HUD_ID_TEMPLATE, lines.map { it.idText }),
        accuracy = widest(HUD_ACCURACY_TEMPLATE, lines.map { it.accuracyText }),
        age = widest(HUD_AGE_TEMPLATE, lines.map { it.ageText }),
        speed = widest(HUD_SPEED_TEMPLATE, lines.map { it.speedNumberText }),
    )
}

