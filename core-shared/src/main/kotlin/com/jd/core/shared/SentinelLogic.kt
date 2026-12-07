package com.jd.core.shared

import kotlin.math.*

/**
 * SentinelLogic: tells a GPS jump from a real movement ([validateMovement]) and checks the home area ([evaluateHomeZone]).
 */
object SentinelLogic {

    /** Faster than this between two fixes is a JUMP (~200 km/h, fast trains included). */
    private const val MAX_PHYSICAL_SPEED_MPS = 55.0
    /** Faster than this is an OUTLIER (~500 km/h). */
    private const val OUTLIER_SPEED_MPS = 138.8
    /** The hardest a vehicle speeds up or brakes, m/s². */
    private const val ACCEL_LIMIT = 5.0

    enum class SentinelStatus {
        VALID,
        JUMP,
        STALLED,
        TAMPER,
        OUTLIER
    }

    data class ValidationResult(
        val status: SentinelStatus,
        val reason: String = "",
        val score: Int = 0
    )

    enum class GeofenceState {
        INSIDE, OUTSIDE, UNKNOWN
    }

    enum class GeofenceTransition {
        ENTER, EXIT, NONE
    }

    data class GeofenceResult(
        val transition: GeofenceTransition,
        val currentState: GeofenceState,
        val distanceToCenter: Double
    )

    /**
     * Whether the move from [last] to [current] is physically possible (ISSUE-DEC6.4-O208).
     * - Within the two fixes' accuracies added together: GPS noise, VALID.
     * - Faster than [OUTLIER_SPEED_MPS]: OUTLIER.
     * - The fixes' own measured (Doppler) speed, [LocationUpdate.speed] (negative: unknown), bounds the move: starting
     *   at the mean of the known speeds and changing by at most [ACCEL_LIMIT], nothing covers more than
     *   `mean * t + ACCEL_LIMIT * t² / 4`; a move beyond that plus the accuracies is a JUMP.
     * - Faster than [MAX_PHYSICAL_SPEED_MPS]: JUMP, also when neither fix has a measured speed.
     * The phone's shaking is no evidence: a car or a train moves the phone smoothly.
     */
    fun validateMovement(last: LocationUpdate, current: LocationUpdate): ValidationResult {
        if (last.lat == 0.0) return ValidationResult(SentinelStatus.VALID)

        val dist = SpatialMath.calculateDistance(last.lat, last.lng, current.lat, current.lng)
        val timeDeltaSec = max(0.1, (current.timestamp - last.timestamp) / 1000.0)
        val speedMps = dist / timeDeltaSec

        // Both fixes may be off by their accuracy, in opposite directions (ISSUE-NOV7.17-O42).
        val gpsError = last.accuracy.toDouble() + current.accuracy.toDouble()
        if (dist <= gpsError) return ValidationResult(SentinelStatus.VALID, "Within GPS error")

        if (speedMps > OUTLIER_SPEED_MPS) {
            return ValidationResult(SentinelStatus.OUTLIER, "Speed Outlier: ${speedMps.toInt()} m/s")
        }

        // The measured movement, kept in the reason for the forensic log.
        val measured = "%.1f m/s, %.0f m in %.1f s, accuracy %.0f to %.0f m"
            .format(java.util.Locale.ROOT, speedMps, dist, timeDeltaSec, last.accuracy, current.accuracy)
        val gpsSpeeds = listOf(last.speed, current.speed).filter { it >= 0f }
        if (gpsSpeeds.isNotEmpty()) {
            val meanGpsSpeed = gpsSpeeds.average()
            val reachable = meanGpsSpeed * timeDeltaSec + ACCEL_LIMIT * timeDeltaSec * timeDeltaSec / 4 + gpsError
            if (dist > reachable) {
                val gps = "; GPS speed %.1f m/s, reachable %.0f m".format(java.util.Locale.ROOT, meanGpsSpeed, reachable)
                return ValidationResult(SentinelStatus.JUMP, "Kinematic Violation: $measured$gps")
            }
        }
        if (speedMps > MAX_PHYSICAL_SPEED_MPS) {
            return ValidationResult(SentinelStatus.JUMP, "Speed Threshold Exceeded: $measured")
        }
        return ValidationResult(SentinelStatus.VALID)
    }

    /** The home area's GPS margin: this many times the fix's accuracy, added to the radius (ISSUE-DEC2.9-O193). */
    const val HOME_ACCURACY_MULT = 6.0
    /** The accuracy assumed for a fix that reports none. */
    const val HOME_ACCURACY_FALLBACK_METERS = 15.0
    /** Back home only this far inside the boundary, so a fix wavering on it does not flip the state. */
    const val HOME_HYSTERESIS_METERS = 5.0

    /**
     * The home area's edge for a fix: the radius plus [HOME_ACCURACY_MULT] times its accuracy (ISSUE-DEC2.9-O193),
     * so even a radius of 0 m is a usable home area around a point.
     */
    fun homeBoundaryMeters(radiusMeters: Double, accuracyMeters: Float): Double {
        val accuracy = if (accuracyMeters > 0f) accuracyMeters.toDouble() else HOME_ACCURACY_FALLBACK_METERS
        return radiusMeters + accuracy * HOME_ACCURACY_MULT
    }

    /**
     * Checks a fix against the user's Home Points (ISSUE-NOV8.13-O51, ISSUE-DEC2.9-O193). The edge of the home area
     * is [homeBoundaryMeters]: the tracker is OUTSIDE beyond it from every point, INSIDE at least
     * [HOME_HYSTERESIS_METERS] within it of any point; in between, [previousState] is kept, so GPS noise at the
     * boundary raises no alarm. With [previousState] UNKNOWN (a new start or a changed geofence) the state is set
     * without a transition: only leaving home is a breach, not being away when the check begins.
     * [GeofenceResult.distanceToCenter] is the distance to the nearest point; an inactive config yields UNKNOWN.
     */
    fun evaluateHomeZone(
        lat: Double,
        lng: Double,
        accuracyMeters: Float,
        config: GeofenceConfig,
        previousState: GeofenceState
    ): GeofenceResult {
        if (!config.isActive) return GeofenceResult(GeofenceTransition.NONE, GeofenceState.UNKNOWN, -1.0)

        val nearest = config.points.minOf { SpatialMath.calculateDistance(lat, lng, it.lat, it.lng) }
        val boundary = homeBoundaryMeters(config.radiusMeters, accuracyMeters)
        val measured = when {
            nearest > boundary -> GeofenceState.OUTSIDE
            nearest <= boundary - HOME_HYSTERESIS_METERS -> GeofenceState.INSIDE
            else -> previousState
        }
        val transition = when {
            previousState == GeofenceState.INSIDE && measured == GeofenceState.OUTSIDE -> GeofenceTransition.EXIT
            previousState == GeofenceState.OUTSIDE && measured == GeofenceState.INSIDE -> GeofenceTransition.ENTER
            else -> GeofenceTransition.NONE
        }
        return GeofenceResult(transition, measured, nearest)
    }
}
