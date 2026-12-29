package com.jd.core.shared

import com.jd.core.shared.UserTextKey.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The lines of the Info screens (ISSUE-NOV10.8-O84 part 2), built here so the screens only draw them and the wording
 * and warning colors are unit-tested. A [InfoTone.WARN] or [InfoTone.BAD] line needs attention.
 */
enum class InfoTone { NORMAL, GOOD, WARN, BAD }

/**
 * One label and value, by key, so the screen shows them in its language (ISSUE-NOV25.22-O152); [label] and [value] are
 * their English. [opensSatellites] makes the line open the satellite list.
 */
data class InfoLine(val labelText: UserText, val valueText: UserText, val tone: InfoTone = InfoTone.NORMAL, val opensSatellites: Boolean = false) {
    constructor(label: UserTextKey, value: UserText, tone: InfoTone = InfoTone.NORMAL, opensSatellites: Boolean = false) :
        this(UserText(label), value, tone, opensSatellites)

    val label: String get() = labelText.message()
    val value: String get() = valueText.message()
}

/**
 * A titled group of lines; [isStale] draws it gray, as its values are old. [title] is the English of [titleText].
 * [owner]: the phone the lines describe, whose colour the title takes (ISSUE-DEC24.2-O291).
 */
data class InfoSection(
    val titleText: UserText,
    val lines: List<InfoLine>,
    val isStale: Boolean = false,
    val owner: EventSource = EventSource.SENSOR
) {
    val title: String get() = titleText.message()
}

/**
 * What an Info screen shows: its sections, the satellites its satellite line opens, and a note above them.
 * [isSatelliteListPending] is true while satellites are in view but their list has not come yet: a Monitor asks for it
 * only while its satellite list is open (ISSUE-NOV15.5-O99 part 1).
 */
data class InfoScreenState(
    val sections: List<InfoSection> = emptyList(),
    val satellites: List<SatelliteReading> = emptyList(),
    val isSatelliteListPending: Boolean = false,
    val noteText: UserText? = null
) {
    val note: String? get() = noteText?.message()
}

/**
 * The Sensor's sections, with ages measured against its own [SensorInfo.capturedAtMs]; on the Monitor
 * ([isOnMonitor]) each title names the Sensor, as it also shows its own phone.
 */
fun sensorInfoSections(info: SensorInfo, isStale: Boolean = false, isOnMonitor: Boolean = false): List<InfoSection> {
    val now = info.capturedAtMs
    fun section(title: UserTextKey, lines: List<InfoLine>) =
        InfoSection(if (isOnMonitor) userText(INFO_SENSOR_SECTION, title) else UserText(title), lines, isStale)
    return listOf(
        section(INFO_SERVICE, serviceLines(info, now)),
        section(INFO_CONNECTION, connectionLines(info, now)),
        section(INFO_POSITION, positionLines(info, now)),
        section(INFO_SENSORS, sensorLines(info)),
        section(INFO_PHONE, phoneLines(info.phone) + listOf(InfoLine(INFO_VERSION, plainText(info.version)), InfoLine(INFO_SENSOR_ID, plainText(info.sensorId))))
    )
}

private fun serviceLines(info: SensorInfo, now: Long) = listOf(
    if (info.serviceStartedAtMs > 0L) InfoLine(INFO_RUNNING_FOR, plainText(durationText(now - info.serviceStartedAtMs)), InfoTone.GOOD)
    else InfoLine(INFO_SERVICE_LABEL, UserText(INFO_STOPPED), InfoTone.BAD),
    InfoLine(INFO_MOTION, info.motion, if (info.isMotionArmed) InfoTone.GOOD else InfoTone.WARN),
    InfoLine(INFO_MICROPHONE, info.microphone, if (info.isMicrophoneFaulty) InfoTone.WARN else InfoTone.NORMAL),
    InfoLine(INFO_DETECTION_SETTINGS, settingsSavedText(info.behaviourRevision, now))
)

/**
 * A detection settings revision as its save time (ISSUE-DEC22.7-O263): a revision is the Monitor's clock at the save,
 * 0 the defaults never saved.
 */
