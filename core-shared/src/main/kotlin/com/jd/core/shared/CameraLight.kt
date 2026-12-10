package com.jd.core.shared

import kotlin.math.pow

/**
 * The camera as a second light meter for a light sensor that reads 0 lx and cannot tell saturation from darkness
 * (ISSUE-DEC1.3-O187): one settled front-camera frame, its automatic exposure and its brightness.
 */
data class CameraExposure(
    val exposureNs: Long,
    /** The sensitivity including any boost after the raw image. */
    val iso: Int,
    val fNumber: Double,
    /** The average luma of the frame, 0 to 255. */
    val meanLuma: Double
)

/**
 * The light in lux estimated from [exposure] by the incident-light meter equation E = C N² / (t S), corrected by how far
 * the frame's brightness lies from the exposure's target (in darkness the exposure reaches its longest time and the
 * frame stays dark). Null for an exposure without values. A rough figure: only far apart lights are told apart.
 */
fun cameraLux(exposure: CameraExposure): Double? {
    if (exposure.exposureNs <= 0 || exposure.iso <= 0 || exposure.fNumber <= 0.0) return null
    val seconds = exposure.exposureNs / 1e9
    val metered = CAMERA_INCIDENT_METER_C * exposure.fNumber * exposure.fNumber / (seconds * exposure.iso)
    // Luma is gamma encoded; the light is linear.
    val brightness = (exposure.meanLuma.coerceAtLeast(0.0) / CAMERA_TARGET_LUMA).pow(CAMERA_LUMA_GAMMA)
    return metered * brightness
}

enum class CameraLightVerdict { DARK, LIGHT }

/**
 * Darkness when the camera's [cameraLux] lies far below the [heldLux] the light sensor last measured, else a light: the
 * wide margin needs no calibration between the camera and the light sensor.
 */
fun cameraLightVerdict(cameraLux: Double, heldLux: Double): CameraLightVerdict =
    if (cameraLux < CAMERA_DARK_FRACTION * heldLux) CameraLightVerdict.DARK else CameraLightVerdict.LIGHT

/**
 * When to ask the camera: when the light sensor stops measuring, then every [intervalMs] while it stays so, since a 0
 * that stays sends no new reading; never more often, also when the sensor measures in between, as one flickering between
 * 0 and a few lux in a dim room would run the camera every few seconds (ISSUE-DEC1.3-O187). Not thread-safe: one sensor
 * thread owns it.
 */
class CameraCheckSchedule(private val intervalMs: Long = CAMERA_LIGHT_CHECK_MS) {
    private var lastMs: Long? = null

    /** True when a check is due at [nowMs]; counts it as made. */
    fun isDue(unmeasured: Boolean, nowMs: Long): Boolean {
        if (!unmeasured) return false
        val last = lastMs
        if (last != null && nowMs - last < intervalMs) return false
        lastMs = nowMs
        return true
    }
}

/** The camera is asked again this often while the light sensor does not measure. */
const val CAMERA_LIGHT_CHECK_MS = 60_000L

/** The incident-light meter constant C (ISO 2720, flat receptor). */
const val CAMERA_INCIDENT_METER_C = 250.0

/** The luma of an 18 % grey in sRGB, which automatic exposure aims at. */
const val CAMERA_TARGET_LUMA = 118.0

const val CAMERA_LUMA_GAMMA = 2.2

/** The camera's light under this share of the held light is darkness. */
const val CAMERA_DARK_FRACTION = 0.1
