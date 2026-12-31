package com.jd.core.shared

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The barometer's trace for the logs (ISSUE-DEC30.0-O371), so a lift's pressure step can be told from a room's swings:
 * every [windowMs] one summary line (mean, minimum, maximum, the swing as height, and the barometric lift's gap from its
 * slow reference), and when the gap first reaches [LIFT_BARO_MIN_M] the per-second height trace of the [traceBeforeMs]
 * before it, then of the [traceAfterMs] after it. Heights are in cm, upward positive. One thread (the motion sensor
 * thread) feeds it.
 */
class PressureLog(
    private val onLine: (String) -> Unit,
    private val windowMs: Long = 10_000L,
    private val traceBeforeMs: Long = 180_000L,
    private val traceAfterMs: Long = 60_000L
) {
    private var windowStartMs: Long? = null
    private var count = 0
    private var sum = 0.0
    private var min = Double.MAX_VALUE
    private var max = -Double.MAX_VALUE

    private var secondStartMs: Long? = null
    private var secondSum = 0.0
    private var secondCount = 0
    private val seconds = ArrayDeque<Pair<Long, Double>>() // Each second's start and mean hPa.

    private var wasOverLimit = false
    private var candidateMs: Long? = null // The candidate whose after trace is pending.
    private var candidateHpa = 0.0

    /** One raw sample in hPa at [nowMs]; [gapM] is the barometric lift's gap from its reference, null while not armed. */
    fun onSample(hPa: Double, gapM: Double?, nowMs: Long) {
        addToSecond(hPa, nowMs)
        addToWindow(hPa, gapM, nowMs)
        val isOverLimit = gapM != null && abs(gapM) >= LIFT_BARO_MIN_M
        if (isOverLimit && !wasOverLimit && candidateMs == null) {
            candidateMs = nowMs
            candidateHpa = hPa
            onLine("Lift candidate: gap ${cm(gapM)} cm; before, cm a second from the candidate: ${trace(nowMs - traceBeforeMs, nowMs)}")
        }
        wasOverLimit = isOverLimit
        candidateMs?.let { at ->
            if (nowMs - at >= traceAfterMs) {
                onLine("Lift candidate: after, cm a second from the candidate: ${trace(at, nowMs)}")
                candidateMs = null
            }
        }
    }

    private fun addToWindow(hPa: Double, gapM: Double?, nowMs: Long) {
        val start = windowStartMs ?: nowMs.also { windowStartMs = it }
        count++
        sum += hPa
        if (hPa < min) min = hPa
        if (hPa > max) max = hPa
        if (nowMs - start < windowMs) return
        val swingCm = cm(pressureAltitudeMeters(min) - pressureAltitudeMeters(max))
        val gap = gapM?.let { "${cm(it)} cm" } ?: "-"
        onLine(
            "n $count, mean ${"%.3f".format(Locale.US, sum / count)} hPa, min/max ${"%.3f".format(Locale.US, min)}/" +
                "${"%.3f".format(Locale.US, max)}, swing $swingCm cm, lift gap $gap"
        )
        windowStartMs = null
        count = 0
        sum = 0.0
        min = Double.MAX_VALUE
        max = -Double.MAX_VALUE
    }

    private fun addToSecond(hPa: Double, nowMs: Long) {
        val start = secondStartMs ?: nowMs.also { secondStartMs = it }
        if (nowMs - start >= 1_000L) {
            seconds.addLast(start to secondSum / secondCount)
            while (seconds.isNotEmpty() && nowMs - seconds.first().first > traceBeforeMs + traceAfterMs) seconds.removeFirst()
            secondStartMs = nowMs
            secondSum = 0.0
            secondCount = 0
        }
        secondSum += hPa
        secondCount++
    }

    /** The seconds from [fromMs] to [toMs] as heights from the candidate's sample, comma-separated. */
    private fun trace(fromMs: Long, toMs: Long): String =
        seconds.filter { it.first in fromMs..toMs }
            .joinToString(",") { cm(pressureAltitudeMeters(it.second) - pressureAltitudeMeters(candidateHpa)).toString() }

    private fun cm(m: Double): Int = (m * 100).roundToInt()
}
