package com.jd.core.shared

import kotlin.math.abs

/**
 * GPS-only jamming (ISSUE-DEC24.6-O296): most jammers block only the satellites' band, so the cellular fall the O184
 * check also needs never comes. A jammer raises the band's noise floor: every satellite in it, on every side of the sky,
 * loses about the same dB at once, and the chip's gain control (AGC) falls with the extra power. A wall, a door or a
 * parked truck blocks one side, by a different amount per satellite, and leaves the gain as it was. The signature:
 * within [JAMMING_DROP_WITHIN_MS], while the phone lies still and the pressure holds, nearly all of one band's
 * satellites fell by [JAMMING_GNSS_DROP_DB] or were lost, and either the band's gain fell too or the fall was even and
 * came from three sides of the sky.
 * A band that only vanished (its satellites to 0 or gone, at most [JAMMING_SKY_MIN_TRACKED] - 1 still tracked) shows no
 * noise floor: the GNSS engine pausing or the chip dropping the band does the same (ISSUE-DEC26.4-O336). Such a fall only
 * continues an episode a measured fall began: the gain fell, or the satellites still tracked fell evenly.
 * The satellite report (Android's GnssStatus) is derived from the receiver's tracking and can drop satellites the receiver
 * still measures (ISSUE-DEC31.2-O380): where the chip gives its measurements, a fall counts only when they fell too;
 * only the signals it holds the code of count (ISSUE-JAN2.8-O398).
 */

/** Of a band's satellites clear before, at least this many, and at least this share of them fallen. */
const val JAMMING_SKY_MIN_SATELLITES = 4
const val JAMMING_SKY_FALLEN_SHARE = 0.8f
/** The fallen satellites lie in at least this many quarters of the sky, by azimuth. */
const val JAMMING_SKY_MIN_QUARTERS = 3
/** An even fall: this share of the satellites still tracked lost within [JAMMING_SKY_EVEN_DB] of their median loss. */
const val JAMMING_SKY_EVEN_DB = 4f
const val JAMMING_SKY_EVEN_SHARE = 0.75f
/** At least this many satellites still tracked (above 0 dB-Hz) measure the noise floor; fewer only vanished. */
const val JAMMING_SKY_MIN_TRACKED = 3
/** The gain follows the noise floor's rise; half the satellites' fall leaves room for the chip's own regulation. */
const val JAMMING_AGC_DROP_DB = JAMMING_GNSS_DROP_DB / 2
/** The fall must hold this long, so one odd status report (a chip's hiccup) is no jammer. */
const val JAMMING_SKY_HOLD_MS = 5_000L
/** A satellite status or gain report older than this counts as none: the GNSS engine has stopped. */
const val GNSS_REPORT_FRESH_MS = 5_000L

/** The centres of the GNSS bands, MHz: L5/E5a, E5b/B2I, G2, L2, B3, E6, B1I, L1/E1/B1C, G1. */
private val GNSS_BAND_CENTRES_MHZ = intArrayOf(1176, 1207, 1227, 1246, 1268, 1278, 1561, 1575, 1602)

/**
 * The band a signal belongs to, as its centre in MHz: the nearest centre to [carrierHz], or the constellation's first
 * civil band when the chip gives no carrier. A jammer covers a band, so each band is judged on its own.
 */
fun gnssBandMhz(constellation: Int, carrierHz: Float?): Int {
    val mhz = carrierHz?.takeIf { it > 0f }?.div(1_000_000f)
        ?: return when (constellation) {
            CONSTELLATION_GLONASS -> 1602
            CONSTELLATION_BEIDOU -> 1561
            CONSTELLATION_IRNSS -> 1176
            else -> 1575
        }
    return GNSS_BAND_CENTRES_MHZ.minBy { abs(it - mhz) }
}

private const val CONSTELLATION_GLONASS = 3 // Android's GnssStatus values.
private const val CONSTELLATION_BEIDOU = 5
private const val CONSTELLATION_IRNSS = 7

/** One satellite for the jamming check: [id] tells it apart across constellations, [azimuthDeg] its side of the sky. */
data class SkySatellite(val id: Int, val bandMhz: Int, val cn0DbHz: Float, val azimuthDeg: Float)

fun skySatelliteId(constellation: Int, svid: Int): Int = constellation * 1000 + svid

