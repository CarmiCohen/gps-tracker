package com.jd.app.sensor

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import com.jd.core.shared.CameraCheckSchedule
import com.jd.core.shared.CameraLightVerdict
import com.jd.core.shared.LIGHT_RISE_RATIO
import com.jd.core.shared.cameraLightVerdict
import com.jd.core.shared.cameraLux
import java.util.Locale
import com.jd.core.shared.LIGHT_TICK_MS
import com.jd.core.shared.LightDetector
import com.jd.core.shared.LightSaturation
import com.jd.core.shared.PeakTracker
import com.jd.core.shared.SAMSUNG_LIGHT_CCT_LUX_INDEX
import com.jd.core.shared.SAMSUNG_LIGHT_CCT_TYPE
import com.jd.core.shared.SystemLogger
import com.jd.core.shared.lightAlertLimitLux

/**
 * Reads the Sensor's ambient light sensor on its own thread and reports each sudden rise found by [LightDetector]
 * (ISSUE-NOV22.4-O130), like [AcousticMonitor] for noise. It runs only while light detection is switched on, so a
 * switched-off detection keeps the sensor closed. The sensor reports only on a change, so the held reading is fed
 * again every [LIGHT_TICK_MS]: a light that stays on still completes its confirmation, and each minute has a peak.
 * A sensor that saturates to 0 lx under a strong light is recognised by [LightSaturation] (ISSUE-DEC1.0-O182), with
 * Samsung's colour sensor on the same chip as its second reading where the phone has one.
 */
