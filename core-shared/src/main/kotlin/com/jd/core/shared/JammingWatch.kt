package com.jd.core.shared

/**
 * Jamming detection (ISSUE-DEC1.2-O184): a jammer silences the satellites and the cellular network at once, while the
 * phone lies still. A tunnel, garage or lift comes with motion first, and indoors the signals fade slowly, so the
 * signature is both signals falling within [JAMMING_DROP_WITHIN_MS] against their level just before, the phone still
 * and the air pressure steady throughout.
 */

/** The level before the drop is the median of the samples this old down to [JAMMING_DROP_WITHIN_MS]. */
const val JAMMING_BEFORE_FROM_MS = 60_000L
const val JAMMING_DROP_WITHIN_MS = 20_000L
const val JAMMING_GNSS_DROP_DB = 10f
const val JAMMING_CELL_DROP_DB = 20
/** A lift or stairs change the pressure by more than this within the minute. */
const val JAMMING_STEADY_PRESSURE_HPA = 0.3f
/** After an alert, a signal back within this much of its level before counts as recovered and re-arms the watch. */
const val JAMMING_GNSS_RECOVERED_DB = 5f
const val JAMMING_CELL_RECOVERED_DB = 10

/**
 * One moment's radio picture. [gnssCn0DbHz] is the median signal of the satellites in view, 0 with none, null while
 * not known; [cellDbm] the cellular level, null with no service ([isCellNoService]) or while not known.
 */
data class RadioSample(
    val atMs: Long,
    val gnssCn0DbHz: Float?,
    val cellDbm: Int?,
    val isCellNoService: Boolean = false,
    val isStill: Boolean = true,
    val pressureHpa: Float? = null
)

/** Both signals' fall: the level before and now; [cellNowDbm] is null with no service. */
data class RadioDrop(val gnssBeforeDbHz: Float, val gnssNowDbHz: Float, val cellBeforeDbm: Int, val cellNowDbm: Int?) {
    val text: String
        get() = "satellites ${gnssBeforeDbHz.toInt()} -> ${gnssNowDbHz.toInt()} dB-Hz, cellular $cellBeforeDbm -> " +
            (cellNowDbm?.let { "$it dBm" } ?: "no service")
}

object JammingJudge {

    /** Both signals fell within [JAMMING_DROP_WITHIN_MS]; [samples] oldest first, the last one is now. */
    fun bothFell(samples: List<RadioSample>): RadioDrop? {
        val now = samples.lastOrNull() ?: return null
        val before = samples.filter { now.atMs - it.atMs in JAMMING_DROP_WITHIN_MS..JAMMING_BEFORE_FROM_MS }
        val gnssBefore = before.mapNotNull { it.gnssCn0DbHz }.median() ?: return null
        val gnssNow = now.gnssCn0DbHz ?: return null
        if (gnssBefore - gnssNow < JAMMING_GNSS_DROP_DB) return null
        // The cellular level before counts only with service through most of it.
        val withService = before.mapNotNull { it.cellDbm }
        if (withService.size * 2 <= before.size) return null
        val cellBefore = withService.map { it.toFloat() }.median()!!.toInt()
        val cellNow = now.cellDbm
        val isCellFallen = if (cellNow == null) now.isCellNoService else cellBefore - cellNow >= JAMMING_CELL_DROP_DB
        return if (isCellFallen) RadioDrop(gnssBefore, gnssNow, cellBefore, cellNow) else null
    }

    /** The phone lay still and the air pressure held through the whole span of [samples]. */
    fun isSteady(samples: List<RadioSample>): Boolean = isSteady(samples.map { it.isStill }, samples.mapNotNull { it.pressureHpa })

    internal fun isSteady(isStill: List<Boolean>, pressures: List<Float>): Boolean =
        isStill.all { it } && (pressures.isEmpty() || pressures.max() - pressures.min() <= JAMMING_STEADY_PRESSURE_HPA)

    /** The jamming signature: both signals fell while the phone lay still. */
    fun judge(samples: List<RadioSample>): RadioDrop? = bothFell(samples)?.takeIf { isSteady(samples) }
}

/**
 * The Sensor's jamming watch: [onSample] each sensing tick, monotonic time; it returns the drop once per episode,
 * and re-arms when either signal has recovered.
 */
class JammingWatch {
    private val samples = ArrayDeque<RadioSample>()
    private var alerted: RadioDrop? = null
    val isAlerted: Boolean get() = alerted != null

    fun onSample(sample: RadioSample): RadioDrop? {
        samples.addLast(sample)
        while (sample.atMs - samples.first().atMs > JAMMING_BEFORE_FROM_MS) samples.removeFirst()
        alerted?.let { drop ->
            if (!isRecovered(drop, sample)) return null
            alerted = null
        }
        return JammingJudge.judge(samples)?.also { alerted = it }
    }

    private fun isRecovered(drop: RadioDrop, now: RadioSample): Boolean {
        val isGnssBack = now.gnssCn0DbHz != null && now.gnssCn0DbHz >= drop.gnssBeforeDbHz - JAMMING_GNSS_RECOVERED_DB
        val isCellBack = now.cellDbm != null && now.cellDbm >= drop.cellBeforeDbm - JAMMING_CELL_RECOVERED_DB
        return isGnssBack || isCellBack
    }
}

/**
 * Both jamming judgments, the cellular one (O184) and the GPS-only one (ISSUE-DEC24.6-O296), as one alert per episode:
 * a watch that fires while the other still holds its own alert adds none. Returns the alert's text.
 * After [stop] nothing alerts: a phone shutting down switches its radios off itself (ISSUE-JAN2.8-O397).
 */
class JammingAlerts(
    private val radioWatch: JammingWatch = JammingWatch(),
    private val skyWatch: GpsOnlyJammingWatch = GpsOnlyJammingWatch()
) {
    @Volatile var isStopped = false
        private set

    /** The phone is shutting down: its fall of the satellites and the network is the system's, no jammer's. */
    fun stop() {
        isStopped = true
    }

    fun onSample(radio: RadioSample, sky: SkySample): String? {
        if (isStopped) return null
        val drop = radioWatch.onSample(radio)
        val fall = skyWatch.onSample(sky)
        return when {
            drop != null -> drop.text.takeUnless { fall == null && skyWatch.isAlerted }
            fall != null -> fall.text.takeUnless { radioWatch.isAlerted }
            else -> null
        }
    }
}

internal fun List<Float>.median(): Float? {
    if (isEmpty()) return null
    val sorted = sorted()
    val mid = size / 2
    return if (size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2f
}

/** The median signal of the satellites in view, 0 with none (ISSUE-DEC1.2-O184). */
fun medianCn0DbHz(satellites: List<SatelliteReading>): Float = satellites.map { it.cn0DbHz }.median() ?: 0f