fun settingsSavedText(revision: Long, now: Long = System.currentTimeMillis()): UserText =
    if (revision <= 0L) UserText(INFO_SETTINGS_DEFAULTS) else userText(INFO_SETTINGS_SAVED, clockText(revision, now))

private fun connectionLines(info: SensorInfo, now: Long) = linkLines(info.link, now) + listOf(
    InfoLine(INFO_MONITOR_ONLINE, yesNo(info.isMonitorOnline), if (info.isMonitorOnline) InfoTone.GOOD else InfoTone.WARN),
    InfoLine(INFO_LAST_MONITOR_ID, plainText(info.lastMonitorId ?: NO_VALUE)), // ISSUE-NOV22.7-O135
    InfoLine(INFO_ROWS_OFFLINE, plainText(info.queuedRows), if (info.queuedRows > 0) InfoTone.WARN else InfoTone.NORMAL)
) + relayTrafficLines(info.relayTraffic)

/** The relay traffic this month and its heaviest message kinds (ISSUE-NOV27.1-O166); none before the relay's first report. */
fun relayTrafficLines(month: RelayTrafficMonth?): List<InfoLine> {
    if (month == null) return emptyList()
    val plan = TrafficPlan()
    val tone = when {
        month.percent >= plan.alarmPercent -> InfoTone.BAD
        month.percent >= plan.warnPercent -> InfoTone.WARN
        else -> InfoTone.NORMAL
    }
    return listOfNotNull(
        InfoLine(INFO_RELAY_TRAFFIC, userText(INFO_TRAFFIC_OF, formatTrafficBytes(month.bytes), formatTrafficBytes(month.limitBytes), month.percent), tone),
        month.heaviestKinds().takeIf { it.isNotEmpty() }?.let { kinds ->
            // The kinds are wire names.
            InfoLine(INFO_HEAVIEST_KINDS, plainText(kinds.joinToString(", ") { (kind, bytes) -> "$kind ${formatTrafficBytes(bytes)}" }))
        }
    )
}

/** Clock time of [ms] in the phone's time zone, as `HH:mm` (with the date when not today). */
fun clockText(ms: Long, now: Long = System.currentTimeMillis()): String {
    val day = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val sameDay = day.format(Date(ms)) == day.format(Date(now))
    return SimpleDateFormat(if (sameDay) "HH:mm" else "yyyy-MM-dd HH:mm", Locale.US).format(Date(ms))
}

/** The relay link lines of both apps. */
fun linkLines(link: LinkStats, now: Long): List<InfoLine> = listOfNotNull(
    InfoLine(INFO_RELAY, UserText(if (link.isConnected) INFO_CONNECTED else INFO_DISCONNECTED), if (link.isConnected) InfoTone.GOOD else InfoTone.BAD),
    link.changedAtMs.takeIf { it > 0L }?.let {
        InfoLine(if (link.isConnected) INFO_CONNECTED_FOR else INFO_DISCONNECTED_FOR, plainText(durationText(now - it)))
    },
    InfoLine(
        INFO_DROPOUTS,
        if (link.drops == 0) UserText(INFO_NONE) else userText(INFO_DROPS, link.drops, durationText(link.longestDropMs), durationText(link.totalDropMs)),
        if (link.drops == 0) InfoTone.NORMAL else InfoTone.WARN
    ),
    // The counts start with the app process (ISSUE-NOV15.5-O99 part 3).
    link.countingSinceMs.takeIf { it > 0L }?.let { InfoLine(INFO_COUNTING_SINCE, plainText(clockText(it, now))) },
    InfoLine(INFO_LATENCY, plainText(link.latencyMs?.let { "$it ms" } ?: NO_VALUE), if ((link.latencyMs ?: 0L) > SLOW_LATENCY_MS) InfoTone.WARN else InfoTone.NORMAL)
)

