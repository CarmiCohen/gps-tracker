package com.jd.core.shared

import kotlinx.serialization.Serializable

/**
 * Project Revolution: Master Telemetry & Command Models
 * Hardened for Zero-Allocation Pooling, E2EE, and Forensic Integrity.
 */

@Serializable
data class LocationUpdate(
    var deviceId: String = "", // Added for Multi-Peer identification (R-ID 768)
    var lat: Double = 0.0,
    var lng: Double = 0.0,
    var accuracy: Float = 0f,
    var speed: Float = -1f,
    var bearing: Float = 0f,
    var altitude: Double = 0.0,
    var timestamp: Long = 0L,
    var monotonicNanos: Long = 0L,
    var serverArrivalTs: Long = 0L, 
    var sequenceId: Long = 0L,
    var isCharging: Boolean = false,
    /**
     * A charger is connected, also while a held battery is not charging; null when not known (rows from Sensors before
     * Nov17.15 and backfilled rows), and the Monitor then falls back to [isCharging] (ISSUE-NOV17.15-O114).
     */
    var isPluggedIn: Boolean? = null,
    /** Battery percent, null when not known (SIMP-NOV17.7-S1). */
    var batteryLevel: Int? = null,
    /**
     * The jamming check's signals (ISSUE-DEC1.2-O184), live rows only: the cellular level, null with no service
     * ([isCellNoService]) or while not known (`cellDbm`, `cellNone`), and the median signal of the satellites in view,
     * 0 with none, null while not known (`gnssCn0`).
     */
    var cellDbm: Int? = null,
    var isCellNoService: Boolean = false,
    var gnssCn0DbHz: Float? = null,
    var networkType: String = "--",
    var isBuffered: Boolean = false,
    /**
     * How long before it was sent the Sensor took this row, for a row it held while the relay was away
     * (ISSUE-DEC27.16-O353), so the Monitor judges it at its own time; `age` on the wire, 0 for any other row.
     */
    var ageMs: Long = 0L,
    /**
     * The relay's copy of the Sensor's last row, sent to a phone as it joins (ISSUE-DEC23.20-O285): last known state,
     * possibly old, not the Sensor's report now; `replay` on the wire, set by the relay only.
     */
    var isRelayReplay: Boolean = false,
    /** Battery temperature, null when not known: any number, also -1 or below zero, is a real reading (SIMP-NOV17.7-S1). */
    var tempCelsius: Float? = null,
    var isThermalThrottled: Boolean = false,
    var cumulativeBytesSent: Long = 0L,
    var status: String = "VALID", // What the reading means (VALID, NO_FIX, JUMP, ...); delivery never depends on it
    /** The Sensor's noise detection is off: no microphone after a restart, denied, silenced, or failed (ISSUE-NOV8.103-O60). */
    var isNoiseDetectionOff: Boolean = false,
    /**
     * Sent at once, never dropped or deduplicated while queued (SIMP-NOV7.19-S1). On the wire it is `crit`, which
     * tells the relay to push the row to the Monitors as well (ISSUE-NOV10.8-O86); the receiver does not read it back.
     */
    var isCritical: Boolean = false,
    /** Satellites used in the fix and in view, -1 when unknown (ISSUE-NOV10.8-O84 part 2). */
    var satsUsed: Int = -1,
    var satsInView: Int = -1,
    /** Mean signal of the satellites used in the fix, null when none is (ISSUE-NOV10.8-O84 part 2). */
    var meanCn0DbHz: Float? = null,
    /** The microphone's newest sound level, null while it is not listening (ISSUE-NOV10.8-O84 part 2). */
    var noiseDbfs: Float? = null,
    /** The light sensor's newest reading in lux, null while light detection is off or the phone has none (SIMP-NOV22.4-S1). */
    var lightLux: Float? = null,
    /** The world-space X acceleration of the newest sensing tick, in g; `vib` on the wire (SIMP-NOV22.11-S1). */
    var vibrationG: Float = 0f,
    /** The Sensor's sitting period is open: someone sits on the seat (ISSUE-NOV29.4-O173); `seated`, live rows only. */
    var isSeated: Boolean = false,
    /**
     * On the first row after a sitting period ended (ISSUE-NOV29.4-O173): how long the person sat, sit to stand-up or
     * last movement, and how long before this row that end was; `sitFor` and `sitAgo`, live rows only.
     */
    var sitForMs: Long? = null,
    var sitAgoMs: Long? = null,
    /** Alerts the Sensor's cool-down held back since the previous row, tamper evidence (ISSUE-NOV25.9-O140); `held`, live rows only. */
    var heldBackAlerts: Int = 0,
    /**
     * The tracker left the home area and is not home again (ISSUE-DEC2.11-O194); `breach`, live rows only, so null on a
     * backfilled row or from a Sensor before Dec2.12: not known.
     */
    var isHomeBreached: Boolean? = null,
    /**
     * The previous row sent, when the rows between it and this one were left out on purpose while the room's Monitors
     * were in the background (SIMP-NOV22.8-S2): a Monitor does not ask for them; `pf`, live rows only.
     */
    var pacedFromSeq: Long? = null,
    /** The Sensor runs only its location to save its battery during a breach (ISSUE-DEC22.7-O264); `chase`, live rows only. */
    var isChaseMode: Boolean = false,
    /** The Monitor's chase command holding on the Sensor (ISSUE-DEC22.7-O264 stage 2); `chaseCmd`, live rows only, left out on AUTO. */
    var chaseCommand: ChaseCommand = ChaseCommand.AUTO,
    /**
     * What the Sensor measured for the alarm this row carries, such as a lift's height (ISSUE-DEC26.3-O332), so the
     * Monitor's alarm tells it in the Monitor's language; `det`, live alarm rows only, null otherwise.
     */
    var alertDetail: UserText? = null,
    /** When each level condition holding began, Sensor time (ISSUE-DEC27.12-O349); `since` and `sinceStart`, live rows only. */
    var levelSince: Map<LevelCondition, LevelSince> = emptyMap()
) {
    /** Copy for holders that outlive a pooled instance, which is zeroed on release; every field is a value. */
    fun snapshot(): LocationUpdate = copy()

    fun reset() {
        deviceId = ""; lat = 0.0; lng = 0.0; accuracy = 0f; speed = -1f; bearing = 0f; altitude = 0.0
        timestamp = 0L; monotonicNanos = 0L; serverArrivalTs = 0L; sequenceId = 0L
        isCharging = false; isPluggedIn = null; batteryLevel = null; networkType = "--"
        cellDbm = null; isCellNoService = false; gnssCn0DbHz = null
        isBuffered = false; ageMs = 0L; isRelayReplay = false; tempCelsius = null
        isThermalThrottled = false; cumulativeBytesSent = 0L; status = "VALID"; isNoiseDetectionOff = false; isCritical = false
        satsUsed = -1; satsInView = -1; meanCn0DbHz = null; noiseDbfs = null; lightLux = null; vibrationG = 0f
        isSeated = false; sitForMs = null; sitAgoMs = null; heldBackAlerts = 0; isHomeBreached = null; pacedFromSeq = null
        isChaseMode = false; chaseCommand = ChaseCommand.AUTO; alertDetail = null; levelSince = emptyMap()
    }
}

