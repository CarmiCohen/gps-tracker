package com.jd.core.shared

import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The PC's reading of the Sensor's background log (ISSUE-DEC9.7-O227), run by `TESTS/pull_background.ps1`: per hour
 * of the day the typical calm (median of the minutes' percentiles), then the minutes with the strongest vibration (truck
 * candidates) with their tilt and seat state, so the person judges them; no limit decides anything here.
 */
object BackgroundSummary {
    const val STRONGEST = 15

    fun summarize(minutes: List<BackgroundMinute>, zone: ZoneId = ZoneId.systemDefault()): String = buildString {
        if (minutes.isEmpty()) { append("No minutes logged.\n"); return@buildString }
        val first = minutes.minOf { it.wallStartMs }; val last = minutes.maxOf { it.wallStartMs }
        append("${minutes.size} minutes, ${time(first, zone)} to ${time(last, zone)}\n")
        append("Seat states: ").append(minutes.groupingBy { it.seat }.eachCount().entries.sortedByDescending { it.value }
            .joinToString { "${it.key} ${it.value}" }).append("\n\n")
        append("hour  minutes  energy p10/p50/p90 (m/s2)   vibration p10/p50/p90 (m/s2)  tilt p50/p90 (deg)\n")
        minutes.groupBy { it.hour }.toSortedMap().forEach { (hour, list) ->
            append(String.format(Locale.US, "%02d    %7d  %s  %s  %s\n", hour, list.size,
                triple(list) { it.energy }, triple(list) { it.vibration },
                String.format(Locale.US, "%.3f/%.3f", median(list.map { it.tilt[1] }), median(list.map { it.tilt[2] }))))
        }
        val vibrating = minutes.filter { it.vibration.size == 3 }.sortedByDescending { it.vibration[2] }.take(STRONGEST)
        if (vibrating.isNotEmpty()) {
            append("\nStrongest vibration minutes (p90), with the minute's energy and tilt p90 and the seat state:\n")
            vibrating.forEach { m ->
                append(String.format(Locale.US, "%s  vibration %.4f  energy %.4f  tilt %.3f  %s\n",
                    time(m.wallStartMs, zone), m.vibration[2], m.energy[2], m.tilt[2], m.seat))
            }
        }
    }

    /** The median over [list] of each of the three percentiles; `-` when the minutes carry none. */
    private fun triple(list: List<BackgroundMinute>, of: (BackgroundMinute) -> List<Double>): String {
        val known = list.map(of).filter { it.size == 3 }
        if (known.isEmpty()) return String.format(Locale.US, "%-26s", "-")
        return String.format(Locale.US, "%-26s", (0..2).joinToString("/") { i -> String.format(Locale.US, "%.4f", median(known.map { it[i] })) })
    }

    private fun median(values: List<Double>) = SeatScale.median(values)

    private fun time(ms: Long, zone: ZoneId) = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").format(Instant.ofEpochMilli(ms).atZone(zone))

    /** `:core-shared:summarizeBackground`: reads RECORDINGS/background.jsonl, writes RECORDINGS/background.txt. */
    @JvmStatic
    fun main(args: Array<String>) {
        val dir = File(args.firstOrNull() ?: "RECORDINGS")
        val log = File(dir, BackgroundLog.FILE_NAME)
        if (!log.isFile) { println("No ${log.path}; pull it with TESTS/pull_background.ps1."); return }
        val text = summarize(BackgroundLog.parse(log.readText(Charsets.UTF_8)))
        File(dir, "background.txt").writeText(text, Charsets.UTF_8)
        println(text.lineSequence().first() + "; written to ${File(dir, "background.txt").path}")
    }
}