private fun positionLines(info: SensorInfo, now: Long): List<InfoLine> {
    val gnss = info.satelliteSummary()
    val satelliteLines = listOf(
        InfoLine(INFO_SATELLITES, userText(INFO_SATELLITES_USED, gnss.used, gnss.inView), if (gnss.used < MIN_GOOD_SATELLITES) InfoTone.WARN else InfoTone.NORMAL, opensSatellites = true),
        InfoLine(INFO_SIGNAL, plainText(signalText(gnss.meanCn0DbHz)), signalTone(gnss.meanCn0DbHz))
    )
    if (info.fixTimeMs <= 0L) return listOf(InfoLine(INFO_FIX, UserText(INFO_NONE), InfoTone.BAD)) + satelliteLines
    val ageMs = now - info.fixTimeMs
    return listOf(
        InfoLine(INFO_POSITION_LABEL, plainText(coordinatesText(info.lat, info.lng))),
        InfoLine(INFO_ACCURACY, plainText(accuracyText(info.accuracyM)), accuracyTone(info.accuracyM)),
        InfoLine(INFO_SPEED, plainText(info.speedMps?.let { "%.1f km/h".format(Locale.US, it * MPS_TO_KMH) } ?: NO_VALUE)),
        InfoLine(INFO_FIX_AGE, plainText(durationText(ageMs)), if (ageMs > OLD_FIX_MS) InfoTone.WARN else InfoTone.NORMAL),
        homeLine(info.homeDistanceM, info.homeRadiusM)
    ) + satelliteLines
}

private fun homeLine(distanceM: Double?, radiusM: Double?): InfoLine = when {
    radiusM == null -> InfoLine(INFO_HOME, UserText(INFO_NO_HOME_POINTS))
    distanceM == null -> InfoLine(INFO_HOME, plainText(NO_VALUE))
    else -> {
        val isHome = distanceM <= radiusM
        InfoLine(
            INFO_HOME,
            userText(if (isHome) INFO_HOME_INSIDE else INFO_HOME_OUTSIDE, distanceText(distanceM), radiusM.roundToInt()),
            if (isHome) InfoTone.GOOD else InfoTone.WARN
        )
    }
}

private fun sensorLines(info: SensorInfo) = listOf(
    InfoLine(
        INFO_VIBRATION,
        info.vibrationG?.let { now ->
            userText(INFO_VIBRATION_VALUE, gText(now), info.vibrationPeakG?.let(::gText) ?: NO_VALUE, info.vibrationLimitG?.let(::gText) ?: NO_VALUE)
        } ?: UserText(INFO_NO_ACCELEROMETER)
    ),
    InfoLine(
        INFO_TILT,
        info.tiltDeg?.let { userText(INFO_TILT_VALUE, it.roundToInt(), info.tiltLimitDeg?.roundToInt() ?: NO_VALUE) } ?: UserText(INFO_NOT_ARMED)
    ),
    InfoLine(INFO_AIR_PRESSURE, info.pressureHpa?.let { plainText("%.1f hPa".format(Locale.US, it)) } ?: UserText(INFO_NO_BAROMETER)),
    InfoLine(
        INFO_NOISE,
        info.noiseDbfs?.let { userText(INFO_NOISE_VALUE, it.roundToInt(), info.noiseFloorDbfs?.roundToInt() ?: NO_VALUE) } ?: UserText(INFO_NOT_LISTENING)
    ),
    InfoLine(
        INFO_LIGHT,
        when {
            info.lux != null -> userText(INFO_LIGHT_VALUE, info.lux.roundToInt(), info.lightFloorLux?.roundToInt() ?: NO_VALUE)
            info.isLightSensorMissing -> UserText(INFO_NO_LIGHT_SENSOR)
            else -> UserText(INFO_NOT_MEASURING)
        }
    )
)

/** The phone lines of both apps. */
fun phoneLines(phone: PhoneState): List<InfoLine> = listOf(
    batteryLine(phone.batteryPercent, phone.isCharging),
    temperatureLine(phone.temperatureC),
    networkLine(phone.network),
    InfoLine(INFO_POWER_SAVING, UserText(if (phone.isPowerSave) INFO_ON else INFO_OFF), if (phone.isPowerSave) InfoTone.WARN else InfoTone.NORMAL),
    InfoLine(INFO_STANDBY_BUCKET, standbyBucketName(phone.standbyBucket), if ((phone.standbyBucket ?: 0) >= RARE_BUCKET) InfoTone.WARN else InfoTone.NORMAL),
    InfoLine(
        INFO_BATTERY_OPTIMIZATION,
        UserText(if (phone.isBatteryExempt) INFO_NOT_OPTIMIZED else INFO_OPTIMIZED),
        if (phone.isBatteryExempt) InfoTone.GOOD else InfoTone.WARN
    ),
    InfoLine(
        INFO_FREE_STORAGE,
        plainText(phone.freeStorageMb?.let { if (it >= 1024) "%.1f GB".format(Locale.US, it / 1024.0) else "$it MB" } ?: NO_VALUE),
        if ((phone.freeStorageMb ?: Long.MAX_VALUE) < LOW_STORAGE_MB) InfoTone.WARN else InfoTone.NORMAL
    )
)