@Serializable
data class HandshakeRequest(
    val deviceId: String,
    val nonce: String,
    val signature: String,
    val protocolVersion: Int = 1,
    val minMonitorVersion: Int = 1,
    val lastReceivedSequenceId: Long = 0L,
    val isOwner: Boolean = false
)

@Serializable
data class Acknowledgement(
    val upToSequenceId: Long,
    val nonce: String? = null
)

/**
 * BackfillRequest: Sent by Monitor to request missing data (R-ID 768).
 */
@Serializable
data class BackfillRequest(
    val deviceId: String,
    val startSequenceId: Long,
    val endSequenceId: Long,
    val requestId: String
)

/**
 * BackfillResponse: Sent by Sensor in response to BackfillRequest.
 */
@Serializable
data class BackfillResponse(
    val requestId: String,
    val updates: List<LocationUpdate>,
    val isComplete: Boolean
)

/** Telemetry status and violation type the Sensor sends when the tracker leaves all Home Points (ISSUE-NOV8.13-O51). */
const val GEOFENCE_BREACH_STATUS = "GEOFENCE_BREACH"

/** Telemetry status and violation type the Sensor sends when its microphone hears a sudden loud noise (ISSUE-NOV5.2-O11 Group 4). */
const val ACOUSTIC_ALERT_STATUS = "ACOUSTIC_ALERT"

