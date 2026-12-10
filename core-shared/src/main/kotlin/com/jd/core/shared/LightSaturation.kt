package com.jd.core.shared

/**
 * Handles the 0 lx readings of a light sensor that are no darkness (ISSUE-DEC1.0-O182). The A15's TCS3701 under the
 * display reports exactly 0 lx when a light is too strong to measure, and also for a moment in a steady lit room. Read
 * as darkness, a torch close to the phone taught the background darkness and alerted only when taken away, and a
 * glitch pulled the background down so that the room's own light could look like a rise.
 *
 * A 0 is first checked against a second reading of the same chip ([onSecondLux]; on Samsung phones the `light_cct`
 * sensor, whose lux is not clamped: about 150,000 lx under a torch, the room's light during a glitch, a few lux in the
 * dark): its newest value above 0 from the last [LIGHT_SECOND_FRESH_MS] replaces the 0.
 *
 * Without one, a reading of exactly 0 straight after one of [LIGHT_SATURATION_MIN_LUX] or more is not measured:
 * - after a reading of [LIGHT_SATURATION_RISE_RATIO] times the background or more (a light rising) it is a saturation:
 *   the light detector is fed [feedLux], twice the alert limit at its start or more, so a strong light still alerts
 *   after its confirmation, for at most [LIGHT_SATURATION_MAX_MS], since a torch taken away in a dark room leaves the 0
 *   standing without a new event;
 * - otherwise it is a glitch: the reading before it is held for at most [LIGHT_ZERO_GLITCH_MS], after which a 0 that
 *   stays (a lamp switched off) is darkness.
 * The Info and the Graphs show the last measured reading, [brightLux], meanwhile. Any reading above 0 ends either.
 *
 * On a phone with a second reading, a 0 while the second reading measures nothing (blank frames or none) is a sensor
 * not measuring, not darkness (ISSUE-DEC1.3-O187): a light that rises slowly past the A15's limit leaves both at 0, and
 * its firmware may keep them there after the light falls again, so the last light above 0 is held, with no time limit,
 * until either measures again. Darkness still gives the second reading a few lux, but a light switched off may not.
 * The camera decides such a 0 ([onCameraVerdict], ISSUE-DEC1.3-O187): darkness makes it a measured 0 (fed and shown as
 * 0, so the background learns the dark), a light keeps the last light held; without a verdict the light stays held.
 * A light seen after the camera saw darkness, still without a measurement, is a light switched on while the sensor
 * stays at 0: the camera's own estimate is held too, as the light before the darkness may have been a dim one.
 * Not thread-safe: one sensor thread owns it.
 */
