package com.jd.core.shared

import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/**
 * A graph's vertical scale (ISSUE-DEC22.10-O267): its bottom and top two equal round steps apart, so the three axis
 * labels (bottom, middle, top) read as round numbers instead of the data's own extremes and their half.
 */
data class GraphScale(val minY: Float, val maxY: Float)

/** Round step sizes within a power of ten. */
private val NICE_STEPS = doubleArrayOf(1.0, 1.5, 2.0, 2.5, 3.0, 4.0, 5.0, 6.0, 8.0)

/**
 * The smallest round scale holding [low]..[high]: the bottom a whole number of steps, the top two steps above it.
 * [wholeSteps]: the values are counts, so no step is below 1.
 */
fun graphScale(low: Float, high: Float, wholeSteps: Boolean = false): GraphScale {
    val bottomValue = low.toDouble()
    val topValue = if (high > low) high.toDouble() else bottomValue + 1.0
    val raw = (topValue - bottomValue) / 2
    var magnitude = 10.0.pow(floor(log10(raw)))
    var index = 0
    // A step at least half the span, then larger ones until two steps from a round bottom reach the top.
    repeat(NICE_STEPS.size * 12) {
        val step = NICE_STEPS[index] * magnitude
        val isUsable = step >= raw * (1 - 1e-9) && (!wholeSteps || step >= 1.0)
        if (isUsable) {
            val bottom = floor(bottomValue / step + 1e-9) * step
            val top = bottom + 2 * step
            if (top >= topValue - abs(topValue) * 1e-9) return GraphScale(bottom.toFloat(), top.toFloat())
        }
        index++
        if (index == NICE_STEPS.size) {
            index = 0
            magnitude *= 10
        }
    }
    return GraphScale(low, if (high > low) high else low + 1f)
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