/** Telemetry status and violation type the Sensor sends when the resting tracker is tilted (ISSUE-NOV5.2-O11 Group 5). */
const val TILT_ALERT_STATUS = "TILT_ALERT"

/** Telemetry status and violation type the Sensor sends when the resting tracker is lifted (ISSUE-NOV5.2-O11 Group 5). */
const val LIFT_ALERT_STATUS = "LIFT_ALERT"

/** Telemetry status and violation type the Sensor sends when someone sits on the seat the tracker rests on (ISSUE-NOV25.22-O150). */
const val SIT_ALERT_STATUS = "SIT_ALERT"

/** Telemetry status and violation type the Sensor sends when the resting tracker is knocked or shaken (ISSUE-NOV5.2-O11 Group 7). */
const val VIBRATION_ALERT_STATUS = "VIBRATION_ALERT"

/** Telemetry status and violation type the Sensor sends when the light at it rises suddenly (ISSUE-NOV22.4-O130). */
const val LIGHT_ALERT_STATUS = "LIGHT_ALERT"

/** Telemetry status and violation type the Sensor sends when it judges its signals jammed (ISSUE-DEC1.2-O184). */
const val JAMMING_ALERT_STATUS = "JAMMING_ALERT"

/** A user-defined Home Point; the tracker is home while it is within the geofence radius of any one of them. */
@Serializable
data class HomePoint(val lat: Double, val lng: Double)

/**
 * The geofence the Monitor user defines and the Sensor enforces (ISSUE-NOV8.13-O51).
 * The Monitor edits it and sends it; the Sensor stores it and checks every fix, so the Monitor does no per-fix work.
 * [revision] is the Monitor's edit time: a peer keeps only the newest revision, so a late copy never overwrites a newer one.
 */
@Serializable
data class GeofenceConfig(
    val points: List<HomePoint> = emptyList(),
    val radiusMeters: Double = DEFAULT_RADIUS_METERS,
    val revision: Long = 0L
) {
    val isActive: Boolean get() = points.isNotEmpty()

    fun withPoint(point: HomePoint): GeofenceConfig = copy(points = points + point)

    fun withoutPoint(index: Int): GeofenceConfig =
        if (index in points.indices) copy(points = points.filterIndexed { i, _ -> i != index }) else this

    /** Any radius from 0 m up, no upper limit (ISSUE-DEC2.9-O193); a negative one is 0, a non-number changes nothing. */
    fun withRadius(meters: Double): GeofenceConfig =
        if (meters.isNaN()) this else copy(radiusMeters = meters.coerceAtLeast(MIN_RADIUS_METERS))

    fun cleared(): GeofenceConfig = copy(points = emptyList())

    /** This config with a revision above [previous], at least [nowMs], so it wins even if the clock went back. */
    fun revisedAfter(previous: GeofenceConfig, nowMs: Long): GeofenceConfig =
        copy(revision = maxOf(nowMs, previous.revision + 1))

    /**
     * True when this set replaces [other]. All the phones of a Sensor share one set, and the newest edit wins on each of
     * them: the Sensor, and every Monitor, which also takes a newer set from the Sensor or another Monitor (ISSUE-NOV22.7-O134).
     */
    fun supersedes(other: GeofenceConfig): Boolean = revision > other.revision

    companion object {
        const val DEFAULT_RADIUS_METERS = 100.0
        const val MIN_RADIUS_METERS = 0.0
    }
}