/** One signal the receiver measures: a satellite ([SkySatellite.id]) in a band. */
data class SkySignal(val id: Int, val bandMhz: Int)

/** One measurement of the receiver: [state] its Android GnssMeasurement state bits, [carrierHz] null where not given. */
data class MeasuredSignal(val constellation: Int, val svid: Int, val carrierHz: Float?, val cn0DbHz: Float, val state: Int)

/**
 * The receiver tracks the signal: any tracking state bit is set (Android's STATE_UNKNOWN is 0). Chips set different
 * bits: the S21FE tracks GLONASS as 0x80c0 (string sync, time of day decoded and known) without CODE_LOCK
 * (ISSUE-JAN2.9-O399). A signal still searched for carries a search level, not the satellite's (the S21FE gives about
 * 12 dB-Hz), from which no fall can show (ISSUE-JAN2.8-O398).
 */
fun isTracked(state: Int): Boolean = state != 0

/** The C/N0 of each tracked signal, the strongest where one satellite has two signals in a band. */
fun trackedLevels(measurements: List<MeasuredSignal>): Map<SkySignal, Float> = buildMap {
    for (m in measurements) {
        if (!isTracked(m.state)) continue
        val signal = SkySignal(skySatelliteId(m.constellation, m.svid), gnssBandMhz(m.constellation, m.carrierHz))
        if (m.cn0DbHz > (get(signal) ?: -1f)) put(signal, m.cn0DbHz)
    }
}

/**
 * For the field checks (ISSUE-JAN2.9-O399): [onSignals] gives one line for each measurement state not seen before,
 * with its signals and their median level, so each chip's states and its search level show in the log.
 */
class MeasurementStateLog {
    private val seen = mutableSetOf<Int>()

    fun onSignals(signals: List<MeasuredSignal>): String? {
        val fresh = signals.groupBy { it.state }.filterKeys { it !in seen }
        if (fresh.isEmpty()) return null
        seen += fresh.keys
        return "GNSS measurement states new this run: " + fresh.entries.sortedBy { it.key }.joinToString { (state, group) ->
            "0x${state.toString(16)} ${if (isTracked(state)) "tracked" else "left out"}: ${group.size} of ${signals.size}, " +
                "median ${group.map { it.cn0DbHz }.median()!!.toInt()} dB-Hz"
        }
    }
}

/**
 * Of the satellites the status shows clear (at least [JAMMING_GNSS_DROP_DB]), how many the receiver measures, and of
 * how many: the share of the sky its measurements can confirm (O380).
 */
fun measuredOfSky(sky: List<SkySatellite>, measured: Map<SkySignal, Float>): Pair<Int, Int> {
    val clear = sky.filter { it.cn0DbHz >= JAMMING_GNSS_DROP_DB }
    return clear.count { SkySignal(it.id, it.bandMhz) in measured } to clear.size
}

/** One gain control reading of the chip: [levelDb] for a [constellation]'s signal at [carrierHz]. */
data class GainReading(val constellation: Int, val carrierHz: Float?, val levelDb: Float)

/** The median gain of each band, keyed by [gnssBandMhz]. */
fun gainByBand(readings: List<GainReading>): Map<Int, Float> =
    readings.groupBy { gnssBandMhz(it.constellation, it.carrierHz) }.mapValues { (_, band) -> band.map { it.levelDb }.median()!! }

/** A report with the monotonic time it came; [freshAt] gives it while not older than [GNSS_REPORT_FRESH_MS]. */
data class GnssReport<T>(val atMs: Long, val value: T) {
    fun freshAt(nowMs: Long): T? = value.takeIf { nowMs - atMs <= GNSS_REPORT_FRESH_MS }
}

/**
 * One moment's sky: [satellites] null while the GNSS engine reports none (stopped), [gainDbByBand] empty where the chip
 * gives no gain control; [measured] the receiver's own C/N0 per signal from its measurements, null where the chip gives
 * none or they stopped.
 */
data class SkySample(
    val atMs: Long,
    val satellites: List<SkySatellite>?,
    val gainDbByBand: Map<Int, Float> = emptyMap(),
    val isStill: Boolean = true,
    val pressureHpa: Float? = null,
    val measured: Map<SkySignal, Float>? = null
)

