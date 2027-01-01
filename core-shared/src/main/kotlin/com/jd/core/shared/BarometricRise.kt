package com.jd.core.shared

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * The barometric height against the level before it (ISSUE-JAN1.0-O381): a slow lift (a crank or a winch, minutes)
 * climbs away from a quiet level, while the weather drifts so slowly that a straight line follows it over tens of
 * minutes. The level before is the straight-line trend of a quiet [BARO_BASELINE_MS] of 10 s means, carried forward
 * to now; the baseline ends up to [BARO_RISE_SPAN_MS] before now, so a climb that long shows whole while the weather's
 * drift is taken out. After [restart] the baseline is the first [BARO_BASELINE_MS] that follows, then it slides.
 *
 * A straight drift may also stop: a barometer still settling after the phone came to rest (ISSUE-JAN1.0-O384) drifts
 * like weather, then goes flat, and the carried line alone would read the flat height as a rise. So a rise counts only
 * beyond both levels before, the line carried to now and the height measured over the baseline's last
 * [BARO_END_LEVEL_MS] (the drift stopped there; the line's own end would lean on a bent baseline): the smaller departure
 * when both point the same way, otherwise none.
 */
class BarometricRise {
    private class Bin(val index: Long) {
        var sum = 0.0
        var count = 0
        val mean: Double get() = sum / count
    }

    /** The level before, as a line: [heightM] at [atMs], changing by [slopePerMs]; the baseline ends at [endHeightM]. */
    private class Trend(val atMs: Double, val heightM: Double, val slopePerMs: Double, val endHeightM: Double) {
        fun at(ms: Long) = heightM + slopePerMs * (ms - atMs)

        /** The rise beyond both the drift going on and the drift stopped at the baseline's end. */
        fun riseOf(height: Double, nowMs: Long): Double {
            val onLine = height - at(nowMs)
            val fromEnd = height - endHeightM
            if (onLine * fromEnd <= 0) return 0.0
            return if (abs(onLine) < abs(fromEnd)) onLine else fromEnd
        }
    }

    private val bins = ArrayDeque<Bin>()
    private var firstIndex: Long? = null
    private var trend: Trend? = null
    private var trendIndex: Long? = null

    /** Forgets the history: a new baseline begins with the next height (the sentinel arms again). */
    fun restart() {
        bins.clear()
        firstIndex = null
        trend = null
        trendIndex = null
    }

    /** Adds one height in m at [nowMs]; returns the height above the level before, null without a quiet, covered baseline. */
    fun onHeight(heightM: Double, nowMs: Long): Double? {
        val index = Math.floorDiv(nowMs, BARO_BIN_MS)
        if (firstIndex == null) firstIndex = index
        if (bins.lastOrNull()?.index != index) {
            bins.addLast(Bin(index))
            val oldest = index - SPAN_BINS - BASELINE_BINS
            while (bins.first().index < oldest) bins.removeFirst()
        }
        bins.last().apply { sum += heightM; count++ }
        if (trendIndex != index) {
            trendIndex = index
            trend = fitBaseline(index)
        }
        return trend?.riseOf(heightM, nowMs)
    }

    private fun fitBaseline(index: Long): Trend? {
        val start = maxOf(firstIndex ?: return null, index - SPAN_BINS - BASELINE_BINS)
        val end = start + BASELINE_BINS
        if (end > index) return null // Not yet a whole baseline; the current bin is still filling.
        val baseline = bins.filter { it.index in start until end }
        if (baseline.size < BASELINE_BINS * BARO_BASELINE_COVERAGE) return null
        val xs = baseline.map { (it.index + 0.5) * BARO_BIN_MS }
        val ys = baseline.map { it.mean }
        val meanX = xs.average()
        val meanY = ys.average()
        var sxx = 0.0
        var sxy = 0.0
        for (i in xs.indices) {
            sxx += (xs[i] - meanX) * (xs[i] - meanX)
            sxy += (xs[i] - meanX) * (ys[i] - meanY)
        }
        val slope = if (sxx > 0) sxy / sxx else 0.0
        val endLevel = baseline.filter { it.index >= end - END_BINS }.map { it.mean }.ifEmpty { return null }.average()
        val fit = Trend(meanX, meanY, slope, endLevel)
        val rms = sqrt(xs.indices.sumOf { i -> (ys[i] - fit.at(xs[i].toLong())).let { it * it } } / xs.size)
        return fit.takeIf { rms <= BARO_BASELINE_QUIET_M } // A baseline that moves is no level to measure from.
    }

    private companion object {
        val BASELINE_BINS = BARO_BASELINE_MS / BARO_BIN_MS
        val SPAN_BINS = BARO_RISE_SPAN_MS / BARO_BIN_MS
        val END_BINS = BARO_END_LEVEL_MS / BARO_BIN_MS
    }
}

/** The barometric heights are averaged over this long for the level before (ISSUE-JAN1.0-O381). */
const val BARO_BIN_MS = 10_000L

/** The quiet stretch whose straight line is the level before. */
const val BARO_BASELINE_MS = 600_000L

/** The longest climb measured whole: a crank or winch lift takes 1 to 10 minutes. */
const val BARO_RISE_SPAN_MS = 900_000L

/** The baseline's last stretch whose mean is the level where a drift stopped (ISSUE-JAN1.0-O384). */
const val BARO_END_LEVEL_MS = 60_000L

/** The baseline's spread around its line at most: 10 s means of a still room stay within a few cm. */
const val BARO_BASELINE_QUIET_M = 0.2

/** The share of the baseline's 10 s bins that must hold a reading. */
const val BARO_BASELINE_COVERAGE = 0.8