/**
 * One alarm's style (ISSUE-DEC23.9-O278): whether its siren sounds and the phone vibrates; both off: a silent alarm.
 * The defaults change nothing against the shared settings.
 */
@Serializable
data class AlarmStyle(val sound: Boolean = true, val vibrate: Boolean = true) {
    /** The style that sounds and vibrates whenever either does: several alarms pending at once. */
    fun strongest(other: AlarmStyle) = AlarmStyle(sound || other.sound, vibrate || other.vibrate)
}

/**
 * The alarms the Alerts & Sensors page lists, each with its own switch and [AlarmStyle] (ISSUE-DEC23.9-O278);
 * [settingKey] names it in the Events.
 */
enum class AlertKind(val settingKey: UserTextKey) {
    LOCAL_INTERNET(UserTextKey.SETTING_LOCAL_INTERNET),
    RELAY_CONNECTION(UserTextKey.SETTING_RELAY_CONNECTION),
    PEER_CONNECTION(UserTextKey.SETTING_SERVER_CONNECTION),
    SIGNAL_LOSS(UserTextKey.SETTING_SIGNAL_LOSS),
    JAMMER(UserTextKey.SETTING_JAMMER_DETECTION),
    GEOFENCE(UserTextKey.SETTING_DISTANCE),
    POWER(UserTextKey.SETTING_POWER),
    LOW_BATTERY(UserTextKey.SETTING_LOW_BATTERY),
    HIGH_TEMPERATURE(UserTextKey.SETTING_HIGH_TEMPERATURE),
    TAMPER_SUSPICION(UserTextKey.SETTING_TAMPER_SUSPICION),
    SIT(UserTextKey.SETTING_SIT_ALERT),
    VIBRATION(UserTextKey.SETTING_TAMPER_ALERT),
    TILT(UserTextKey.SETTING_TILT_ALERT),
    NOISE(UserTextKey.SETTING_ACOUSTIC_ALERT),
    LIGHT(UserTextKey.SETTING_LIGHT_ALERT),
    LIFT(UserTextKey.SETTING_LIFT_ALERT)
}

/**
 * Master Alarming & Alert Setup Configuration (R747 Locality Authority & R872 Stealth)
 */
