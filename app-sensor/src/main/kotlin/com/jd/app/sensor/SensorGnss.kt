package com.jd.app.sensor

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.GnssMeasurementsEvent
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.GnssStatusCompat
import androidx.core.location.LocationManagerCompat
import com.jd.core.shared.EventLevel
import com.jd.core.shared.EventLog
import com.jd.core.shared.GainReading
import com.jd.core.shared.GnssGainLog
import com.jd.core.shared.GnssReport
import com.jd.core.shared.GnssStatusWatch
import com.jd.core.shared.MeasuredSignal
import com.jd.core.shared.SatelliteReading
import com.jd.core.shared.SkySatellite
import com.jd.core.shared.SkySignal
import com.jd.core.shared.SkyTrace
import com.jd.core.shared.SystemLogger
import com.jd.core.shared.UserTextKey
import com.jd.core.shared.gainByBand
import com.jd.core.shared.gnssBandMhz
import com.jd.core.shared.isCodeLocked
import com.jd.core.shared.measuredOfSky
import com.jd.core.shared.skySatelliteId
import com.jd.core.shared.trackedLevels
import com.jd.core.shared.userText
import com.jd.core.ui.GnssBackgroundVerdict
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The Sensor's GNSS callbacks (ISSUE-DEC27.16-O352 (19)): the satellites for the Info screens and the rows
 * (ISSUE-NOV10.8-O84 part 2), the sky and the chip's gain per band for the GPS-only jamming check (ISSUE-DEC24.6-O296),
 * and the watch that registers a silent status anew (ISSUE-DEC25.15-O325, ISSUE-DEC26.5-O335); the receiver's own
 * measured levels, which confirm a fall of the sky (ISSUE-DEC31.2-O380).
 * Registered and called on the main thread; its readings ([satellites], [skyReport], [gainReport], [measuredReport],
 * [isStatusRegistered]) are read on any thread.
 */