private fun batteryLine(percent: Int?, isCharging: Boolean) = InfoLine(
    INFO_BATTERY,
    when {
        percent == null -> plainText(NO_VALUE)
        isCharging -> userText(INFO_BATTERY_CHARGING, percent)
        else -> plainText("$percent %")
    },
    when {
        percent == null -> InfoTone.NORMAL
        percent < CRITICAL_BATTERY_PERCENT -> InfoTone.BAD
        percent < LOW_BATTERY_PERCENT && !isCharging -> InfoTone.WARN
        else -> InfoTone.NORMAL
    }
)

private fun temperatureLine(celsius: Float?) = InfoLine(
    INFO_TEMPERATURE,
    plainText(celsius?.let { "%.1f °C".format(Locale.US, it) } ?: NO_VALUE),
    if ((celsius ?: 0f) >= HOT_CELSIUS) InfoTone.WARN else InfoTone.NORMAL
)

/** The network line; the names `readPhoneState` gives are shown in the screen's language. */
private fun networkLine(network: String) = InfoLine(
    INFO_NETWORK,
    when (network) {
        NO_NETWORK -> UserText(INFO_NONE)
        "Wi-Fi" -> UserText(NETWORK_WIFI)
        "Mobile" -> UserText(NETWORK_MOBILE)
        "Ethernet" -> UserText(NETWORK_ETHERNET)
        "Other" -> UserText(NETWORK_OTHER)
        else -> plainText(network)
    },
    if (network == NO_NETWORK) InfoTone.BAD else InfoTone.NORMAL
)

/**
 * The Monitor's short section about its own phone (user decision 2026-11-15): the relay link, its own GPS, the
 * distance to the Sensor, battery and temperature. [fixAccuracyM] and [fixAgeMs] are null without a fix.
 */
fun monitorPhoneSection(
    link: LinkStats,
    fixAccuracyM: Float?,
    fixAgeMs: Long?,
    distanceToSensorM: Double?,
    phone: PhoneState,
    monitorId: String,
    version: String,
    nowMs: Long
) = InfoSection(
    UserText(INFO_THIS_PHONE),
    linkLines(link, nowMs) + listOf(
        if (fixAccuracyM == null || fixAgeMs == null) InfoLine(INFO_GPS, UserText(INFO_NO_FIX), InfoTone.WARN)
        else InfoLine(INFO_GPS, userText(INFO_GPS_VALUE, accuracyText(fixAccuracyM), durationText(fixAgeMs)), accuracyTone(fixAccuracyM)),
        InfoLine(INFO_DISTANCE_TO_SENSOR, plainText(distanceToSensorM?.let(::distanceText) ?: NO_VALUE)),
        batteryLine(phone.batteryPercent, phone.isCharging),
        temperatureLine(phone.temperatureC),
        networkLine(phone.network),
        InfoLine(INFO_VERSION, plainText(version)),
        InfoLine(INFO_MONITOR_ID, plainText(monitorId))
    ),
    owner = EventSource.MONITOR
)

/**
 * The Monitor's section from the Sensor's newest row, shown while no Info has come (the Sensor answers only while it is
 * online). Its age uses the Monitor's clock against the Sensor's row time.
 */