@Serializable
data class AlertSettings(
    val localInternet: Boolean = true,
    val serverConnection: Boolean = true,
    val relayConnection: Boolean = true,
    val jammerDetection: Boolean = true,
    val signalLoss: Boolean = true,
    val gpsStalling: Boolean = true,
    val distance: Boolean = true,
    val power: Boolean = true,
    val lowBattery: Boolean = true,
    val batteryHealth: Boolean = true,
    val longTimeGap: Boolean = true,
    val highTemperature: Boolean = true,
    val overrideSilence: Boolean = true,
    val useMaxVolume: Boolean = true,
    val vibrationEnabled: Boolean = true,
    val alarmVolume: Float = 0.8f,
    val useCustomVolume: Boolean = false,
    val tiltAlert: Boolean = true,
    val acousticAlert: Boolean = true,
    val liftAlert: Boolean = true,
    val tamperAlert: Boolean = true,
    /** The Siren box unchecked: no siren for any alarm (ISSUE-DEC4.0-O200); the stored name stays. */
    val globalMute: Boolean = false,
    /** The Red alert screen box (ISSUE-DEC6.1-O204): alarms pop up full-screen; absent from older files: on. */
    val alertScreen: Boolean = true,
    val systemStorageLow: Boolean = true,
    val vibrationSensitivity: Float = DEFAULT_VIBRATION_SENSITIVITY,
    val tiltSensitivity: Float = DEFAULT_TILT_SENSITIVITY,
    val noiseSensitivity: Float = DEFAULT_NOISE_SENSITIVITY,
    /** The Sensor's light detection and its limit (ISSUE-NOV22.4-O130); absent from files before Nov22.4: on, the default limit. */
    val lightAlert: Boolean = true,
    val lightSensitivity: Float = DEFAULT_LIGHT_SENSITIVITY,
    /** The Sensor's sit detection (ISSUE-NOV25.22-O150); absent from files before Nov25.23: on. */
    val sitAlert: Boolean = true,
    /** Where the Sensor phone may be hidden, and the one in use (ISSUE-NOV26.0-O163); absent before Nov26.4: one chair. */
    val seatPlacements: List<SeatPlacement> = listOf(DEFAULT_SEAT_PLACEMENT),
    val activePlacementId: Long = DEFAULT_SEAT_PLACEMENT.id,
    /** The revision of the Sensor's part ([sensorBehaviour]), stamped by the Monitor's store on each change (ISSUE-NOV10.8-O83). */
    val sensorRevision: Long = 0L,
    val sirenType: String = "Siren",
    /** Each alarm's siren and vibration, on top of the shared settings above (ISSUE-DEC23.9-O278); absent: both on. */
    val alarmStyles: Map<AlertKind, AlarmStyle> = emptyMap(),
    /**
     * ISSUE-NOV25.9-O140: the Sensor always measures, and a switch above off inhibits its alarm (ISSUE-DEC6.1-O205); the microphone
     * is opened only with [useMicrophone] (privacy). [tamperSuspicion] and [tamperSensitivity] are the combined alarm.
     */
    val useMicrophone: Boolean = true,
    val tamperSuspicion: Boolean = true,
    val tamperSensitivity: Float = DEFAULT_TAMPER_SENSITIVITY,
    /** The relay traffic meter's plan, kept by the Sensor (ISSUE-NOV27.1-O166); absent from older files: the defaults. */
    val trafficPlan: TrafficPlan = TrafficPlan()
) {
    /** What the Sensor must do, from the Monitor's switches and sliders (ISSUE-NOV10.8-O83). */
    fun sensorBehaviour(): SensorBehaviour = SensorBehaviour(
        tiltAlert = tiltAlert,
        vibrationAlert = tamperAlert,
        noiseAlert = acousticAlert,
        liftAlert = liftAlert,
        tiltSensitivity = tiltSensitivity,
        vibrationSensitivity = vibrationSensitivity,
        noiseSensitivity = noiseSensitivity,
        lightAlert = lightAlert,
        lightSensitivity = lightSensitivity,
        sitAlert = sitAlert,
        useMicrophone = useMicrophone,
        placement = activePlacement(),
        revision = sensorRevision,
        trafficPlan = trafficPlan
    )

    /** The [kind]'s switch is on (ISSUE-DEC23.9-O278). */
    fun isOn(kind: AlertKind): Boolean = when (kind) {
        AlertKind.LOCAL_INTERNET -> localInternet
        AlertKind.RELAY_CONNECTION -> relayConnection
        AlertKind.PEER_CONNECTION -> serverConnection
        AlertKind.SIGNAL_LOSS -> signalLoss
        AlertKind.JAMMER -> jammerDetection
        AlertKind.GEOFENCE -> distance
        AlertKind.POWER -> power
        AlertKind.LOW_BATTERY -> lowBattery
        AlertKind.HIGH_TEMPERATURE -> highTemperature
        AlertKind.TAMPER_SUSPICION -> tamperSuspicion
        AlertKind.SIT -> sitAlert
        AlertKind.VIBRATION -> tamperAlert
        AlertKind.TILT -> tiltAlert
        AlertKind.NOISE -> acousticAlert
        AlertKind.LIGHT -> lightAlert
        AlertKind.LIFT -> liftAlert
    }

    fun styleOf(kind: AlertKind): AlarmStyle = alarmStyles[kind] ?: AlarmStyle()

    fun withStyle(kind: AlertKind, style: AlarmStyle): AlertSettings = copy(alarmStyles = alarmStyles + (kind to style))

    /**
     * These settings with [behaviour] as their Sensor part, under its revision (ISSUE-DEC23.20-O287): the one shared
     * detection set, taken from the Sensor or another Monitor. The siren, the styles and the volume stay this Monitor's.
     */
    fun adopting(behaviour: SensorBehaviour): AlertSettings {
        val shared = behaviour.placement
        val placements = if (seatPlacements.any { it.id == shared.id }) seatPlacements.map { if (it.id == shared.id) shared else it }
        else seatPlacements + shared
        return copy(
            tiltAlert = behaviour.tiltAlert,
            tamperAlert = behaviour.vibrationAlert,
            acousticAlert = behaviour.noiseAlert,
            liftAlert = behaviour.liftAlert,
            tiltSensitivity = behaviour.tiltSensitivity,
            vibrationSensitivity = behaviour.vibrationSensitivity,
            noiseSensitivity = behaviour.noiseSensitivity,
            lightAlert = behaviour.lightAlert,
            lightSensitivity = behaviour.lightSensitivity,
            sitAlert = behaviour.sitAlert,
            useMicrophone = behaviour.useMicrophone,
            seatPlacements = placements,
            activePlacementId = shared.id,
            trafficPlan = behaviour.trafficPlan,
            sensorRevision = behaviour.revision
        )
    }

    /** These settings with a new [sensorRevision] when their Sensor part differs from [previous]'s, else with [previous]'s. */
    fun revisedAfter(previous: AlertSettings, nowMs: Long): AlertSettings {
        val changed = sensorBehaviour().copy(revision = 0L) != previous.sensorBehaviour().copy(revision = 0L)
        return copy(sensorRevision = if (changed) maxOf(nowMs, previous.sensorRevision + 1) else previous.sensorRevision)
    }
}

