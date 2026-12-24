package com.jd.core.shared

import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/**
 * A graph's vertical scale (ISSUE-DEC22.10-O267, ISSUE-DEC23.7-O276): it runs from the data's bottom to its top, so
 * the line fills the graph's height, and its axis labels are the round values [ticks] inside it, each at its own
 * height. A scale rounded out to its labels left up to half the height empty.
 */
data class GraphScale(val minY: Float, val maxY: Float, val ticks: List<Float> = graphTicks(minY, maxY))

/** Round step sizes within a power of ten. */
private val NICE_STEPS = doubleArrayOf(1.0, 1.5, 2.0, 2.5, 3.0, 4.0, 5.0, 6.0, 8.0)

/** The most labels a scale gets: more crowd a graph's 80 dp. */
private const val MAX_TICKS = 3

/** [low]..[high], or one unit above [low] for a flat line. [wholeSteps]: counts, labelled by whole numbers only. */
fun graphScale(low: Float, high: Float, wholeSteps: Boolean = false): GraphScale {
    val top = if (high > low) high else low + 1f
    return GraphScale(low, top, graphTicks(low, top, wholeSteps))
}

/**
 * The round labels inside [minY]..[maxY]: the multiples of a round step, two or three of them, spanning as much of the
 * scale as they can (0, 50, 100 rather than 0, 40, 80); of steps spanning as much, the smaller, with more labels.
 * [wholeSteps]: no step below 1.
 */
fun graphTicks(minY: Float, maxY: Float, wholeSteps: Boolean = false): List<Float> {
    val low = minY.toDouble()
    val high = maxY.toDouble()
    val range = high - low
    if (range <= 0) return listOf(minY)
    val tolerance = range * 1e-9
    var best: List<Double> = emptyList()
    var bestSpan = -1.0
    // Steps from a quarter of the range up to the whole range hold every choice with two or three labels.
    var magnitude = 10.0.pow(floor(log10(range / (MAX_TICKS + 1))))
    while (magnitude <= range * 10) {
        NICE_STEPS.forEach { factor ->
            val step = factor * magnitude
            if (step > range * (1 + 1e-9) || (wholeSteps && step < 1.0)) return@forEach
            val first = ceil((low - tolerance) / step).toLong()
            val last = floor((high + tolerance) / step).toLong()
            val count = last - first + 1
            if (count < 2 || count > MAX_TICKS) return@forEach
            val span = (last - first) * step
            if (span > bestSpan + tolerance) {
                bestSpan = span
                best = (first..last).map { it * step }
            }
        }
        magnitude *= 10
    }
    return if (best.isEmpty()) listOf(minY, maxY) else best.map { it.toFloat() }
}

/** The share of a graph's points its scale holds when a few spikes rise far above the rest. */
private const val USUAL_SHARE = 0.95

/**
 * A graph's scale fitting its usual values (ISSUE-DEC22.10-O267): one spike would flatten the rest into the bottom
 * line. The usual top is the 95th percentile of [values], so a rise lasting more than 5 % of the period still rescales;
 * the cut applies only when [values]' peak is over twice as far from [low] as the usual top, otherwise the scale holds
 * every value. [fixedHigh] (a limit line, a percent graph's 100) always stays in view. Values above the scale's top
 * are drawn on its edge, dashed.
 */
fun usualGraphScale(low: Float, values: List<Float>, fixedHigh: Float? = null, wholeSteps: Boolean = false): GraphScale {
    val peak = listOfNotNull(values.maxOrNull(), fixedHigh).maxOrNull() ?: low
    val usual = listOfNotNull(usualHigh(values), fixedHigh).maxOrNull() ?: low
    val top = if (peak - low > 2 * (usual - low)) usual else peak
    return graphScale(low, top, wholeSteps)
}

/** The nearest-rank 95th percentile of [values], null without any. */
internal fun usualHigh(values: List<Float>): Float? {
    if (values.isEmpty()) return null
    val sorted = values.sorted()
    return sorted[(ceil(sorted.size * USUAL_SHARE).toInt() - 1).coerceIn(0, sorted.lastIndex)]
}

/** An axis label: no trailing zeros, and from 10 000 up in thousands ("300k"). */
fun axisLabel(value: Float): String {
    val number = value.toDouble()
    return if (abs(number) >= 10_000) trimmed(number / 1000, 1) + "k" else trimmed(number, 3)
}

private fun trimmed(value: Double, decimals: Int): String {
    val text = "%.${decimals}f".format(Locale.US, value).let { if ('.' in it) it.trimEnd('0').trimEnd('.') else it }
    return if (text == "-0") "0" else text
}