fun newestRowSection(row: LocationUpdate, nowMs: Long, isStale: Boolean): InfoSection {
    val hasFix = row.hasPosition()
    return InfoSection(
        UserText(INFO_NEWEST_ROW),
        listOfNotNull(
            InfoLine(INFO_SENT, userText(INFO_AGO, durationText(nowMs - row.timestamp)), if (isStale) InfoTone.WARN else InfoTone.NORMAL),
            InfoLine(INFO_STATUS, plainText(row.status.code)), // A wire code.
            if (hasFix) InfoLine(INFO_POSITION_LABEL, plainText(coordinatesText(row.lat, row.lng))) else InfoLine(INFO_FIX, UserText(INFO_NONE), InfoTone.BAD),
            if (hasFix) InfoLine(INFO_ACCURACY, plainText(accuracyText(row.accuracy)), accuracyTone(row.accuracy)) else null,
            row.satsUsed.takeIf { it >= 0 }?.let { InfoLine(INFO_SATELLITES, userText(INFO_SATELLITES_USED, it, row.satsInView)) },
            InfoLine(INFO_SIGNAL, plainText(signalText(row.meanCn0DbHz)), signalTone(row.meanCn0DbHz)),
            InfoLine(INFO_NOISE, plainText(row.noiseDbfs?.let { "${it.roundToInt()} dBFS" } ?: NO_VALUE)),
            InfoLine(INFO_LIGHT, plainText(row.lightLux?.let { "${it.roundToInt()} lx" } ?: NO_VALUE)), // SIMP-NOV22.4-S1
            batteryLine(row.batteryLevel, row.isCharging),
            temperatureLine(row.tempCelsius) // Null when not known (SIMP-NOV17.7-S1).
        ),
        isStale
    )
}

/** For example `45 s`, `12 min 5 s`, `3 h 07 min`, `2 d 4 h`; a negative length (clock change) counts as 0. */
fun durationText(ms: Long): String {
    val s = ms.coerceAtLeast(0L) / 1000L
    return when {
        s < 60 -> "$s s"
        s < 3600 -> "${s / 60} min ${s % 60} s"
        s < 86_400 -> "${s / 3600} h %02d min".format(Locale.US, (s % 3600) / 60)
        else -> "${s / 86_400} d ${(s % 86_400) / 3600} h"
    }
}

fun distanceText(meters: Double): String =
    if (meters >= 1000) "%.2f km".format(Locale.US, meters / 1000) else "${meters.roundToInt()} m"

fun standbyBucketName(bucket: Int?): UserText = when (bucket) {
    null -> plainText(NO_VALUE)
    5 -> UserText(BUCKET_EXEMPTED)
    10 -> UserText(BUCKET_ACTIVE)
    20 -> UserText(BUCKET_WORKING_SET)
    30 -> UserText(BUCKET_FREQUENT)
    40 -> UserText(BUCKET_RARE)
    45 -> UserText(BUCKET_RESTRICTED)
    else -> userText(BUCKET_OTHER, bucket)
}

private fun yesNo(yes: Boolean) = UserText(if (yes) INFO_YES else INFO_NO)
private fun coordinatesText(lat: Double, lng: Double) = "%.6f, %.6f".format(Locale.US, lat, lng)
private fun accuracyText(meters: Float) = "± ${meters.roundToInt()} m"
private fun accuracyTone(meters: Float) = if (meters > POOR_ACCURACY_M) InfoTone.WARN else InfoTone.NORMAL
private fun signalText(cn0: Float?) = cn0?.let { "%.1f dB-Hz".format(Locale.US, it) } ?: NO_VALUE
private fun signalTone(cn0: Float?) = if (cn0 != null && cn0 < WEAK_SIGNAL_DBHZ) InfoTone.WARN else InfoTone.NORMAL
private fun gText(g: Float) = "%.2f g".format(Locale.US, g)

private const val NO_VALUE = "--"
/** The network name `readPhoneState` gives when there is none. */
const val NO_NETWORK = "None"
private const val MPS_TO_KMH = 3.6f
private const val SLOW_LATENCY_MS = 1_000L
private const val MIN_GOOD_SATELLITES = 4
private const val OLD_FIX_MS = 35_000L
private const val POOR_ACCURACY_M = 50f
private const val WEAK_SIGNAL_DBHZ = 25f
private const val RARE_BUCKET = 40
private const val LOW_STORAGE_MB = 500L
private const val LOW_BATTERY_PERCENT = 20
private const val CRITICAL_BATTERY_PERCENT = 10
private const val HOT_CELSIUS = 45f
