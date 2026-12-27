package com.jd.app.sensor

import com.jd.core.shared.DuplicateSensorState
import com.jd.core.shared.LocationUpdate
import com.jd.core.shared.SensorBehaviour
import com.jd.core.shared.UserText
import com.jd.core.shared.UserTextArg
import com.jd.core.shared.UserTextKey
import com.jd.core.shared.andList
import com.jd.core.shared.userText
import com.jd.core.ui.Texts
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Whether [SensorService] is running its sensing components, as reported by the service itself
 * (ISSUE-NOV6.4-O34, updated Nov7.34 for ISSUE-NOV7.2-O36). Tracks running state and start time
 * for live uptime calculations.
 */
@Singleton
class SensorServiceStatus @Inject constructor() {
    /** The two-Sensors warning, for the service's notification and the screen's banner (ISSUE-DEC15.4-O243). */
    val duplicateSensor = DuplicateSensorState()

    private val running = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = running.asStateFlow()

    private val startTime = MutableStateFlow(0L)
    val startTimeMillis: StateFlow<Long> = startTime.asStateFlow()

    private val microphoneState = MutableStateFlow(MicrophoneState.OFF)
    val microphone: StateFlow<MicrophoneState> = microphoneState.asStateFlow()

    fun setMicrophone(state: MicrophoneState) {
        microphoneState.value = state
    }

    private val motionState = MutableStateFlow(MotionState())
    val motion: StateFlow<MotionState> = motionState.asStateFlow()

    fun setMotion(state: MotionState) {
        motionState.value = state
    }

    private val refused = MutableStateFlow(RefusedAccess())
    /** What Android refused the running service at its last start command (ISSUE-NOV8.103-O60). */
    val refusedAccess: StateFlow<RefusedAccess> = refused.asStateFlow()

    fun setRefusedAccess(access: RefusedAccess) {
        refused.value = access
    }

    private val screenInFront = MutableStateFlow(false)
    /** A Sensor screen is in front: a phone's background rule spares the app then (ISSUE-DEC26.5-O335). */
    val isScreenInFront: StateFlow<Boolean> = screenInFront.asStateFlow()

    fun setScreenInFront(inFront: Boolean) {
        screenInFront.value = inFront
    }

    private val backgroundChecks = MutableStateFlow(0)
    /** Counts the user's visits to the battery setting, each asking the service for a new background check (O335). */
    val backgroundCheckRequests: StateFlow<Int> = backgroundChecks.asStateFlow()

    fun requestBackgroundCheck() {
        backgroundChecks.value++
    }

    private val nextSequenceValue = MutableStateFlow(0L)

    /**
     * The sequence number the service gives its next row; 0 until a service ran in this process. Kept after a stop, so a
     * settings file exported then still continues the numbering (ISSUE-NOV10.8-O80, ISSUE-NOV5.2-O16).
     */
    val nextSequence: StateFlow<Long> = nextSequenceValue.asStateFlow()

    fun setNextSequence(next: Long) {
        nextSequenceValue.value = next
    }

    /** Reads the running service's history rows for the settings file (ISSUE-DEC27.6-O343); null while no service runs. */
    @Volatile
    var historyReader: (() -> List<LocationUpdate>)? = null

    fun markRunning(startTimeMs: Long = currentElapsedRealtime()) {
        startTime.value = startTimeMs
        running.value = true
    }

    fun markStopped() {
        startTime.value = 0L
        running.value = false
        microphoneState.value = MicrophoneState.OFF
        motionState.value = MotionState()
        refused.value = RefusedAccess()
    }

    fun resetUptime(nowMs: Long = currentElapsedRealtime()) {
        if (running.value) {
            startTime.value = nowMs
        }
    }

    companion object {
        fun currentElapsedRealtime(): Long {
            return try {
                android.os.SystemClock.elapsedRealtime()
            } catch (_: Throwable) {
                System.currentTimeMillis()
            }
        }
    }
}

