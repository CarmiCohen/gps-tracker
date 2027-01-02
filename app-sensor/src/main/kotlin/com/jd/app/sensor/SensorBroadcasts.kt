package com.jd.app.sensor

import android.Manifest
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.UserManager
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat
import com.jd.core.network.DefaultNetworkWatch
import com.jd.core.network.SignalingClient
import com.jd.core.shared.*
import com.jd.core.ui.getAppVersionName
import com.jd.core.ui.registerSystemReceiver
import java.io.File

/**
 * What the system tells the Sensor: the battery and the heat, the default network, the stop's last word, the phone's
 * first unlock and the PC's demonstration commands. Registered after the permission check, unregistered at the
 * service's end. Part of [SensorService] (ISSUE-DEC27.16-O352 (19)).
 */
internal class SensorBroadcasts(
    private val service: Service,
    private val signalingClient: SignalingClient,
    private val eventLog: EventLog,
    private val power: PowerWatch,
    private val featureBuffer: FeatureBuffer,
    private val seat: () -> SensorSeat?,
    private val onShutdown: () -> Unit,
    private val refreshSamplingRate: () -> Unit
) {
    private val powerManager = service.getSystemService(Context.POWER_SERVICE) as PowerManager

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = onBattery(intent)
    }

    private val thermalListener = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        PowerManager.OnThermalStatusChangedListener { status ->
            eventLog.record(EventLevel.DETAIL, userText(UserTextKey.THERMAL_STATUS_CHANGED, status))
            refreshSamplingRate()
        }
    } else null

    // The SIM carrying the data, kept past the network's loss: a pulled SIM's data ends before its broadcast (ISSUE-DEC25.9-O322).
    private val dataPath = DataPathWatch()

    // A network switch reconnects at once and is an Events line (ISSUE-DEC26.2-O327); each new default feeds the data path.
    private val networkWatch = DefaultNetworkWatch(service, signalingClient, eventLog) { capabilities ->
        val isCellular = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
        dataPath.onDefaultNetwork(isCellular, if (isCellular) dataSimSlot() else NO_SLOT)
    }

    // The stop's last word, sent once: a shutdown's word is not followed by onDestroy's (ISSUE-NOV22.10-O137).
    @Volatile private var stopWord: SilenceCause? = null

    private val lastWordReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (isInitialStickyBroadcast) return // The SIM's state at registration, not a change.
            val reading = power.reading
            val cause = lastWordFor(intent, dataPath.cellularSlot, reading.batteryLevel, reading.isPluggedIn) ?: return
            eventLog.record(EventLevel.WARNING, userText(UserTextKey.GOING_SILENT, cause.wire))
            if (intent.action != Intent.ACTION_SHUTDOWN) return signalingClient.sendLastWord(cause)
            onShutdown() // The system now switches the radios off: no jamming alarm (ISSUE-JAN2.8-O397).
            sayStopWord(cause)
        }
    }

    // Demonstration recording from the PC over adb (ISSUE-DEC1.6-O188); only the shell holds DUMP.
    private val demoRecorder by lazy {
        DemoRecorder(
            featureBuffer,
            File(service.getExternalFilesDir(null) ?: service.filesDir, "recordings"),
            mapOf("model" to Build.MODEL, "version" to getAppVersionName(service))
        )
    }

    private val demoReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // Recordings and the seat's files are on external storage, closed until the first unlock (ISSUE-DEC24.20-O313).
            val seat = seat() ?: run {
                resultData = "error: the phone was not unlocked since its start"
                return
            }
            val now = System.currentTimeMillis()
            val result = when (val command = intent.getStringExtra(SensorService.DEMO_EXTRA_COMMAND)) {
                "start" -> { demoRecorder.start(now); "started" }
                "save" -> demoRecorder.save(intent.getStringExtra(SensorService.DEMO_EXTRA_NAME).orEmpty(), now)
                    ?.let { "saved ${it.absolutePath}" } ?: "error: invalid name or nothing recorded"
                else -> seat.command(command, intent.getStringExtra(SensorService.DEMO_EXTRA_SEAT)) ?: "error: unknown command"
            }
            SystemLogger.i("DemoRecorder", result)
            resultData = result
        }
    }

    private val unlockGate = UnlockGate()
    private var isUnlockReceiverRegistered = false
    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = unlockGate.onUnlocked()
    }

    fun register() {
        registerBattery()
        registerLastWord()
        registerDemo()
        thermalListener?.let { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) powerManager.addThermalStatusListener(it) }
    }

    /** Runs [action] now, or at the first unlock when the service started before it (ISSUE-DEC24.20-O313). */
    fun whenUnlocked(action: () -> Unit) {
        unlockGate.whenUnlocked(action)
        val userManager = service.getSystemService(UserManager::class.java)
        if (userManager.isUserUnlocked) return unlockGate.onUnlocked()
        SystemLogger.i("SensorService", "Started before the phone's first unlock: the seat waits for it")
        registerSystemReceiver(service, unlockReceiver, IntentFilter(Intent.ACTION_USER_UNLOCKED))
        isUnlockReceiverRegistered = true
        if (userManager.isUserUnlocked) unlockGate.onUnlocked() // Unlocked while registering.
    }

    /** The stop's last word to the Monitors, once. */
    fun sayStopWord(cause: SilenceCause) {
        if (stopWord != null) return
        stopWord = cause
        signalingClient.sendLastWord(cause)
    }

    fun unregister() {
        try { service.unregisterReceiver(batteryReceiver) } catch (_: Exception) {}
        try { service.unregisterReceiver(lastWordReceiver) } catch (_: Exception) {}
        networkWatch.unregister()
        try { service.unregisterReceiver(demoReceiver) } catch (_: Exception) {}
        if (isUnlockReceiverRegistered) try { service.unregisterReceiver(unlockReceiver) } catch (_: Exception) {}
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            thermalListener?.let { powerManager.removeThermalStatusListener(it) }
        }
    }

    private fun registerBattery() {
        try {
            service.registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let(::onBattery)
        } catch (e: Exception) {
            SystemLogger.e("SensorService", "Failed to register battery receiver: ${e.message}")
        }
    }

    private fun registerLastWord() {
        networkWatch.register()
        try {
            val filter = IntentFilter().apply { LAST_WORD_ACTIONS.forEach(::addAction) }
            // Protected system broadcasts: other apps cannot fake them; the SIM's comes from the phone process (ISSUE-DEC25.8-O320).
            registerSystemReceiver(service, lastWordReceiver, filter)
        } catch (e: Exception) {
            SystemLogger.e("SensorService", "Failed to register the last-word receiver: ${e.message}")
        }
    }

    private fun registerDemo() {
        try {
            ContextCompat.registerReceiver(
                service, demoReceiver, IntentFilter(SensorService.DEMO_ACTION), Manifest.permission.DUMP, null, ContextCompat.RECEIVER_EXPORTED
            )
        } catch (e: Exception) {
            SystemLogger.e("SensorService", "Failed to register the demo receiver: ${e.message}")
        }
    }

    private fun onBattery(intent: Intent) {
        power.onBattery(
            level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1),
            scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1),
            status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1),
            plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0),
            tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE),
            nowMs = System.currentTimeMillis()
        )
        refreshSamplingRate()
    }

    private fun dataSimSlot(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            SubscriptionManager.getSlotIndex(SubscriptionManager.getDefaultDataSubscriptionId())
        } else NO_SLOT
}
