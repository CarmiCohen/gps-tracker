package com.jd.app.monitor

import com.jd.core.shared.EventLevel
import com.jd.core.shared.EventRecorder
import com.jd.core.shared.GnssStatusWatch
import com.jd.core.shared.GnssStatusWatch.Action
import com.jd.core.shared.GnssSummary
import com.jd.core.shared.SystemLogger
import com.jd.core.shared.UserTextKey
import com.jd.core.shared.userText
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * The Monitor's own satellite status, kept as the Sensor keeps its own (ISSUE-DEC26.5-O341, O335): a phone may withhold
 * the status from a registration made in the background (MIUI's battery saver), while the chip's measurements still
 * come. [GnssStatusWatch] tells from the two when the status is lost; then both are registered anew, again with a
 * Monitor screen in front, and its verdict on the background is stored for the Phone Setup's battery item.
 * Times from [nowMs] are monotonic.
 */
class GnssStatusKeeper(
    private val statuses: () -> Flow<GnssSummary>,
    private val measurementCounts: () -> Flow<Int>,
    private val events: EventRecorder,
    private val loadWithheld: () -> Boolean,
    private val saveWithheld: (Boolean) -> Unit,
    private val nowMs: () -> Long,
    private val watch: GnssStatusWatch = GnssStatusWatch()
) {
    private val registrations = MutableStateFlow(0)
    private val lock = Any()
    @Volatile private var isInFront = false
    private var savedWithheld: Boolean? = null // Under the lock.

    /** The battery setting opened: the user may have lifted the restriction, so check again in the background. */
    fun requestBackgroundCheck() {
        synchronized(lock) { if (savedWithheld == true) watch.requestBackgroundCheck() }
    }

    /** Follows the status until cancelled, giving each to [onStatus]; [screenInFront] tells whether a Monitor screen shows. */
    suspend fun run(screenInFront: StateFlow<Boolean>, onStatus: (GnssSummary) -> Unit) = coroutineScope {
        synchronized(lock) { savedWithheld = loadWithheld() }
        isInFront = screenInFront.value
        launch {
            screenInFront.collectLatest { inFront ->
                isInFront = inFront
                // The phone lifts its background rule a moment after a screen comes to the front.
                if (inFront) delay(SCREEN_FRONT_SETTLE_MS)
                val restart = synchronized(lock) { watch.onScreen(inFront, nowMs()) == Action.RESTART_GNSS }
                if (restart) {
                    SystemLogger.i(TAG, "GNSS status lost: registered anew with a Monitor screen in front (restart ${watch.restarts})")
                    registerAnew()
                }
            }
        }
        registrations.collectLatest {
            synchronized(lock) { watch.onRegistered(nowMs(), isInFront) }
            coroutineScope {
                launch { measurementCounts().collect(::onMeasurements) }
                statuses().collect { status ->
                    onStatus(status)
                    onSatelliteStatus(status.inView)
                }
            }
        }
    }

    private fun onMeasurements(count: Int) {
        when (val action = synchronized(lock) { watch.onMeasurements(count, nowMs()) }) {
            Action.STATUS_LOST, Action.RESTART_GNSS -> {
                SystemLogger.w(TAG, "GNSS status silent while the measurements see $count satellites: registered anew (restart ${watch.restarts})")
                if (action == Action.STATUS_LOST) events.record(EventLevel.WARNING, userText(UserTextKey.GNSS_STATUS_LOST_MONITOR, count))
                saveVerdict()
                registerAnew()
            }
            Action.CHECK_BACKGROUND -> {
                SystemLogger.i(TAG, "GNSS status registered anew in the background: does the phone still withhold it?")
                registerAnew()
            }
            Action.NONE, Action.STATUS_BACK -> Unit
        }
    }

    private fun onSatelliteStatus(count: Int) {
        if (synchronized(lock) { watch.onStatus(count) } == Action.STATUS_BACK) {
            SystemLogger.i(TAG, "GNSS status back with $count satellites after ${watch.restarts} registration(s)")
            events.record(EventLevel.INFO, userText(UserTextKey.GNSS_STATUS_BACK, count))
        }
        saveVerdict()
    }

    /** Stores the watch's verdict on the background when it changes. */
    private fun saveVerdict() {
        val withheld = synchronized(lock) {
            val verdict = watch.withheldInBackground ?: return
            if (verdict == savedWithheld) return
            savedWithheld = verdict
            verdict
        }
        saveWithheld(withheld)
        if (withheld) SystemLogger.w(TAG, "The phone withholds the satellite status from the Monitor in the background: Phone Setup's battery item is missing")
        else SystemLogger.i(TAG, "The phone gives the Monitor the satellite status in the background")
    }

    /** Ends the current registration of the status and the measurements, and makes a new one. */
    private fun registerAnew() {
        registrations.value++
    }

    companion object {
        private const val TAG = "OwnGnss"
        /** MIUI lifts its background rule about 0.3 s after an app screen comes to the front (O335). */
        const val SCREEN_FRONT_SETTLE_MS = 2_000L
    }
}
