package com.jd.core.shared

import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Detects a sudden loud noise in the Sensor's microphone levels (ISSUE-NOV5.2-O11 Group 4).
 *
 * A phone microphone measures relative to full scale (dBFS), not true sound pressure, so the trigger is a jump of
 * [jumpDb] above the learned background level ([floorDbfs]), not an absolute loudness (user decision, 2026-11-08: 30 dB;
 * since ISSUE-NOV10.8-O83 set by the Monitor's `Noise Sensitivity Threshold` slider, [noiseJumpForSensitivity]).
 * The background is the [LearnedBackground] the light detection shares (SIMP-NOV22.10-S1): it follows quiet frames
 * within about a second and loud frames only over about ten seconds, so a noise that goes on (a TV, rain) becomes
 * background instead of raising alerts again and again.
 *
 * A noise alerts only when it is loud for [ACOUSTIC_CONFIRM_MS] within [ACOUSTIC_CONFIRM_WINDOW_MS], measured against
 * the background at its first loud frame (ISSUE-NOV17.10-O111: a door slam or a dropped spoon is no intruder;
 * ISSUE-NOV17.12-O112: nor is a coughing fit). After
 * an alert the level must fall below the limit before a new noise counts, so one noise raises one alert; the time
 * between alerts is the Sensor's per-kind cool-down ([AlertCoolDown]), which replaced a lockout here. The
 * debouncing is the [RiseConfirmer] the light detection shares (SIMP-NOV22.4-S2), fed one frame as one span; the
 * background and the debouncing run as one [RiseDetector] (SIMP-NOV22.13-S1).
 *
 * Feed one level per audio frame of about [ACOUSTIC_FRAME_MS], timed by a monotonic clock. Not thread-safe: one
 * audio thread owns it.
 */
class AcousticDetector(
    @Volatile var jumpDb: Double = ACOUSTIC_JUMP_DB,
    private val minAlertDbfs: Double = ACOUSTIC_MIN_ALERT_DBFS,
    warmUpMs: Long = BACKGROUND_WARM_UP_MS
) {
    private val rise = RiseDetector(ACOUSTIC_CONFIRM_MS, ACOUSTIC_CONFIRM_WINDOW_MS, warmUpMs) { level, reference ->
        level >= noiseAlertLimitDbfs(reference, jumpDb, minAlertDbfs)
    }

    /** The learned background level, or null before the first frame. */
    val floorDbfs: Double? get() = rise.backgroundLevel

    /**
     * The background the last alert was compared against: the one at its noise's first loud frame, not [floorDbfs],
     * which rises during the noise (ISSUE-NOV18.9-O120). Null before the first alert.
     */
    val alertReferenceDbfs: Double? get() = rise.alertReference

    /**
     * ISSUE-NOV30.2-O181: a noise loud for [ACOUSTIC_CONFIRM_MS] at [ACOUSTIC_MIN_JUMP_DB] over the background that
     * raised no alert, so a missed alert can be explained. A noise runs from its first frame that loud over the
     * background at that frame; it ends when quiet for [ACOUSTIC_CONFIRM_WINDOW_MS] (no alert can complete from it
     * after that) or when the background has caught up with it (a lasting sound became the room).
     */
    private val near = RiseConfirmer(ACOUSTIC_CONFIRM_MS, ACOUSTIC_CONFIRM_WINDOW_MS) { level, reference ->
        level >= nearLimitDbfs(reference)
    }
    private var noise: AcousticNearMiss? = null // The noise in progress, from its first loud frame.
    private var isNoiseConfirmed = false
    private var isNoiseAlerted = false
    private var noiseQuietSinceMs: Long? = null
    private var readyNear: AcousticNearMiss? = null

    /** Returns true when [levelDbfs] at [nowMs] is an alert. */
    fun onLevel(levelDbfs: Double, nowMs: Long): Boolean {
        val floor = rise.backgroundLevel
        val isWarm = floor != null && !rise.isWarmingUp(nowMs)
        val isAlert = rise.onSpan(levelDbfs, nowMs, ACOUSTIC_FRAME_MS)
        if (isWarm && floor != null) trackNearMiss(levelDbfs, nowMs, floor, isAlert)
        return isAlert
    }

    /** The newest near miss whose noise has ended, once; null when there is none. */
    fun takeNearMiss(): AcousticNearMiss? = readyNear.also { readyNear = null }

    private fun nearLimitDbfs(referenceDbfs: Double): Double = max(referenceDbfs + ACOUSTIC_MIN_JUMP_DB, minAlertDbfs)

    private fun trackNearMiss(levelDbfs: Double, nowMs: Long, floor: Double, isAlert: Boolean) {
        val isConfirmed = near.onSpan(levelDbfs, nowMs, ACOUSTIC_FRAME_MS, floor)
        var current = noise
        if (current == null) {
            if (levelDbfs < nearLimitDbfs(floor)) return
            current = AcousticNearMiss(levelDbfs, floor, noiseAlertLimitDbfs(floor, jumpDb, minAlertDbfs), 0L)
            isNoiseConfirmed = false
            isNoiseAlerted = false
            noiseQuietSinceMs = null
        }
        if (isConfirmed) isNoiseConfirmed = true
        if (isAlert) isNoiseAlerted = true
        val isEnded = if (levelDbfs >= nearLimitDbfs(current.referenceDbfs)) {
            noiseQuietSinceMs = null
            current = current.copy(
                loudestDbfs = max(current.loudestDbfs, levelDbfs),
                aboveLimitMs = current.aboveLimitMs + if (levelDbfs >= current.limitDbfs) ACOUSTIC_FRAME_MS else 0L
            )
            floor >= current.referenceDbfs + ACOUSTIC_MIN_JUMP_DB
        } else {
            nowMs - (noiseQuietSinceMs ?: nowMs.also { noiseQuietSinceMs = it }) >= ACOUSTIC_CONFIRM_WINDOW_MS
        }
        noise = current
        if (!isEnded) return
        if (isNoiseConfirmed && !isNoiseAlerted) readyNear = current
        noise = null
    }
}

/**
 * A noise that was loud for [ACOUSTIC_CONFIRM_MS] but raised no alert (ISSUE-NOV30.2-O181): its loudest frame, the
 * background it was compared against, the alert limit over that background, and how long its frames reached the limit.
 */
data class AcousticNearMiss(val loudestDbfs: Double, val referenceDbfs: Double, val limitDbfs: Double, val aboveLimitMs: Long)

/** The Sensor's near-miss line, for example `Acoustic near miss: loudest -33 dBFS, background -46 dBFS, limit -30 dBFS, above it 0.0 s`. */
fun acousticNearMissText(miss: AcousticNearMiss): String =
    "Acoustic near miss: loudest ${kotlin.math.round(miss.loudestDbfs).toInt()} dBFS, " +
        "background ${kotlin.math.round(miss.referenceDbfs).toInt()} dBFS, limit ${kotlin.math.round(miss.limitDbfs).toInt()} dBFS, " +
        "above it ${"%.1f".format(java.util.Locale.ROOT, miss.aboveLimitMs / 1000.0)} s"

/** The jump above the background that counts as an alert (user decision, 2026-11-08); the slider's middle. */
const val ACOUSTIC_JUMP_DB = 30.0

const val DEFAULT_NOISE_SENSITIVITY = 0.5f

/**
 * The `Noise Sensitivity Threshold` slider (0.1 to 1.0) as the jump above the background in dB, linear between three
 * points: 0.1 gives 45 dB, 0.5 the 30 dB of [ACOUSTIC_JUMP_DB], 1.0 gives 15 dB (ISSUE-NOV10.8-O83).
 */
fun noiseJumpForSensitivity(sensitivity: Float): Double {
    val s = sensitivity.coerceIn(0.1f, 1.0f).toDouble()
    return if (s <= 0.5) 45.0 + (ACOUSTIC_JUMP_DB - 45.0) * (s - 0.1) / 0.4 else ACOUSTIC_JUMP_DB + (15.0 - ACOUSTIC_JUMP_DB) * (s - 0.5) / 0.5
}

/** The noise slider's limit as the user sees it, for example `30 dB` (the limit itself, like ISSUE-NOV9.4-O67). */
fun noiseLimitLabel(sensitivity: Float): String = "${kotlin.math.round(noiseJumpForSensitivity(sensitivity)).toInt()} dB"

/**
 * The Sensor's noise alert line: the level, the background it was compared against ([AcousticDetector.alertReferenceDbfs])
 * and the jump between them, all rounded the same way, so the printed jump is the one that crossed the limit
 * (ISSUE-NOV18.9-O120: `-46 dBFS, background -73` read as a 27 dB jump under a 30 dB limit).
 */
fun acousticAlertText(levelDbfs: Double, referenceDbfs: Double): String =
    "Acoustic alert: level ${kotlin.math.round(levelDbfs).toInt()} dBFS, background ${kotlin.math.round(referenceDbfs).toInt()} dBFS, " +
        "jump ${kotlin.math.round(levelDbfs - referenceDbfs).toInt()} dB"

/** A jump that stays quieter than this is ignored, so a microphone near digital silence cannot alert on a whisper. */
const val ACOUSTIC_MIN_ALERT_DBFS = -50.0

/**
 * The level that alerts over [backgroundDbfs]: [jumpDb] above it, never quieter than [minAlertDbfs] (ISSUE-NOV25.22-O144).
 * In a loud room the jump would push the limit near the microphone's full scale, so it is capped at
 * [ACOUSTIC_LIMIT_CEILING_DBFS], yet stays at least [ACOUSTIC_MIN_JUMP_DB] over the background so the room's own lasting
 * sound never alerts (ISSUE-NOV30.2-O181).
 */
fun noiseAlertLimitDbfs(backgroundDbfs: Double, jumpDb: Double, minAlertDbfs: Double = ACOUSTIC_MIN_ALERT_DBFS): Double {
    val capped = min(backgroundDbfs + jumpDb, max(ACOUSTIC_LIMIT_CEILING_DBFS, backgroundDbfs + ACOUSTIC_MIN_JUMP_DB))
    return max(capped, minAlertDbfs)
}

/**
 * The loudest limit a jump may set while the background is quieter than it (ISSUE-NOV30.2-O181): a shout 2 to 3 m from
 * the A15 reaches about -43 dBFS, so a ceiling above that would miss a voice across the room.
 */
const val ACOUSTIC_LIMIT_CEILING_DBFS = -40.0

/** The smallest jump over the background that alerts, and that a near miss needs (ISSUE-NOV30.2-O181). */
const val ACOUSTIC_MIN_JUMP_DB = 10.0

/**
 * How long a noise must be loud to alert (ISSUE-NOV17.10-O111); its loud frames may have gaps, like speech. 2 s since
 * ISSUE-NOV17.12-O112 (user decision, 2026-11-18): a coughing fit filled the old 1 s within 2 s. Kept by user decision
 * 2026-11-26 (ISSUE-NOV25.25-O162): 3 s within 10 s would let a coughing fit of 5 s or more alert.
 */
const val ACOUSTIC_CONFIRM_MS = 2_000L

/** The loud frames of [ACOUSTIC_CONFIRM_MS] must fall within this time from the first one. */
const val ACOUSTIC_CONFIRM_WINDOW_MS = 3_000L

/** The length of one audio frame the detector is fed. */
const val ACOUSTIC_FRAME_MS = 100L

/** The quietest level reported for a frame that is not all zeros. */
const val ACOUSTIC_MIN_LEVEL_DBFS = -90.0

/**
 * The level of the first [count] 16-bit samples of [samples] in dBFS, or null when they are all zero: Android delivers
 * zeros when it silences the microphone of an app in the background, and that is no sound, not silence.
 */
fun acousticLevelDbfs(samples: ShortArray, count: Int = samples.size): Double? {
    if (count <= 0) return null
    var sumSquares = 0.0
    for (i in 0 until count) {
        val s = samples[i].toDouble()
        sumSquares += s * s
    }
    if (sumSquares == 0.0) return null
    val rms = sqrt(sumSquares / count)
    return max(ACOUSTIC_MIN_LEVEL_DBFS, 20.0 * log10(rms / 32768.0))
}