class LightMonitor(
    private val sensorManager: SensorManager,
    /** The camera, which decides a 0 that neither light reading measures (ISSUE-DEC1.3-O187). */
    private val cameraMeter: CameraLightMeter? = null,
    /** Called with the light, the background the rise was compared against, and whether the sensor was saturated. */
    private val onAlert: (lux: Double, referenceLux: Double, saturated: Boolean) -> Unit
) {
    private val lock = Any()
    private val sensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT)

    /** Samsung's colour sensor on the same chip, whose lux tells a saturated 0 from darkness (ISSUE-DEC1.0-O182). */
    private val secondSensor: Sensor? = sensorManager.getSensorList(Sensor.TYPE_ALL)
        .firstOrNull { it.stringType == SAMSUNG_LIGHT_CCT_TYPE }
    @Volatile private var run: Run? = null

    /** False on a phone without a light sensor, which the Monitor is told (ISSUE-NOV22.4-O130). */
    val hasSensor: Boolean get() = sensor != null

    /**
     * True on a phone whose light sensor can read 0 without measuring (a second reading on the same chip) and which has
     * a front camera: only there the camera check is used and its permission asked (ISSUE-DEC1.3-O187).
     */
    val usesCameraCheck: Boolean get() = sensor != null && secondSensor != null && cameraMeter?.hasFrontCamera == true

    /**
     * True while the foreground service holds the camera type: a start in the background (a reboot, an update) is
     * refused it until the Sensor app is opened or its notification tapped, and the check is then not tried.
     */
    @Volatile var canUseCamera = false

    /**
     * True while the phone itself rings or notifies ([OwnVibrationWatch]); its screen lights the sensor in a dark room,
     * which is no intruder, so no alert is raised. The detector still sees the readings.
     */
    @Volatile var isOwnLightActive = false

    /** The rise over the background that alerts, from the Monitor's `Light Sensitivity Threshold` slider. */
    @Volatile var riseRatio: Double = LIGHT_RISE_RATIO

    /** The newest reading and the learned background in lux, null while not measuring. */
    @Volatile var lux: Double? = null
        private set
    @Volatile var floorLux: Double? = null
        private set

    /** The light that alerts now, null while not measuring (ISSUE-NOV25.22-O144). */
    val limitLux: Double? get() = floorLux?.let { lightAlertLimitLux(it, riseRatio) }

    /** Every reading and tick, so the Graphs keep the brightest light of each minute. */
    val luxPeaks = PeakTracker()

    /** The same, taken each second for the Graphs' short periods (ISSUE-NOV30.1-O180). */
    val luxSecondPeaks = PeakTracker()

    /** Starts measuring; does nothing while already measuring or without a light sensor. */
    fun start() {
        synchronized(lock) {
            val light = sensor ?: return
            if (run != null) return
            val thread = HandlerThread("LightMonitor").also { it.start() }
            val started = Run(thread, Handler(thread.looper), LightDetector(riseRatio = riseRatio))
            run = started
            sensorManager.registerListener(started, light, SensorManager.SENSOR_DELAY_NORMAL, started.handler)
            secondSensor?.let { sensorManager.registerListener(started, it, SensorManager.SENSOR_DELAY_NORMAL, started.handler) }
            started.handler.postDelayed(started, LIGHT_TICK_MS)
            SystemLogger.i(
                "Light",
                "Measuring (alert at ${riseRatio}x the background, sensor range ${light.maximumRange.toInt()} lx, " +
                    "second reading ${if (secondSensor != null) "yes" else "no"})"
            )
        }
    }

    fun stop() {
        synchronized(lock) {
            val started = run ?: return
            run = null
            sensorManager.unregisterListener(started)
            started.handler.removeCallbacksAndMessages(null)
            started.thread.quitSafely()
            lux = null
            floorLux = null
            SystemLogger.i("Light", "Stopped")
        }
    }

    /** One start to stop: its own thread, listener, tick and detector, so a late event of a stopped run counts nowhere. */
    private inner class Run(val thread: HandlerThread, val handler: Handler, private val detector: LightDetector) :
        SensorEventListener, Runnable {
        private var heldLux: Double? = null // The newest reading; this run's thread only.
        // ISSUE-DEC1.0-O182, ISSUE-DEC1.3-O187: a 0 lx that means too bright.
        private val saturation = LightSaturation(hasSecondReading = secondSensor != null)
        private var wasUnmeasured = false
        private val cameraSchedule = CameraCheckSchedule()

        /**
         * Asks the camera about the unclear 0 and hands its verdict against the [heldLux] to [saturation] on this run's
         * thread (ISSUE-DEC1.3-O187). A failure leaves the light held.
         */
        private fun checkCamera(heldLux: Double) {
            val meter = cameraMeter ?: return
            val askedAt = saturation.measuredCount
            meter.measure { exposure, failure ->
                val estimate = exposure?.let { cameraLux(it) }
                if (exposure == null || estimate == null) {
                    SystemLogger.i("Light", "Camera check failed: ${failure ?: "no exposure values"}; ${heldLux.toInt()} lx held")
                    return@measure
                }
                val verdict = cameraLightVerdict(estimate, heldLux)
                handler.post {
                    if (run !== this) return@post
                    val taken = saturation.onCameraVerdict(verdict, askedAt, estimate)
                    SystemLogger.i(
                        "Light",
                        String.format(
                            Locale.US, "Camera check: %.1f lx estimated (exposure %.2f ms, ISO %d, f/%.2f, luma %.1f), %.0f lx held: %s",
                            estimate, exposure.exposureNs / 1e6, exposure.iso, exposure.fNumber, exposure.meanLuma, heldLux,
                            when {
                                !taken -> "ignored, the sensor measured meanwhile"
                                verdict == CameraLightVerdict.DARK -> "darkness, the 0 lx is measured"
                                else -> String.format(Locale.US, "light, %.0f lx held", saturation.heldLightLux)
                            }
                        )
                    )
                }
            }
        }

        override fun onSensorChanged(event: SensorEvent) {
            val nowMs = SystemClock.elapsedRealtime()
            if (event.sensor.type != Sensor.TYPE_LIGHT) { // The second reading, fed again by the tick.
                event.values.getOrNull(SAMSUNG_LIGHT_CCT_LUX_INDEX)?.let { saturation.onSecondLux(it.toDouble(), nowMs) }
                return
            }
            val reading = event.values[0].toDouble()
            heldLux = reading
            if (saturation.onReading(reading, detector.floorLux, riseRatio, nowMs)) {
                SystemLogger.i("Light", "Sensor saturated after ${saturation.brightLux.toInt()} lx: a 0 lx reading taken as brighter light")
            } else if (reading == 0.0) {
                saturation.freshSecondLux(nowMs)?.let { SystemLogger.i("Light", "A 0 lx reading replaced by the second reading: ${it.toInt()} lx") }
            }
            offer(reading, nowMs)
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

        /** The tick: the held reading again. */
        override fun run() {
            heldLux?.let { offer(it, SystemClock.elapsedRealtime()) }
            handler.postDelayed(this, LIGHT_TICK_MS)
        }

        private fun offer(reading: Double, nowMs: Long) {
            if (run !== this) return // Stopped.
            val saturated = saturation.isGuessedSaturation(reading, nowMs)
            val unclear = saturation.isUnclear(reading, nowMs)
            if (unclear != wasUnmeasured) {
                wasUnmeasured = unclear
                SystemLogger.i(
                    "Light",
                    if (unclear) "Sensor not measuring (0 lx, no second reading): ${saturation.heldLightLux.toInt()} lx held"
                    else "Sensor measuring again"
                )
            }
            if (cameraSchedule.isDue(unclear && canUseCamera && usesCameraCheck, nowMs)) {
                checkCamera(saturation.heldLightLux)
            }
            val shown = saturation.shownLux(reading, nowMs)
            lux = shown
            luxPeaks.offer(shown)
            luxSecondPeaks.offer(shown)
            detector.riseRatio = riseRatio // A slider change applies at once, without relearning the background.
            val isAlert = detector.onLux(saturation.fedLux(reading, nowMs), nowMs)
            floorLux = detector.floorLux
            if (isAlert && !isOwnLightActive) detector.alertReferenceLux?.let { onAlert(shown, it, saturated) }
        }
    }
}