/**
 * The Sensor's detection settings, set on the Monitor and sent by relay like the geofence (ISSUE-NOV10.8-O83): the
 * sliders set the limits. Every kind is always detected (ISSUE-NOV25.9-O140); a switched-off kind is inhibited on the
 * Monitor (ISSUE-DEC6.1-O205), and the Sensor logs it so. The microphone is opened only with [useMicrophone]. [revision] is the Monitor's
 * edit time: the Sensor keeps only the newest.
 */
@Serializable
data class SensorBehaviour(
    val tiltAlert: Boolean = true,
    val vibrationAlert: Boolean = true,
    val noiseAlert: Boolean = true,
    val liftAlert: Boolean = true,
    val tiltSensitivity: Float = DEFAULT_TILT_SENSITIVITY,
    val vibrationSensitivity: Float = DEFAULT_VIBRATION_SENSITIVITY,
    val noiseSensitivity: Float = DEFAULT_NOISE_SENSITIVITY,
    val lightAlert: Boolean = true,
    val lightSensitivity: Float = DEFAULT_LIGHT_SENSITIVITY,
    /** Sit came with ISSUE-NOV25.22-O150; a Monitor before Nov25.23 sends none: on. */
    val sitAlert: Boolean = true,
    /** The active seat placement (ISSUE-NOV26.0-O163); a Monitor before Nov26.4 sends none: the default chair. */
    val placement: SeatPlacement = DEFAULT_SEAT_PLACEMENT,
    val revision: Long = 0L,
    /** A Monitor before Nov29.32 sends none: the microphone is used (ISSUE-NOV25.9-O140). */
    val useMicrophone: Boolean = true,
    /** A Monitor before O166 sends none: the defaults (ISSUE-NOV27.1-O166). */
    val trafficPlan: TrafficPlan = TrafficPlan()
) {
    /** Only a newer revision replaces a set; the same revision never, so no reply loop (ISSUE-DEC23.20-O287). */
    fun supersedes(other: SensorBehaviour): Boolean = revision > other.revision

    /** False for an alert [status] whose kind is switched off: it is detected and sent, but inhibited on the Monitor. */
    fun allows(status: String): Boolean = when (status) {
        TILT_ALERT_STATUS -> tiltAlert
        VIBRATION_ALERT_STATUS -> vibrationAlert
        ACOUSTIC_ALERT_STATUS -> noiseAlert
        LIFT_ALERT_STATUS -> liftAlert
        LIGHT_ALERT_STATUS -> lightAlert
        SIT_ALERT_STATUS -> sitAlert
        else -> true
    }
}

