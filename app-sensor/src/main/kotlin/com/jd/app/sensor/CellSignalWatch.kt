package com.jd.app.sensor

import android.content.Context
import android.os.Build
import android.telephony.PhoneStateListener
import android.telephony.ServiceState
import android.telephony.SignalStrength
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.jd.core.shared.SystemLogger

/** The cellular level as the jamming check reads it (ISSUE-DEC1.2-O184): [dbm] null with no service or while not known. */
data class CellLevel(val dbm: Int?, val isNoService: Boolean) {
    companion object {
        val UNKNOWN = CellLevel(null, false)

        /**
         * Without a ready SIM nothing is known: such a phone is never in service, which is no fall. A reading outside the
         * real range (the platform's "unavailable") is not known either.
         */
        fun of(isSimReady: Boolean, isInService: Boolean?, dbm: Int?): CellLevel = when {
            !isSimReady || isInService == null -> UNKNOWN
            !isInService -> CellLevel(null, true)
            else -> CellLevel(dbm?.takeIf { it in MIN_DBM..MAX_DBM }, false)
        }

        private const val MIN_DBM = -150
        private const val MAX_DBM = -20
    }
}

/**
 * Follows the cellular signal and service state; neither listener needs a permission. Start and stop on the main thread.
 */
class CellSignalWatch(private val context: Context) {
    @Volatile var level: CellLevel = CellLevel.UNKNOWN
        private set

    private val telephony = context.getSystemService(TelephonyManager::class.java)
    private var isInService: Boolean? = null
    private var dbm: Int? = null
    private var callback: Any? = null

    fun start() {
        val manager = telephony ?: return
        try {
            callback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) startCallback(manager) else startListener(manager)
        } catch (e: Exception) {
            SystemLogger.w("CellSignal", "Cellular signal not followed: ${e.message}")
        }
    }

    fun stop() {
        val manager = telephony ?: return
        val registered = callback ?: return
        callback = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) manager.unregisterTelephonyCallback(registered as TelephonyCallback)
        else @Suppress("DEPRECATION") manager.listen(registered as PhoneStateListener, PhoneStateListener.LISTEN_NONE)
    }

    @Synchronized
    private fun onServiceState(state: ServiceState) {
        isInService = state.state == ServiceState.STATE_IN_SERVICE
        publish()
    }

    @Synchronized
    private fun onSignal(strength: SignalStrength) {
        dbm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            strength.cellSignalStrengths.firstOrNull()?.dbm
        } else {
            @Suppress("DEPRECATION")
            strength.gsmSignalStrength.takeIf { it in 0..31 }?.let { -113 + 2 * it } // ASU to dBm.
        }
        publish()
    }

    private fun publish() {
        level = CellLevel.of(telephony?.simState == TelephonyManager.SIM_STATE_READY, isInService, dbm)
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun startCallback(manager: TelephonyManager): TelephonyCallback {
        val cb = object : TelephonyCallback(), TelephonyCallback.SignalStrengthsListener, TelephonyCallback.ServiceStateListener {
            override fun onSignalStrengthsChanged(signalStrength: SignalStrength) = onSignal(signalStrength)
            override fun onServiceStateChanged(serviceState: ServiceState) = onServiceState(serviceState)
        }
        manager.registerTelephonyCallback(ContextCompat.getMainExecutor(context), cb)
        return cb
    }

    @Suppress("DEPRECATION")
    private fun startListener(manager: TelephonyManager): PhoneStateListener {
        val listener = object : PhoneStateListener() {
            override fun onSignalStrengthsChanged(signalStrength: SignalStrength) = onSignal(signalStrength)
            override fun onServiceStateChanged(serviceState: ServiceState) = onServiceState(serviceState)
        }
        manager.listen(listener, PhoneStateListener.LISTEN_SIGNAL_STRENGTHS or PhoneStateListener.LISTEN_SERVICE_STATE)
        return listener
    }
}
