package com.jd.app.monitor

import com.jd.core.network.ForensicIdentityManager
import com.jd.core.network.SignalingClient
import com.jd.core.shared.LocationUpdate
import com.jd.core.shared.atUiRate
import com.jd.core.ui.isSatelliteFix
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update

/** Returns this update only if it came from [deviceId], so another device's data is never displayed. */
fun LocationUpdate?.ifFrom(deviceId: String?): LocationUpdate? = this?.takeIf { it.deviceId == deviceId }

/**
 * The paired Sensor's rows as they arrive, read by the HUD, the map and the Info screen (ISSUE-DEC27.16-O352 (19)).
 * This phone's own fixes are stored by OwnTrailRecorder in the session service (ISSUE-NOV27.2-O170).
 */
class MonitorTelemetry(
    scope: CoroutineScope,
    signalingClient: SignalingClient,
    identityManager: ForensicIdentityManager
) {
    private val latest = MutableStateFlow<LocationUpdate?>(null)

    /** The newest row, only the paired Sensor's. */
    val paired: Flow<LocationUpdate?> = combine(latest, identityManager.targetId) { row, target -> row.ifFrom(target) }

    /** [paired] at the screens' rate. */
    val atUiRate: Flow<LocationUpdate?> = paired.atUiRate()

    private val _heardTimes = MutableStateFlow<HeardTimes?>(null)

    /** When the paired Sensor's newest row and satellite fix were heard, the Monitor's clock (ISSUE-DEC28.7-O361). */
    val heardTimes: StateFlow<HeardTimes?> = _heardTimes.asStateFlow()

    /** The screens' one-second clock. */
    val ticker: Flow<Long> = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(1000L)
        }
    }

    init {
        signalingClient.telemetryFlow
            .onEach { update ->
                latest.value = update
                val arrivedAtMs = System.currentTimeMillis()
                _heardTimes.update { it.onRow(update, arrivedAtMs, isFix = isSatelliteFix(update.satsUsed)) }
            }
            .launchIn(scope)
    }

    /** Forgets the newest row, for a cleared trail or a reinitialization. */
    fun forgetLatest() {
        latest.value = null
    }
}
