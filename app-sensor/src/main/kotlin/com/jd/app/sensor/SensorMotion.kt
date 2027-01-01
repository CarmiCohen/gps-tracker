package com.jd.app.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import com.jd.core.shared.*
import kotlinx.coroutines.CoroutineScope
import java.util.concurrent.atomic.AtomicInteger

/**
 * The motion sensors and their detectors: tilt, lift and vibration of the resting phone (ISSUE-NOV5.2-O11), the
 * barometer's trace (ISSUE-DEC30.0-O371), the sitting periods (ISSUE-NOV25.23-O155) and the minute's peaks for the Graphs.
 * Events arrive on their own thread. Part of [SensorService] (ISSUE-DEC27.16-O352 (19)).
 */
internal class SensorMotion(
    private val context: Context,
    private val sensorManager: SensorManager,
    private val serviceStatus: SensorServiceStatus,
    private val eventLog: EventLog,
    private val alarms: SensorAlarms,
    private val seat: () -> SensorSeat?,
    private val isChaseOn: () -> Boolean,
    private val preemptLoop: () -> Unit
) : SensorEventListener {

    // Raw accelerometer, written on the motion sensor thread, read by the sensing loop.
    val lastAccel = DoubleArray(3)
    // Its gravity estimate also replaces the gravity sensor that phones like the A15 lack. Sit checks with a force but no
    // sign go to logcat only (ISSUE-NOV25.22-O150).
    val sentinel = MotionSentinel(
        onNote = { SystemLogger.i("Motion", it) }, onSitPeriod = ::onSitPeriodEvent, onWindow = ::onStillnessWindow,
        onStillPressureStep = ::onStillPressureStep
    ).apply { isSitDecided = { seat()?.isDecoderInCharge == true } } // The seat decoder knows the seat's state (ISSUE-DEC1.6-O188).
    private val pressureLog = PressureLog(onLine = { SystemLogger.i("Pressure", it) })
    val seatedRows = SeatedRows() // The sitting period on the rows, its end with its length (ISSUE-NOV29.4-O173).
    // Demonstration recording from the PC (ISSUE-DEC1.6-O188).
    val featureBuffer = FeatureBuffer()

    // The minute's peaks for the Graphs (ISSUE-NOV10.8-O84 part 3): offered on the motion sensor thread, taken each minute;
    // the lift panel's height and alerts by the minute and by the second (ISSUE-DEC26.0-O326); the Sitting panel (O180).
    val vibrationPeaks = PeakTracker()
    val tiltPeaks = PeakTracker()
    val liftExtremes = ExtremeTracker()
    val liftSecondExtremes = ExtremeTracker()
    val baroRiseExtremes = ExtremeTracker() // The barometer panel's height above the level before (ISSUE-JAN1.0-O381).
    val liftAlertsInMinute = AtomicInteger()
    val liftAlertsInSecond = AtomicInteger()
    val sitGraph = SitGraphTracker()

    // The phone's own ringing shakes it like a knock (ISSUE-NOV9.2-O62): vibration, noise and light pause while it rings.
    private var ownVibrationWatch: OwnVibrationWatch? = null // Main thread.
    private var motionThread: HandlerThread? = null // Main thread.
    @Volatile private var hasBarometer = false // Written on the main thread, read on the motion sensor thread.
    private var publishedMotionArmed: Boolean? = null // Motion sensor thread only.
    private var publishedVibrationArmed: Boolean? = null // Motion sensor thread only.

    /**
     * Main thread: the sensors and rates of [MotionSensors] (ISSUE-DEC25.8-O321); the magnetometer, where there is one,
     * feeds the seat's rows a swivel's heading (ISSUE-DEC1.6-O188). [onOwnVibration]: the phone rings or notifies.
     */
    fun start(scope: CoroutineScope, onOwnVibration: (Boolean) -> Unit) {
        val handler = Handler(HandlerThread("MotionSensors").also { it.start(); motionThread = it }.looper)
        val found = MotionSensors.registrations.mapNotNull { r ->
            sensorManager.getDefaultSensor(r.type)?.also { sensorManager.registerListener(this, it, r.samplingPeriodUs, handler) }?.type
        }.toSet()
        val accel = Sensor.TYPE_ACCELEROMETER in found
        val magnetic = Sensor.TYPE_MAGNETIC_FIELD in found
        hasBarometer = Sensor.TYPE_PRESSURE in found
        ownVibrationWatch = OwnVibrationWatch(context) { isOwn ->
            sentinel.isOwnVibrationActive = isOwn
            onOwnVibration(isOwn)
            SystemLogger.i("Motion", if (isOwn) "Phone ringing or notifying: vibration, noise and light ignored" else "Phone quiet: vibration, noise and light detected again")
        }.also { it.start(scope, handler) }
        SystemLogger.i(
            "Motion",
            if (SilentNotificationListener.isGranted(context)) "Notification access granted: silent notifications are the phone's own vibration"
            else "Notification access not granted: a silent notification's vibration can count as a knock at the highest settings"
        )
        serviceStatus.setMotion(MotionState(isRunning = accel, hasBarometer = hasBarometer))
        SystemLogger.i(
            "Motion",
            "Accelerometer: $accel, barometer: $hasBarometer, magnetometer: $magnetic. Tilt, lift and sit arm after ${MOTION_ARM_AFTER_STILL_MS / 1000} s of rest"
        )
    }

    /** Main thread: the sensors closed, for chase mode or the service's end. */
    fun stop() {
        sensorManager.unregisterListener(this)
        ownVibrationWatch?.stop()
        ownVibrationWatch = null
        motionThread?.quitSafely()
        motionThread = null
    }

    override fun onSensorChanged(event: SensorEvent) {
        val eventMs = event.timestamp / 1_000_000L // Monotonic sensor time.
        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> {
                lastAccel[0] = event.values[0].toDouble()
                lastAccel[1] = event.values[1].toDouble()
                lastAccel[2] = event.values[2].toDouble()
                sentinel.onAccelerometer(lastAccel[0], lastAccel[1], lastAccel[2], eventMs).forEach(::onMotionAlert)
                featureBuffer.onAccelerometer(lastAccel[0], lastAccel[1], lastAccel[2], sentinel.gravity(), eventMs)
                seat()?.onAccelerometer(lastAccel[0], lastAccel[1], lastAccel[2], sentinel.gravity(), eventMs)
                sitGraph.onSeated(sentinel.isSeated)
                vibrationPeaks.offer(sentinel.vibration)
                sentinel.tiltDegrees?.let(tiltPeaks::offer)
                sentinel.liftHeightM?.let {
                    liftExtremes.offer(it)
                    liftSecondExtremes.offer(it)
                }
                if (sentinel.isArmed != publishedMotionArmed) {
                    publishedMotionArmed = sentinel.isArmed
                    publishMotion()
                    eventLog.record(EventLevel.DETAIL, UserText(if (sentinel.isArmed) UserTextKey.TILT_LIFT_SIT_ARMED else UserTextKey.TILT_LIFT_SIT_WAITING))
                }
                if (sentinel.isVibrationArmed != publishedVibrationArmed) {
                    publishedVibrationArmed = sentinel.isVibrationArmed
                    publishMotion()
                    eventLog.record(EventLevel.DETAIL, UserText(if (sentinel.isVibrationArmed) UserTextKey.VIBRATION_ARMED else UserTextKey.VIBRATION_WAITING))
                }
            }
            Sensor.TYPE_PRESSURE -> {
                featureBuffer.onPressure(event.values[0].toDouble())
                seat()?.onPressure(event.values[0].toDouble())
                sentinel.onPressure(event.values[0].toDouble(), eventMs)?.let(::onMotionAlert)
                sentinel.baroRiseM?.let(baroRiseExtremes::offer)
                pressureLog.onSample(event.values[0].toDouble(), sentinel.baroGapM, eventMs)
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                val (x, y, z) = Triple(event.values[0].toDouble(), event.values[1].toDouble(), event.values[2].toDouble())
                featureBuffer.onMagnetic(x, y, z)
                seat()?.onMagnetic(x, y, z)
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun publishMotion() {
        serviceStatus.setMotion(
            MotionState(
                isRunning = true, isArmed = sentinel.isArmed, hasBarometer = hasBarometer,
                isVibrationArmed = sentinel.isVibrationArmed, isChasePaused = isChaseOn() // A late event in chase mode.
            )
        )
    }

    private fun onMotionAlert(alert: MotionSentinel.Alert) {
        // A sit the decoder in charge decides (ISSUE-DEC1.6-O188): not an alert yet.
        alert.forDecoder?.let { check ->
            seat()?.onFixedSit(check.startMs, check.endMs, alert.detail)
            return
        }
        // A teach page's demonstrations, made on purpose with the Monitor in hand (ISSUE-DEC1.6-O188).
        val isRoundOwn = alert.kind == MotionSentinel.Kind.SIT || alert.kind == MotionSentinel.Kind.VIBRATION
        val isHeld = isRoundOwn && seat()?.isHoldingAlerts() == true
        if (alert.kind == MotionSentinel.Kind.SIT) seatedRows.onSitAlert(isHeld) // A held sit's period stays off the rows.
        if (isHeld) {
            eventLog.record(EventLevel.DETAIL, userText(UserTextKey.TEACH_ALERT_NOT_SENT, alert.kind.word, alert.detail))
            return
        }
        when (alert.kind) {
            MotionSentinel.Kind.TILT -> alarms.queue(RowStatus.TILT_ALERT, userText(UserTextKey.TILT_ALERT, alert.detail), alert.detail.text)
            MotionSentinel.Kind.LIFT -> {
                liftAlertsInMinute.incrementAndGet()
                liftAlertsInSecond.incrementAndGet()
                alarms.queue(RowStatus.LIFT_ALERT, userText(UserTextKey.LIFT_ALERT, alert.detail), alert.detail.text)
            }
            MotionSentinel.Kind.VIBRATION -> alarms.queue(RowStatus.VIBRATION_ALERT, userText(UserTextKey.VIBRATION_ALERT, alert.detail), alert.detail.text)
            MotionSentinel.Kind.SIT -> alarms.queue(RowStatus.SIT_ALERT, userText(UserTextKey.SIT_ALERT_CHECKING, alert.detail), alert.detail.text)
        }
    }

    /** A barometric step with the phone at rest: an Events line, not a lift alarm (ISSUE-DEC30.0-O371). Motion sensor thread. */
    private fun onStillPressureStep(heightChangeM: Double) {
        val height = "%.1f".format(java.util.Locale.US, heightChangeM)
        SystemLogger.i("Motion", "Barometric step of $height m with the phone at rest: no lift alarm")
        eventLog.record(EventLevel.INFO, userText(UserTextKey.LIFT_BARO_STILL_STEP, height))
    }

    /** Each stillness window feeds the Graphs' Sitting panel and logcat (ISSUE-NOV26.0-O163). Motion sensor thread. */
    private fun onStillnessWindow(window: StillnessMeter.Window) {
        SystemLogger.i("Stillness", window.describe())
        sitGraph.onWindow(window)
    }

    /**
     * Records a sitting period's confirmation or end (ISSUE-NOV25.23-O155) and sends the end to the Monitor at once
     * (ISSUE-NOV29.4-O173); sensor times are on the elapsed-realtime clock. Motion sensor thread.
     */
    private fun onSitPeriodEvent(event: SitPeriodEvent) {
        seatedRows.onSitPeriod(event)
        // The quiet end guards against a stand-up the decoder missed: its state is unknown until a label tells it.
        if (event.kind == SitPeriodEvent.Kind.ENDED_QUIET) seat()?.onQuietEnd()
        if (event.kind == SitPeriodEvent.Kind.CONFIRMED) sitGraph.onConfirmed()
        if (event.isEnd) preemptLoop()
        val wallOffsetMs = System.currentTimeMillis() - SystemClock.elapsedRealtime()
        val format = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
        eventLog.record(EventLevel.INFO, event.text { format.format(java.util.Date(it + wallOffsetMs)) })
    }
}