/**
 * A band's fall: [fallen] of its [clear] satellites, their median level before and now, and the gain's fall where the
 * chip reports one and it fell; [levelsBefore] the clear satellites' levels, for the recovery; [isNoiseFloorSeen] when
 * the gain fell or the satellites still tracked fell evenly, false when the band only vanished; [isReceiverSteady] when
 * the receiver's measurements still hold the fallen satellites: only the satellite report fell, no jammer (O380).
 */
data class SkyFall(
    val bandMhz: Int,
    val fallen: Int,
    val clear: Int,
    val beforeDbHz: Float,
    val nowDbHz: Float,
    val gainDropDb: Float?,
    val levelsBefore: Map<Int, Float>,
    val isNoiseFloorSeen: Boolean = true,
    val isReceiverSteady: Boolean = false
) {
    val text: String
        get() = "satellites only, $bandMhz MHz: $fallen of $clear fell, ${beforeDbHz.toInt()} -> ${nowDbHz.toInt()} dB-Hz" +
            (gainDropDb?.let { ", receiver gain down ${it.toInt()} dB" } ?: "")
}

object GpsOnlyJammingJudge {

    /**
     * The jamming signature in one band, a band the receiver confirms first; [samples] oldest first, the last one is
     * now.
     */
    fun judge(samples: List<SkySample>): SkyFall? {
        val now = samples.lastOrNull() ?: return null
        val sky = now.satellites ?: return null
        if (samples.any { it.satellites == null }) return null // The engine stopped within the minute.
        if (!JammingJudge.isSteady(samples.map { it.isStill }, samples.mapNotNull { it.pressureHpa })) return null
        val before = samples.filter { now.atMs - it.atMs in JAMMING_DROP_WITHIN_MS..JAMMING_BEFORE_FROM_MS }
        if (before.isEmpty()) return null
        val levelNow = sky.associate { it.id to it.cn0DbHz }
        val falls = levelsBefore(before).groupBy { it.bandMhz }.mapNotNull { (band, satellites) ->
            judgeBand(band, satellites, levelNow, before, now)
        }
        return falls.firstOrNull { !it.isReceiverSteady } ?: falls.firstOrNull()
    }

    /** Each satellite seen before, its level the median over [before], a sample without it counting 0. */
    private fun levelsBefore(before: List<SkySample>): List<SkySatellite> {
        val latest = before.flatMap { it.satellites.orEmpty() }.associateBy { it.id }
        val levels = before.map { sample -> sample.satellites.orEmpty().associate { it.id to it.cn0DbHz } }
        return latest.values.map { satellite -> satellite.copy(cn0DbHz = levels.map { it[satellite.id] ?: 0f }.median()!!) }
    }

    private fun judgeBand(band: Int, satellites: List<SkySatellite>, levelNow: Map<Int, Float>, before: List<SkySample>, now: SkySample): SkyFall? {
        val clear = satellites.filter { it.cn0DbHz >= JAMMING_GNSS_DROP_DB }
        if (clear.size < JAMMING_SKY_MIN_SATELLITES) return null
        val fallen = clear.filter { (levelNow[it.id] ?: 0f) <= it.cn0DbHz - JAMMING_GNSS_DROP_DB }
        if (fallen.size < clear.size * JAMMING_SKY_FALLEN_SHARE) return null
        val gainBefore = before.mapNotNull { it.gainDbByBand[band] }.median()
        val gainDrop = now.gainDbByBand[band]?.let { gainBefore?.minus(it) }?.takeIf { it >= JAMMING_AGC_DROP_DB }
        val losses = trackedLosses(clear, levelNow)
        val isVanished = losses.size < JAMMING_SKY_MIN_TRACKED
        if (gainDrop == null && !(isFromAllSides(fallen) && (isVanished || isEven(losses)))) return null
        return SkyFall(
            band, fallen.size, clear.size,
            clear.map { it.cn0DbHz }.median()!!, clear.map { levelNow[it.id] ?: 0f }.median()!!,
            gainDrop, clear.associate { it.id to it.cn0DbHz }, isNoiseFloorSeen = gainDrop != null || !isVanished,
            isReceiverSteady = isMeasuredFall(band, fallen, before, now) == false
        )
    }

