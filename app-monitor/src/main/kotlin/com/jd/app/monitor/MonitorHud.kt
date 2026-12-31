package com.jd.app.monitor

import android.content.Context
import com.jd.core.network.ForensicIdentityManager
import com.jd.core.network.SignalingClient
import com.jd.core.shared.MovementTracker
import com.jd.core.shared.atUiRate
import com.jd.core.shared.hasPosition
import com.jd.core.ui.HudLed
import com.jd.core.ui.HudState
import com.jd.core.ui.MONITOR_SPEED_VALID_MS
import com.jd.core.ui.gpsLed
import com.jd.core.ui.isLocationProviderEnabled
import com.jd.core.ui.isNetworkAvailable
import com.jd.core.ui.metersPerSecondToKmh
import com.jd.core.ui.motionState
import com.jd.core.ui.ownLeds
import com.jd.core.ui.peerLed
import com.jd.core.ui.readBattery
import com.jd.core.ui.relayLinkUp
import com.jd.core.ui.remoteGpsLed
import com.jd.core.ui.withLocalReadings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.stateIn

/** The two HUD lines: this phone's ([local]) and the paired Sensor's ([remote]) (ISSUE-DEC27.16-O352 (19)). */
class MonitorHud(
    scope: CoroutineScope,
    private val context: Context,
    identityManager: ForensicIdentityManager,
    signalingClient: SignalingClient,
    telemetry: MonitorTelemetry,
    fixes: MonitorLocalFixes
) {
    val local: StateFlow<HudState> = combine(
        combine(identityManager.selfId, identityManager.targetId) { self, target -> self to target },
        signalingClient.isConnected,
        telemetry.atUiRate,
        combine(fixes.fix, fixes.lastSatelliteFixMs) { fix, satelliteFixMs -> fix to satelliteFixMs },
        telemetry.ticker
    ) { (self, target), isConnected, latest, (fix, satelliteFixMs), now ->
        val lastTs = latest?.timestamp ?: 0L
        val isTrackerPresent = lastTs > 0 && (now - lastTs) < TRACKER_PRESENT_MS
        val satelliteFixAgeMs = satelliteFixMs?.let { (now - it).coerceAtLeast(0L) }
        val isInternet = isNetworkAvailable(context)
        val isLinkUp = relayLinkUp(isInternet, isConnected)

        HudState(
            selfId = self,
            isRelayConnected = isConnected,
            isPeerActive = isTrackerPresent,
            isSpeedDimmed = !isTrackerPresent, // this phone's own speed is gray while its Sensor is not heard (SIMP-NOV19.5-S1)
            // INT, SRV, GPS and TRK in green, red or gray.
            leds = ownLeds(
                isInternet = isInternet,
                isRelayConnected = isLinkUp,
                gps = gpsLed(isLocationProviderEnabled(context), satelliteFixAgeMs),
                peerLabel = "TRK",
                peer = peerLed(isPaired = !target.isNullOrBlank(), isRelayConnected = isLinkUp, isPeerHeard = isTrackerPresent)
            )
        ).withLocalReadings(fixes.shownReading(fix), readBattery(context), now, speedValidMs = MONITOR_SPEED_VALID_MS)
    }
        .atUiRate()
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), HudState(isSpeedDimmed = true))

    // The paired Sensor's debounced movement from its rows (ISSUE-NOV25.25-O162), started over for a new target.
    private var sensorMovement = MovementTracker()
    private var sensorMovementTarget: String? = null

    val remote: StateFlow<HudState> = combine(
        identityManager.targetId.filterNotNull(),
        signalingClient.isConnected,
        telemetry.atUiRate,
        telemetry.heardTimes,
        telemetry.ticker
    ) { target, isConnected, latest, heard, now ->
        val lastTs = lastHeardAtMs(heard, target, latest?.timestamp) ?: 0L
        val ageSec = if (lastTs > 0) ((now - lastTs) / 1000).coerceAtLeast(0L) else -1L
        val isTrackerPresent = lastTs > 0 && (now - lastTs) < TRACKER_PRESENT_MS
        val isGpsActive = latest != null && latest.hasPosition()
        val speedMps = latest?.takeIf { isGpsActive && it.speed >= 0f }?.speed
        val speedKmh = speedMps?.let(::metersPerSecondToKmh)
        if (target != sensorMovementTarget) {
            sensorMovement = MovementTracker()
            sensorMovementTarget = target
        }
        // The same row fed again on the next tick is ignored by its time. A row repeating the Sensor's last fix counts as
        // a fix; the distance beyond the accuracy keeps a resting Sensor's repeated fast fix from making MOVING.
        val isMoving = latest?.takeIf { isGpsActive }
            ?.let { sensorMovement.onFix(it.timestamp, it.lat, it.lng, it.accuracy, speedMps) } ?: false
        val lastFixAgeMs = heard?.takeIf { it.deviceId == target }?.fixAtMs?.let { (now - it).coerceAtLeast(0L) }

        HudState(
            selfId = target, // this HUD describes the paired Sensor (ISSUE-NOV17.7-O105)
            isRelayConnected = isConnected,
            isPeerActive = isTrackerPresent,
            // GPS alone: the Monitor cannot see the Sensor's internet or relay link, and TRK already tells it is heard.
            leds = listOf(
                HudLed("GPS", remoteGpsLed(isTrackerPresent, latest?.satsUsed ?: -1, lastFixAgeMs))
            ),
            trackerState = motionState(speedKmh, isMoving),
            speedKmh = speedKmh,
            batteryLevel = latest?.batteryLevel,
            isCharging = latest?.isCharging ?: false,
            tempCelsius = latest?.tempCelsius,
            accuracyMeters = latest?.accuracy ?: 0f,
            telemetryAgeSec = ageSec,
            sequenceId = latest?.sequenceId ?: 0L,
            isChaseMode = isTrackerPresent && latest?.isChaseMode == true,
            isHomeBreached = isTrackerPresent && latest?.isHomeBreached == true,
            chaseCommand = latest?.takeIf { isTrackerPresent }?.chaseCommand ?: com.jd.core.shared.ChaseCommand.AUTO
        )
    }
        .atUiRate()
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), HudState())
}