/** Formats elapsed uptime between [startTimeMs] and [nowMs] as HH:mm:ss. */
fun formatUptime(startTimeMs: Long, nowMs: Long): String {
    if (startTimeMs <= 0L || nowMs < startTimeMs) return "00:00:00"
    val diffSec = (nowMs - startTimeMs) / 1000L
    val hours = diffSec / 3600L
    val minutes = (diffSec % 3600L) / 60L
    val seconds = diffSec % 60L
    return String.format(java.util.Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
}

/** What the Sensor's noise detection is doing (ISSUE-NOV5.2-O11 Group 4). */
enum class MicrophoneState {
    /** The service is not running. */
    OFF,
    /** RECORD_AUDIO is not granted. */
    NO_PERMISSION,
    /** The service was started in the background (after a reboot), where Android forbids the microphone until the Sensor app is opened. */
    NEEDS_APP_OPEN,
    LISTENING,
    /** The microphone delivers only zeros: Android or another app has silenced it. */
    SILENCED,
    /** The phone has no usable microphone, or it failed. */
    UNAVAILABLE,
    /** The Monitor does not use the microphone, so it stays closed (ISSUE-NOV25.9-O140). */
    TURNED_OFF,
    /** Closed to save the battery in chase mode (ISSUE-DEC22.7-O264). */
    CHASE_PAUSED;

    /**
     * The running service cannot detect noise, which every telemetry row tells the Monitor (ISSUE-NOV8.103-O60).
     * [OFF] is not reported: the service is stopped, or is starting and has not opened the microphone yet. [TURNED_OFF]
     * is the Monitor user's own choice, not a fault to warn about (ISSUE-NOV10.8-O83).
     */
    val isNoiseDetectionOff: Boolean get() = this != OFF && this != LISTENING && this != TURNED_OFF && this != CHASE_PAUSED
}

/**
 * The while-in-use access Android refused the service because it was started in the background, after a reboot
 * (ISSUE-NOV8.103-O60). [microphone] counts only when RECORD_AUDIO is granted. A notification tap or opening the Sensor
 * app sends a start command that Android allows to take both. [camera] counts only where the light check uses it and
 * CAMERA is granted (ISSUE-DEC1.3-O187).
 */
data class RefusedAccess(val location: Boolean = false, val microphone: Boolean = false, val camera: Boolean = false) {
    val isAny: Boolean get() = location || microphone || camera
}

/** The title of the tap-to-enable notification, or null when nothing was refused (user decision, 2026-11-09). */
fun restartNotificationTitle(refused: RefusedAccess, texts: Texts): String? = when {
    refused.location -> texts.get(R.string.sensor_restart_tracking_off)
    refused.microphone -> texts.get(R.string.sensor_restart_noise_off)
    refused.camera -> texts.get(R.string.sensor_restart_light_off)
    else -> null
}

/** The text under [restartNotificationTitle]: what stopped when the phone restarted. */
fun restartNotificationText(refused: RefusedAccess, texts: Texts): String = texts.get(
    when {
        refused.location -> R.string.sensor_restart_location_text
        refused.microphone -> R.string.sensor_restart_microphone_text
        else -> R.string.sensor_restart_camera_text
    }
)

/** The background location line of the Sensor console ("Allow all the time", ISSUE-NOV8.103-O60). */
fun backgroundLocationStatusText(isAllowedAllTheTime: Boolean, texts: Texts): String = texts.get(
    R.string.sensor_background_location,
    texts.get(if (isAllowedAllTheTime) R.string.sensor_background_automatic else R.string.sensor_background_needs_tap)
)

/**
 * What tilt and lift (ISSUE-NOV5.2-O11 Group 5), sit (ISSUE-NOV25.22-O150) and vibration (Group 7) detection is doing.
 * [isRunning] is false while the service is stopped. [isArmed] is tilt, lift and sit; vibration arms on its own, so a
 * knock leaves them armed.
 */
data class MotionState(
    val isRunning: Boolean = false,
    val isArmed: Boolean = false,
    val hasBarometer: Boolean = false,
    val isVibrationArmed: Boolean = false,
    /** The motion sensors are closed to save the battery in chase mode (ISSUE-DEC22.7-O264). */
    val isChasePaused: Boolean = false
)

/** The motion kinds inhibited on the Monitor (ISSUE-DEC6.1-O205), in the order of the line's title (ISSUE-NOV15.2-O97); they are still detected (ISSUE-NOV25.9-O140). */
fun switchedOffMotionKinds(behaviour: SensorBehaviour): List<UserTextKey> = listOfNotNull(
    UserTextKey.EVIDENCE_TILT.takeUnless { behaviour.tiltAlert },
    UserTextKey.EVIDENCE_LIFT.takeUnless { behaviour.liftAlert },
    UserTextKey.EVIDENCE_SIT.takeUnless { behaviour.sitAlert },
    UserTextKey.EVIDENCE_VIBRATION.takeUnless { behaviour.vibrationAlert }
)

/**
 * The Motion value of the Info screens, by key (ISSUE-NOV25.22-O152), its one place since SIMP-NOV15.5-S1 (the Info line
 * carries the label); it names the kinds switched off on the Monitor (ISSUE-NOV15.2-O97).
 */
fun motionStatusText(state: MotionState, behaviour: SensorBehaviour = SensorBehaviour()): UserText {
    val restS = com.jd.core.shared.MOTION_ARM_AFTER_STILL_MS / 1000
    val text = when {
        state.isChasePaused -> return UserText(UserTextKey.INFO_CHASE_PAUSED)
        !state.isRunning -> return UserText(UserTextKey.INFO_OFF)
        state.isArmed && state.isVibrationArmed -> UserText(if (state.hasBarometer) UserTextKey.MOTION_ARMED_BAROMETER else UserTextKey.MOTION_ARMED)
        state.isArmed -> userText(UserTextKey.MOTION_TILT_ARMED, restS)
        state.isVibrationArmed -> userText(UserTextKey.MOTION_VIBRATION_ARMED, restS)
        else -> userText(UserTextKey.MOTION_ARMS, restS)
    }
    val off = switchedOffMotionKinds(behaviour)
    return if (off.isEmpty()) text else userText(UserTextKey.MOTION_INHIBITED, text, andList(off.map(UserTextArg::of)))
}

/** The Microphone value of the Info screens, by key, its one place since SIMP-NOV15.5-S1 (the Info line carries the label). */
fun microphoneStatusText(state: MicrophoneState): UserText = UserText(
    when (state) {
        MicrophoneState.OFF -> UserTextKey.INFO_OFF
        MicrophoneState.NO_PERMISSION -> UserTextKey.MICROPHONE_DENIED
        MicrophoneState.NEEDS_APP_OPEN -> UserTextKey.MICROPHONE_NEEDS_APP_OPEN
        MicrophoneState.LISTENING -> UserTextKey.MICROPHONE_LISTENING
        MicrophoneState.SILENCED -> UserTextKey.MICROPHONE_SILENCED
        MicrophoneState.UNAVAILABLE -> UserTextKey.MICROPHONE_UNAVAILABLE
        MicrophoneState.TURNED_OFF -> UserTextKey.MICROPHONE_TURNED_OFF
        MicrophoneState.CHASE_PAUSED -> UserTextKey.INFO_CHASE_PAUSED
    }
)