    /**
     * The receiver's own measurements of [fallen]: true when it lost, or measures fallen by [JAMMING_GNSS_DROP_DB], at
     * least [JAMMING_SKY_FALLEN_SHARE] of those it measured clear before; false when it still holds them; null when it
     * cannot tell (no measurements now or through most of [before], fewer than [JAMMING_SKY_MIN_SATELLITES] measured).
     */
    private fun isMeasuredFall(band: Int, fallen: List<SkySatellite>, before: List<SkySample>, now: SkySample): Boolean? {
        val measuredNow = now.measured ?: return null
        val measuredBefore = before.mapNotNull { it.measured }
        if (measuredBefore.size * 2 <= before.size) return null
        val levels = fallen.map { SkySignal(it.id, band) }.mapNotNull { signal ->
            measuredBefore.map { it[signal] ?: 0f }.median()!!.takeIf { it >= JAMMING_GNSS_DROP_DB }?.let { signal to it }
        }
        if (levels.size < JAMMING_SKY_MIN_SATELLITES) return null
        val lost = levels.count { (signal, level) -> (measuredNow[signal] ?: 0f) <= level - JAMMING_GNSS_DROP_DB }
        return lost >= levels.size * JAMMING_SKY_FALLEN_SHARE
    }

    /** The fallen satellites lie in at least [JAMMING_SKY_MIN_QUARTERS] quarters of the sky: no one wall did it. */
    internal fun isFromAllSides(fallen: List<SkySatellite>): Boolean =
        fallen.map { (((it.azimuthDeg % 360f) + 360f) % 360f / 90f).toInt().coerceAtMost(3) }.distinct().size >= JAMMING_SKY_MIN_QUARTERS

    /** The loss of each clear satellite still tracked now. */
    private fun trackedLosses(clear: List<SkySatellite>, levelNow: Map<Int, Float>): List<Float> =
        clear.mapNotNull { satellite -> levelNow[satellite.id]?.takeIf { it > 0f }?.let { satellite.cn0DbHz - it } }

    /** The satellites still tracked lost about the same dB, as a raised noise floor does. */
    internal fun isEven(losses: List<Float>): Boolean {
        val median = losses.median() ?: return false
        return losses.count { abs(it - median) <= JAMMING_SKY_EVEN_DB } >= losses.size * JAMMING_SKY_EVEN_SHARE
    }
}

/**
 * The Sensor's GPS-only jamming watch: [onSample] each sensing tick, monotonic time; it returns the fall once per
 * episode, once it has held [JAMMING_SKY_HOLD_MS], and re-arms when the fallen band's satellites are back within
 * [JAMMING_GNSS_RECOVERED_DB] of their level. Only a fall with the noise floor seen starts the hold; a band that then
 * vanished (a jammer coming closer) keeps it (ISSUE-DEC26.4-O336). A fall the receiver does not confirm is no alert;
 * [onReceiverSteady] hears of it once per episode, for the log (O380).
 */
class GpsOnlyJammingWatch(private val onReceiverSteady: (SkyFall) -> Unit = {}) {
    private val samples = ArrayDeque<SkySample>()
    private var alerted: SkyFall? = null
    private var fallingSinceMs: Long? = null
    private var isSteadyFallTold = false
    val isAlerted: Boolean get() = alerted != null

    fun onSample(sample: SkySample): SkyFall? {
        samples.addLast(sample)
        while (sample.atMs - samples.first().atMs > JAMMING_BEFORE_FROM_MS) samples.removeFirst()
        alerted?.let { fall ->
            if (!isRecovered(fall, sample)) return null
            alerted = null
        }
        val fall = GpsOnlyJammingJudge.judge(samples)
        if (fall?.isReceiverSteady == true) {
            if (!isSteadyFallTold) onReceiverSteady(fall)
            isSteadyFallTold = true
        } else {
            isSteadyFallTold = false
        }
        if (fall == null || fall.isReceiverSteady || (fallingSinceMs == null && !fall.isNoiseFloorSeen)) {
            fallingSinceMs = null
            return null
        }
        val since = fallingSinceMs ?: sample.atMs.also { fallingSinceMs = it }
        if (sample.atMs - since < JAMMING_SKY_HOLD_MS) return null
        fallingSinceMs = null
        alerted = fall
        return fall
    }

    private fun isRecovered(fall: SkyFall, now: SkySample): Boolean {
        val sky = now.satellites ?: return false
        val levelNow = sky.associate { it.id to it.cn0DbHz }
        val median = fall.levelsBefore.keys.map { levelNow[it] ?: 0f }.median() ?: return false
        return median >= fall.beforeDbHz - JAMMING_GNSS_RECOVERED_DB
    }
}