class LightSaturation(
    private val maxMs: Long = LIGHT_SATURATION_MAX_MS,
    private val glitchMs: Long = LIGHT_ZERO_GLITCH_MS,
    /** True on a phone with a second reading, even before its first frame (ISSUE-DEC1.3-O187). */
    private var hasSecondReading: Boolean = false
) {
    private var lastRaw: Double? = null
    private var lastLightLux: Double? = null // The last reading above 0.
    private var zeroSinceMs: Long? = null // The start of a 0 that is not taken as darkness.
    private var isSaturation = false
    private var secondLux = 0.0
    private var secondMs: Long? = null
    private var cameraDark = false // The camera's verdict on the current unclear 0 (ISSUE-DEC1.3-O187).
    private var cameraSawDark = false // The camera saw darkness since the last measurement.
    private var lightAfterDarkLux: Double? = null // The camera's estimate of a light seen after that darkness.

    /** Counts the sensor's measurements; a camera verdict asked before the newest one is stale. */
    var measuredCount: Long = 0L
        private set

    /** The last reading before the 0, the light last measured. */
    var brightLux: Double = 0.0
        private set

    /** What the light detector is fed while saturated. */
    var feedLux: Double = 0.0
        private set

    /** True while a 0 is taken as a saturated sensor, judged without a second reading. */
    fun isSaturated(nowMs: Long): Boolean = isSaturation && isHeld(nowMs)

    /** True while a 0 is not taken as darkness: a saturation or a glitch, judged without a second reading. */
    fun isHeld(nowMs: Long): Boolean = zeroSinceMs?.let { nowMs - it < if (isSaturation) maxMs else glitchMs } ?: false

    /**
     * True while the [held] 0 at [nowMs] is no measurement: the second reading has none either (ISSUE-DEC1.3-O187).
     * Needs a light measured before it, so a sensor that starts in a dark room learns the dark. What the camera is
     * asked about, whatever it answered.
     */
    fun isUnclear(held: Double, nowMs: Long): Boolean =
        held == 0.0 && hasSecondReading && lastLightLux != null && freshSecondLux(nowMs) == null

    /** True while the [held] 0 is unclear and the camera saw darkness: a measured 0. */
    fun isCameraDark(held: Double, nowMs: Long): Boolean = cameraDark && isUnclear(held, nowMs)

    /** True while the [held] 0 is unclear and not known as darkness: the last light is held. */
    fun isUnmeasured(held: Double, nowMs: Long): Boolean = isUnclear(held, nowMs) && !cameraDark

    /**
     * Takes the camera's [verdict] on an unclear 0, with its estimate [cameraLux], asked when [measuredCount] was
     * [askedAtCount]; a verdict asked before a later measurement is ignored. Returns true when it was taken.
     */
    fun onCameraVerdict(verdict: CameraLightVerdict, askedAtCount: Long, cameraLux: Double): Boolean {
        if (askedAtCount != measuredCount) return false
        cameraDark = verdict == CameraLightVerdict.DARK
        if (cameraDark) cameraSawDark = true else if (cameraSawDark) lightAfterDarkLux = cameraLux
        return true
    }

    /**
     * The light held while [isUnmeasured]: the last reading above 0, or the camera's estimate of a light it saw after
     * darkness when that is brighter (ISSUE-DEC1.3-O187).
     */
    val heldLightLux: Double get() = maxOf(lastLightLux ?: 0.0, lightAfterDarkLux ?: 0.0)

    /** True when the [held] reading's light at [nowMs] is a guessed saturation, more than [brightLux]. */
    fun isGuessedSaturation(held: Double, nowMs: Long): Boolean =
        held == 0.0 && freshSecondLux(nowMs) == null && isSaturated(nowMs) && !isCameraDark(held, nowMs)

    /** The light to show for the [held] reading at [nowMs]. */
    fun shownLux(held: Double, nowMs: Long): Double = when {
        held > 0.0 -> held
        else -> freshSecondLux(nowMs) ?: when {
            isCameraDark(held, nowMs) -> held
            isHeld(nowMs) -> brightLux
            isUnmeasured(held, nowMs) -> heldLightLux
            else -> held
        }
    }

    /** The light to feed the detector for the [held] reading at [nowMs]. */
    fun fedLux(held: Double, nowMs: Long): Double = when {
        held > 0.0 -> held
        else -> freshSecondLux(nowMs) ?: when {
            isCameraDark(held, nowMs) -> held
            isSaturated(nowMs) -> feedLux
            isHeld(nowMs) -> brightLux
            isUnmeasured(held, nowMs) -> heldLightLux
            else -> held
        }
    }

    /** Takes the second reading's [lux] at [nowMs]; a 0 there (some frames are all zeros) is no measurement. */
    fun onSecondLux(lux: Double, nowMs: Long) {
        hasSecondReading = true
        if (lux <= 0.0) return
        onMeasured()
        secondLux = lux
        secondMs = nowMs
    }

    /**
     * Takes a new [raw] reading at [nowMs], with the detector's [backgroundLux] and rise factor just before it; returns
     * true when it starts a saturation guessed without a second reading.
     */
    fun onReading(raw: Double, backgroundLux: Double?, riseRatio: Double, nowMs: Long): Boolean {
        val prev = lastRaw
        lastRaw = raw
        if (raw > 0.0) {
            onMeasured()
            lastLightLux = raw
            zeroSinceMs = null
            return false
        }
        if (zeroSinceMs != null || prev == null || backgroundLux == null || prev < LIGHT_SATURATION_MIN_LUX) return false
        zeroSinceMs = nowMs
        brightLux = prev
        isSaturation = prev >= LIGHT_SATURATION_RISE_RATIO * backgroundLux
        // Twice the limit: the background still climbs a little before the detector judges the first saturated span.
        feedLux = 2 * maxOf(prev, lightAlertLimitLux(backgroundLux, riseRatio))
        return isSaturation && freshSecondLux(nowMs) == null
    }

    /** A reading above 0 ends the unclear 0 and the camera's verdict on it. */
    private fun onMeasured() {
        measuredCount++
        cameraDark = false
        cameraSawDark = false
        lightAfterDarkLux = null
    }

    /** The second reading's newest lux above 0 from the last [LIGHT_SECOND_FRESH_MS], or null. */
    fun freshSecondLux(nowMs: Long): Double? =
        secondMs?.takeIf { nowMs - it <= LIGHT_SECOND_FRESH_MS }?.let { secondLux }
}

/** A second reading older than this no longer replaces a 0; the A15's comes every 160 ms, every other one all zeros. */
const val LIGHT_SECOND_FRESH_MS = 1_000L

/** A 0 after a reading under this is darkness, as a dim light can go out at once. */
const val LIGHT_SATURATION_MIN_LUX = 100.0

/**
 * A 0 after a reading of this factor of the background or more is a saturation, else a glitch. The background follows
 * a brighter light slowly, so a torch that saturates within a second reads about twice it on the A15 (226, 471, 0 lx).
 */
const val LIGHT_SATURATION_RISE_RATIO = 1.5

/** A saturation that no reading ends is darkness after this, as a torch taken away in the dark sends no event. */
const val LIGHT_SATURATION_MAX_MS = 60_000L

/** A glitch 0 that no reading ends is darkness after this: a lamp switched off. The A15's glitches last about 1 s. */
const val LIGHT_ZERO_GLITCH_MS = 5_000L

/** The Samsung sensor whose lux is not clamped at saturation (ISSUE-DEC1.0-O182), and the index of that lux. */
const val SAMSUNG_LIGHT_CCT_TYPE = "com.samsung.sensor.light_cct"
const val SAMSUNG_LIGHT_CCT_LUX_INDEX = 4
