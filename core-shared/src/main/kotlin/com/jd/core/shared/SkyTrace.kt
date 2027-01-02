package com.jd.core.shared

import kotlin.math.roundToInt

/**
 * The sky's per-second trace for the logs (ISSUE-JAN1.11-O388), so a jamming alarm can be told from the phone stopping
 * its own receiver, and a wide-area jamming from a local one: the Sensor judges the sky only on its sensing tick (10 s
 * at rest), so each GNSS second is kept here, and around a candidate the [beforeMs] before it and the [afterMs] after
 * it are logged, per band: the satellite status (count above 0 dB-Hz / their median), the receiver's measurements (the
 * same), the gain, and the last fix (age s / accuracy m); `-` where no report was fresh.
 * A candidate is a band's status median or gain falling against the [JAMMING_DROP_WITHIN_MS] to
 * [JAMMING_BEFORE_FROM_MS] before it (at most one per [selfGapMs]), or [mark] (a jamming alarm, a fall the receiver
 * did not share). Thread-safe: the GNSS ticker and the sensing loop both call it.
 */
class SkyTrace(
    private val onLine: (String) -> Unit,
    private val beforeMs: Long = JAMMING_BEFORE_FROM_MS,
    private val afterMs: Long = 30_000L,
    private val selfGapMs: Long = 10 * 60_000L
) {
    /** One GNSS second; a null report was not fresh. [fixAgeS] and [fixAccuracyM] are null without a fix. */
    data class Second(
        val atMs: Long,
        val sky: List<SkySatellite>?,
        val measured: Map<SkySignal, Float>?,
        val gains: Map<Int, Float>?,
        val fixAgeS: Long?,
        val fixAccuracyM: Float?
    )

    private val seconds = ArrayDeque<Second>()
    private var candidateMs: Long? = null // The candidate whose after trace is pending.
    private var lastSelfMs: Long? = null
    private var wasFalling = false

    @Synchronized
    fun onSecond(second: Second) {
        seconds.addLast(second)
        while (second.atMs - seconds.first().atMs > beforeMs + afterMs) seconds.removeFirst()
        val fall = selfFall(second)
        val isFalling = fall != null
        if (fall != null && !wasFalling && candidateMs == null && lastSelfMs.let { it == null || second.atMs - it >= selfGapMs }) {
            lastSelfMs = second.atMs
            start(fall, second.atMs)
        }
        wasFalling = isFalling
        candidateMs?.let { at ->
            if (second.atMs - at < afterMs) return
            logTrace("after", at, second.atMs)
            candidateMs = null
        }
    }

    /** An outside candidate at [nowMs] (monotonic): logged at once, or as a note inside a pending trace. */
    @Synchronized
    fun mark(reason: String, nowMs: Long) {
        val at = candidateMs
        if (at != null) onLine("Sky trace: also $reason, ${(nowMs - at) / 1000} s after the candidate") else start(reason, nowMs)
    }

    private fun start(reason: String, nowMs: Long) {
        candidateMs = nowMs
        onLine("Sky trace: candidate, $reason")
        logTrace("before", nowMs - beforeMs, nowMs)
    }

    /** A band whose status median fell by [JAMMING_GNSS_DROP_DB] or gain by [JAMMING_AGC_DROP_DB], as text. */
    private fun selfFall(now: Second): String? {
        val before = seconds.filter { now.atMs - it.atMs in JAMMING_DROP_WITHIN_MS..JAMMING_BEFORE_FROM_MS }
        if (before.isEmpty()) return null
        for (band in bands(before)) {
            // As the jamming check, a band of fewer satellites is no sky: one or two indoor satellites come and go.
            val heardBefore = before.mapNotNull { it.sky?.let { sky -> statusOf(sky, band)?.first?.toFloat() } }.median()
            val statusBefore = before.mapNotNull { it.sky?.let { sky -> statusOf(sky, band)?.second } }.median()
                ?.takeIf { (heardBefore ?: 0f) >= JAMMING_SKY_MIN_SATELLITES }
            val statusNow = now.sky?.let { statusOf(it, band)?.second ?: 0f }
            if (statusBefore != null && statusNow != null && statusBefore - statusNow >= JAMMING_GNSS_DROP_DB) {
                return "$band MHz status ${statusBefore.roundToInt()} -> ${statusNow.roundToInt()} dB-Hz"
            }
            val gainBefore = before.mapNotNull { it.gains?.get(band) }.median()
            val gainNow = now.gains?.get(band)
            if (gainBefore != null && gainNow != null && gainBefore - gainNow >= JAMMING_AGC_DROP_DB) {
                return "$band MHz gain ${format(gainBefore)} -> ${format(gainNow)} dB"
            }
        }
        return null
    }

    private fun logTrace(part: String, fromMs: Long, toMs: Long) {
        val span = seconds.filter { it.atMs in fromMs..toMs }
        onLine("Sky trace: $part, ${span.size} s, oldest first")
        for (band in bands(span)) {
            onLine("Sky trace: $band MHz status n/dB-Hz ${span.joinToString(",") { s -> s.sky?.let { pair(statusOf(it, band)) } ?: "-" }}")
            onLine("Sky trace: $band MHz measured n/dB-Hz ${span.joinToString(",") { s -> s.measured?.let { pair(measuredOf(it, band)) } ?: "-" }}")
            onLine("Sky trace: $band MHz gain dB ${span.joinToString(",") { s -> s.gains?.get(band)?.let(::format) ?: "-" }}")
        }
        onLine("Sky trace: fix age s/accuracy m ${span.joinToString(",") { s -> s.fixAgeS?.let { "$it/${s.fixAccuracyM?.roundToInt()}" } ?: "-" }}")
    }

    private fun bands(span: List<Second>): List<Int> =
        span.flatMap { s -> s.sky.orEmpty().map { it.bandMhz } + s.measured.orEmpty().keys.map { it.bandMhz } + s.gains.orEmpty().keys }
            .distinct().sorted()

    /** The band's satellites above 0 dB-Hz and their median, null with none listed in it. */
    private fun statusOf(sky: List<SkySatellite>, band: Int): Pair<Int, Float>? {
        val inBand = sky.filter { it.bandMhz == band }
        if (inBand.isEmpty()) return null
        val heard = inBand.map { it.cn0DbHz }.filter { it > 0f }
        return heard.size to (heard.median() ?: 0f)
    }

    private fun measuredOf(measured: Map<SkySignal, Float>, band: Int): Pair<Int, Float>? {
        val heard = measured.filterKeys { it.bandMhz == band }.values.filter { it > 0f }
        return if (heard.isEmpty()) null else heard.size to heard.median()!!
    }

    private fun pair(value: Pair<Int, Float>?): String = value?.let { "${it.first}/${it.second.roundToInt()}" } ?: "0/0"

    private fun format(db: Float) = "%.1f".format(java.util.Locale.ROOT, db)
}
