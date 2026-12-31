package com.jd.app.sensor

import android.content.Context
import android.os.SystemClock
import com.jd.core.network.SignalingClient
import com.jd.core.shared.*
import com.jd.core.ui.getAppVersionName
import com.jd.core.ui.readPhoneState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** This phone's Info, for its own Info screen and the Monitors' (ISSUE-NOV10.8-O84 part 2). Part of [SensorService] (ISSUE-DEC27.16-O352 (19)). */
internal class SensorInfoFeed(
    private val context: Context,
    private val signalingClient: SignalingClient,
    private val serviceStatus: SensorServiceStatus,
    private val fixStore: SensorFixStore,
    private val homeArea: HomeAreaWatch,
    private val gnssWatch: SensorGnss,
    private val relayLink: SensorRelayLink,
    private val motionSentinel: MotionSentinel,
    private val acousticMonitor: AcousticMonitor,
    private val lightMonitor: LightMonitor,
    private val behaviour: () -> SensorBehaviour
) {
    /**
     * Sends the Info to the Monitors every [SENSOR_INFO_SEND_INTERVAL_MS] for [SENSOR_INFO_ANSWER_WINDOW_MS] after each
     * request; an open Monitor Info screen asks again before the window ends. The satellite list, most of the Info's
     * size, goes with it only for [SENSOR_INFO_SATELLITE_WINDOW_MS] after a request that asks for it, so one Monitor's
     * open list is not ended by another Monitor's request (ISSUE-NOV15.5-O99 part 1).
     */
    fun answerRequests(scope: CoroutineScope) {
        scope.launch {
            var satellitesUntilMs = 0L
            signalingClient.infoRequestFlow.collectLatest { wantsSatellites ->
                val requestedAtMs = SystemClock.elapsedRealtime()
                if (wantsSatellites) satellitesUntilMs = requestedAtMs + SENSOR_INFO_SATELLITE_WINDOW_MS
                val untilMs = requestedAtMs + SENSOR_INFO_ANSWER_WINDOW_MS
                while (SystemClock.elapsedRealtime() < untilMs) {
                    val info = build()
                    signalingClient.sendSensorInfo(if (SystemClock.elapsedRealtime() < satellitesUntilMs) info else info.withoutSatelliteList())
                    delay(SENSOR_INFO_SEND_INTERVAL_MS)
                }
            }
        }
    }

    /** The Info now. Any thread. */
    fun build(): SensorInfo {
        val nowMs = System.currentTimeMillis()
        val nowElapsedMs = SystemClock.elapsedRealtime()
        val startedElapsedMs = serviceStatus.startTimeMillis.value
        val motion = serviceStatus.motion.value
        val microphone = serviceStatus.microphone.value
        val behaviour = behaviour()
        val fix = fixStore.location
        val home = homeArea.currentArea
        val hasAccelerometer = motion.isRunning
        val inView = gnssWatch.satellites // one read, so the list and its summary agree
        val gnss = gnssSummary(inView)
        val relayTraffic = relayLink.relayTraffic
        return SensorInfo(
            capturedAtMs = nowMs,
            sensorId = relayLink.selfId,
            version = getAppVersionName(context),
            serviceStartedAtMs = if (startedElapsedMs > 0L) nowMs - (nowElapsedMs - startedElapsedMs) else 0L,
            motion = motionStatusText(motion, behaviour),
            isMotionArmed = motion.isArmed && motion.isVibrationArmed,
            microphone = microphoneStatusText(microphone),
            isMicrophoneFaulty = microphone.isNoiseDetectionOff,
            behaviourRevision = behaviour.revision,
            link = signalingClient.linkStats.value,
            isMonitorOnline = relayLink.isMonitorOnline,
            lastMonitorId = signalingClient.monitorIdFlow.value,
            queuedRows = signalingClient.queuedRowCount(),
            // The fix's age from the monotonic clock, as the GPS time may differ from the phone's clock.
            fixTimeMs = fix?.let { nowMs - (SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos) / 1_000_000L } ?: 0L,
            lat = fix?.latitude ?: 0.0,
            lng = fix?.longitude ?: 0.0,
            accuracyM = fix?.accuracy ?: 0f,
            speedMps = fix?.takeIf { it.hasSpeed() }?.speed,
            homeDistanceM = fix?.takeIf { home.isActive }?.let { loc ->
                home.points.minOf { SpatialMath.calculateDistance(loc.latitude, loc.longitude, it.lat, it.lng) }
            },
            homeRadiusM = home.takeIf { it.isActive }?.radiusMeters,
            satellites = inView,
            satellitesUsed = gnss.used,
            satellitesInView = gnss.inView,
            meanCn0DbHz = gnss.meanCn0DbHz,
            vibrationG = if (hasAccelerometer) (motionSentinel.vibration / STANDARD_GRAVITY).toFloat() else null,
            vibrationPeakG = if (hasAccelerometer) (motionSentinel.vibrationPeak / STANDARD_GRAVITY).toFloat() else null,
            vibrationLimitG = (motionSentinel.vibrationThreshold / STANDARD_GRAVITY).toFloat(),
            tiltDeg = motionSentinel.tiltDegrees?.toFloat(),
            tiltLimitDeg = motionSentinel.tiltThresholdDegrees.toFloat(),
            pressureHpa = motionSentinel.pressureHpa?.toFloat(),
            noiseDbfs = acousticMonitor.levelDbfs?.toFloat(),
            noiseFloorDbfs = acousticMonitor.floorDbfs?.toFloat(),
            lux = lightMonitor.lux?.toFloat(),
            lightFloorLux = lightMonitor.floorLux?.toFloat(),
            isLightSensorMissing = !lightMonitor.hasSensor,
            phone = readPhoneState(context),
            relayTraffic = relayTraffic.takeIf { it.updatedAtMs > 0L }
        )
    }
}