class SensorGnss(
    private val context: Context,
    private val eventLog: EventLog,
    private val fixStore: SensorFixStore,
    private val serviceStatus: SensorServiceStatus
) {
    @Volatile var satellites: List<SatelliteReading> = emptyList()
        private set
    @Volatile var skyReport = GnssReport(0L, emptyList<SkySatellite>())
        private set
    @Volatile var gainReport = GnssReport(0L, emptyMap<Int, Float>())
        private set
    @Volatile var measuredReport = GnssReport(0L, emptyMap<SkySignal, Float>())
        private set
    /** The status callback is registered: without it the satellites are not known. */
    @Volatile var isStatusRegistered = false
        private set

    /** The sky's per-second trace around a candidate fall, for the logs (ISSUE-JAN1.11-O388). */
    val skyTrace = SkyTrace({ SystemLogger.i("Sky", it) })

    // Main thread only.
    private var isMeasurementsRegistered = false
    private var gainEventsWithout = 0 // -1 once the chip's gain support is logged.
    private var isMeasuredSkyLogged = false
    private var isUnlockedLogged = false
    private val gainLog = GnssGainLog()
    private val statusWatch = GnssStatusWatch()
    private var savedWithheld: Boolean? = null // GnssBackgroundVerdict as last stored.

    private val statusCallback = object : GnssStatusCompat.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatusCompat) {
            if (statusWatch.onStatus(status.satelliteCount) == GnssStatusWatch.Action.STATUS_BACK) {
                SystemLogger.i("Location", "GNSS status back with ${status.satelliteCount} satellites after ${statusWatch.restarts} restart(s) of its callbacks")
                eventLog.record(EventLevel.INFO, userText(UserTextKey.GNSS_STATUS_BACK, status.satelliteCount))
            }
            saveBackgroundVerdict()
            val inView = (0 until status.satelliteCount).map { i ->
                SatelliteReading(status.getSvid(i), status.getConstellationType(i), status.getCn0DbHz(i), status.usedInFix(i))
            }
            satellites = inView
            skyReport = GnssReport(SystemClock.elapsedRealtime(), (0 until status.satelliteCount).map { i ->
                val type = status.getConstellationType(i)
                val carrierHz = if (status.hasCarrierFrequencyHz(i)) status.getCarrierFrequencyHz(i) else null
                SkySatellite(skySatelliteId(type, status.getSvid(i)), gnssBandMhz(type, carrierHz), status.getCn0DbHz(i), status.getAzimuthDegrees(i))
            })
            // The GPS LED means satellites (Nov19.5): the same count the rows carry as `sats`.
            if (com.jd.core.ui.isSatelliteFix(inView.count { it.usedInFix })) fixStore.markSatelliteFix(System.currentTimeMillis())
        }

        override fun onStopped() {
            satellites = emptyList()
            skyReport = GnssReport(0L, emptyList())
        }
    }

    // The chip's gain control per band; the support is logged once, as chips differ.
    private val measurementsCallback = object : GnssMeasurementsEvent.Callback() {
        override fun onGnssMeasurementsReceived(event: GnssMeasurementsEvent) {
            val measured = event.measurements.size
            when (val action = statusWatch.onMeasurements(measured, SystemClock.elapsedRealtime())) {
                GnssStatusWatch.Action.STATUS_LOST, GnssStatusWatch.Action.RESTART_GNSS -> {
                    SystemLogger.w("Location", "GNSS status silent while the measurements see $measured satellites: its callbacks registered anew (restart ${statusWatch.restarts})")
                    if (action == GnssStatusWatch.Action.STATUS_LOST) eventLog.record(EventLevel.WARNING, userText(UserTextKey.GNSS_STATUS_LOST, measured))
                    saveBackgroundVerdict()
                    restart()
                    return
                }
                GnssStatusWatch.Action.CHECK_BACKGROUND -> {
                    SystemLogger.i("Location", "GNSS status callbacks registered anew in the background: does the phone still withhold the status?")
                    restart()
                    return
                }
                GnssStatusWatch.Action.NONE, GnssStatusWatch.Action.STATUS_BACK -> Unit
            }
            val signals = measuredSignals(event)
            measuredReport = GnssReport(SystemClock.elapsedRealtime(), trackedLevels(signals))
            // Once, for the field checks: the signals the chip reports without their code, left out (ISSUE-JAN2.8-O398).
            if (!isUnlockedLogged) signals.filterNot { isCodeLocked(it.state) }.takeIf { it.isNotEmpty() }?.let { unlocked ->
                val states = unlocked.map { "0x" + it.state.toString(16) }.distinct().joinToString()
                SystemLogger.i("Location", "GNSS measurements without code lock, left out of the jamming check: ${unlocked.size} of ${signals.size} (states $states, median ${unlocked.map { it.cn0DbHz }.sorted()[unlocked.size / 2].toInt()} dB-Hz)")
                isUnlockedLogged = true
            }
            // Once, for the field checks: whether this chip's measurements can confirm the sky's falls.
            if (!isMeasuredSkyLogged) skyReport.freshAt(measuredReport.atMs)?.let { sky ->
                val (measured, clear) = measuredOfSky(sky, measuredReport.value)
                if (clear == 0) return@let
                SystemLogger.i("Location", "GNSS measurements for the jamming check: the receiver measures $measured of the $clear satellites the status shows clear")
                isMeasuredSkyLogged = true
            }
            val gains = gainByBand(gainReadings(event))
            if (gains.isNotEmpty()) gainReport = GnssReport(SystemClock.elapsedRealtime(), gains)
            // For the field checks, a gain leaving its range and a summary every 10 min (ISSUE-DEC30.0-O374).
            gainLog.onGains(gains, SystemClock.elapsedRealtime())?.let { if (gainEventsWithout < 0) SystemLogger.i("Location", it) }
            if (gainEventsWithout < 0) return
            if (gains.isNotEmpty()) {
                SystemLogger.i("Location", "GNSS gain control reported: " + gains.entries.joinToString { "${it.key} MHz ${"%.1f".format(it.value)} dB" })
                gainEventsWithout = -1
            } else if (++gainEventsWithout >= 30) {
                SystemLogger.i("Location", "GNSS gain control not reported by this chip: the GPS-only jamming check judges the sky alone")
                gainEventsWithout = -1
            }
        }
    }

    /** Registers the status and the measurements callbacks, each once. Main thread. */
    fun register() {
        if (isStatusRegistered && isMeasurementsRegistered) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        val locationManager = context.getSystemService(LocationManager::class.java) ?: return
        if (!isStatusRegistered) {
            val isRegistered = try {
                LocationManagerCompat.registerGnssStatusCallback(locationManager, ContextCompat.getMainExecutor(context), statusCallback)
            } catch (e: SecurityException) {
                SystemLogger.e("Location", "GNSS status refused: ${e.message}")
                false
            }
            isStatusRegistered = isRegistered
            if (isRegistered) statusWatch.onRegistered(SystemClock.elapsedRealtime(), serviceStatus.isScreenInFront.value)
            else SystemLogger.w("Location", "No GNSS status: the Info shows no satellites")
        }
        if (isMeasurementsRegistered) return
        try {
            isMeasurementsRegistered = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                locationManager.registerGnssMeasurementsCallback(ContextCompat.getMainExecutor(context), measurementsCallback)
            } else {
                @Suppress("DEPRECATION")
                locationManager.registerGnssMeasurementsCallback(measurementsCallback, Handler(Looper.getMainLooper()))
            }
        } catch (e: SecurityException) {
            SystemLogger.e("Location", "GNSS measurements refused: ${e.message}")
        }
        if (!isMeasurementsRegistered) SystemLogger.w("Location", "No GNSS measurements: no gain control for the jamming check")
    }

    /**
     * The satellite status a phone withholds in the background (ISSUE-DEC26.5-O335): a Sensor screen coming to the front
     * registers a lost status anew, a moment later as the phone lifts its rule then; the user's visit to the battery
     * setting asks for a new check in the background while the phone is known to withhold it.
     */
    fun startWatch(scope: CoroutineScope) {
        savedWithheld = GnssBackgroundVerdict.isWithheld(context)
        scope.launch {
            while (true) {
                delay(SKY_TRACE_TICK_MS)
                traceSecond()
            }
        }
        scope.launch {
            serviceStatus.isScreenInFront.collectLatest { inFront ->
                if (inFront) delay(SCREEN_FRONT_SETTLE_MS)
                withContext(Dispatchers.Main) {
                    if (statusWatch.onScreen(inFront, SystemClock.elapsedRealtime()) == GnssStatusWatch.Action.RESTART_GNSS) {
                        SystemLogger.i("Location", "GNSS status lost: its callbacks registered anew with a Sensor screen in front (restart ${statusWatch.restarts})")
                        restart()
                    }
                }
            }
        }
        serviceStatus.backgroundCheckRequests.drop(1)
            .onEach { withContext(Dispatchers.Main) { if (savedWithheld == true) statusWatch.requestBackgroundCheck() } }
            .launchIn(scope)
    }

    /** Main thread. */
    fun unregister() {
        val locationManager = context.getSystemService(LocationManager::class.java) ?: return
        if (isStatusRegistered) LocationManagerCompat.unregisterGnssStatusCallback(locationManager, statusCallback)
        if (isMeasurementsRegistered) locationManager.unregisterGnssMeasurementsCallback(measurementsCallback)
        isStatusRegistered = false
        isMeasurementsRegistered = false
    }

    /** Stores the watch's verdict on the background when it changes, for the Phone Setup's battery item. Main thread. */
    private fun saveBackgroundVerdict() {
        val withheld = statusWatch.withheldInBackground ?: return
        if (withheld == savedWithheld) return
        savedWithheld = withheld
        GnssBackgroundVerdict.setWithheld(context, withheld)
        if (withheld) SystemLogger.w("Location", "The phone withholds the satellite status from the Sensor in the background: Phone Setup's battery item is missing")
        else SystemLogger.i("Location", "The phone gives the Sensor the satellite status in the background")
    }

    /** One second of the sky for [skyTrace]: the reports still fresh and the last fix. Any thread. */
    private fun traceSecond() {
        val now = SystemClock.elapsedRealtime()
        val fix = fixStore.location
        skyTrace.onSecond(
            SkyTrace.Second(
                now, skyReport.freshAt(now), measuredReport.freshAt(now), gainReport.freshAt(now),
                fix?.let { (SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos) / 1_000_000_000L },
                fix?.takeIf { it.hasAccuracy() }?.accuracy
            )
        )
    }

    /** Registers the callbacks anew, for a status gone silent (ISSUE-DEC25.15-O325). Main thread. */
    private fun restart() {
        unregister()
        register()
    }

    private fun measuredSignals(event: GnssMeasurementsEvent): List<MeasuredSignal> = event.measurements.map { m ->
        MeasuredSignal(m.constellationType, m.svid, if (m.hasCarrierFrequencyHz()) m.carrierFrequencyHz else null, m.cn0DbHz.toFloat(), m.state)
    }

    /** The gain readings of [event]: the band list on Android 13+, else each measurement's own. */
    @Suppress("DEPRECATION")
    private fun gainReadings(event: GnssMeasurementsEvent): List<GainReading> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val bands = event.gnssAutomaticGainControls
            if (bands.isNotEmpty()) return bands.map { GainReading(it.constellationType, it.carrierFrequencyHz.toFloat(), it.levelDb.toFloat()) }
        }
        return event.measurements.filter { it.hasAutomaticGainControlLevelDb() }.map {
            GainReading(it.constellationType, if (it.hasCarrierFrequencyHz()) it.carrierFrequencyHz else null, it.automaticGainControlLevelDb.toFloat())
        }
    }

    private companion object {
        /** MIUI lifts its background location rule about 0.3 s after a Sensor screen comes to the front (O335). */
        const val SCREEN_FRONT_SETTLE_MS = 2_000L
        const val SKY_TRACE_TICK_MS = 1_000L
    }
}
