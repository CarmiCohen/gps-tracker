package com.jd.core.shared

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.ZoneId

/**
 * One wall minute of the seat's live feature rows (ISSUE-DEC9.7-O227): the evidence for a calm reference that may
 * depend on the hour and on outside vibration (a heavy vehicle passing). Each list holds the 10th, 50th and 90th
 * percentile; [vibration] is empty when the rows carry none. [seat]: the decoder's state held by most rows
 * (`none` without a model).
 */
@Serializable
data class BackgroundMinute(
    val wallStartMs: Long,
    val hour: Int,
    val rows: Int,
    val energy: List<Double>,
    val vibration: List<Double>,
    val tilt: List<Double>,
    val seat: String
)

/**
 * Gathers the live rows into [BackgroundMinute]s by wall minute (ISSUE-DEC9.7-O227). Called on the sensor thread only.
 * A minute is closed by the first row of a later one, so a minute with no rows (the accelerometer paused) leaves no line.
 */
class BackgroundCollector(private val zone: ZoneId = ZoneId.systemDefault()) {
    private var minute = -1L
    private var startWallMs = 0L
    private val energy = ArrayList<Double>()
    private val vibration = ArrayList<Double>()
    private val tilt = ArrayList<Double>()
    private val seats = HashMap<String, Int>()
    private var previous: FeatureSample? = null

    /** Returns the finished minute when [row] begins a new one. */
    fun onRow(row: FeatureSample, wallMs: Long, seat: String): BackgroundMinute? {
        val index = Math.floorDiv(wallMs, MINUTE_MS)
        val finished = if (index != minute) close() else null
        if (index != minute) {
            minute = index
            startWallMs = index * MINUTE_MS
        }
        energy += row.energy
        row.vibration?.let { vibration += it }
        tilt += previous?.let { MotionRowFeatures.tiltStep(row, it) } ?: 0.0
        seats.merge(seat, 1, Int::plus)
        previous = row
        return finished
    }

    private fun close(): BackgroundMinute? {
        if (energy.isEmpty()) return null
        val result = BackgroundMinute(
            wallStartMs = startWallMs,
            hour = Instant.ofEpochMilli(startWallMs).atZone(zone).hour,
            rows = energy.size,
            energy = percentiles(energy),
            vibration = if (vibration.isEmpty()) emptyList() else percentiles(vibration),
            tilt = percentiles(tilt),
            seat = seats.maxByOrNull { it.value }!!.key
        )
        energy.clear(); vibration.clear(); tilt.clear(); seats.clear()
        return result
    }

    companion object {
        const val MINUTE_MS = 60_000L

        /** The 10th, 50th and 90th percentile (nearest rank). */
        fun percentiles(values: List<Double>): List<Double> {
            val sorted = values.sorted()
            return listOf(0.1, 0.5, 0.9).map { p -> sorted[((sorted.size - 1) * p + 0.5).toInt()] }
        }
    }
}

/**
 * The [BackgroundMinute]s, one JSON line each, for [RETENTION_MS] (ISSUE-DEC9.7-O227); pulled to the PC by
 * `TESTS/pull_background.ps1`. Pruned with a day's slack, so the file is not rewritten each minute. Calls read or write
 * the file: not on the main thread, one thread at a time (synchronized).
 */
class BackgroundLog(file: File, private val clock: () -> Long = System::currentTimeMillis) {
    private val json = Json { ignoreUnknownKeys = true }
    private val lines = JsonLinesFile(file, "BackgroundLog")
    private var oldestWallMs: Long? = null
    private var loaded = false

    @Synchronized
    fun add(minute: BackgroundMinute) {
        if (!loaded) {
            // A line cut short by a crash is dropped first, or the next one would be appended onto it.
            val stored = lines.readLines().orEmpty()
            val read = readAll()
            if (read.size != stored.size) lines.rewrite(read.map { json.encodeToString(BackgroundMinute.serializer(), it) })
            oldestWallMs = read.minOfOrNull { it.wallStartMs }
            loaded = true
        }
        lines.append(listOf(json.encodeToString(BackgroundMinute.serializer(), minute)))
        oldestWallMs = minOf(oldestWallMs ?: minute.wallStartMs, minute.wallStartMs)
        val nowMs = clock()
        if (oldestWallMs!! < nowMs - RETENTION_MS - PRUNE_SLACK_MS) {
            val kept = readAll().filter { it.wallStartMs >= nowMs - RETENTION_MS }
            lines.rewrite(kept.map { json.encodeToString(BackgroundMinute.serializer(), it) })
            oldestWallMs = kept.minOfOrNull { it.wallStartMs }
        }
    }

    /** Every kept minute, oldest first; a damaged line is skipped. */
    @Synchronized
    fun all(): List<BackgroundMinute> = readAll()

    private fun readAll(): List<BackgroundMinute> = lines.readLines().orEmpty().mapNotNull { text ->
        runCatching { json.decodeFromString(BackgroundMinute.serializer(), text) }.getOrNull()
    }

    companion object {
        const val FILE_NAME = "background.jsonl"
        /** A week of minutes, about 2 MB. */
        const val RETENTION_MS = 7 * 24 * 3_600_000L
        const val PRUNE_SLACK_MS = 24 * 3_600_000L

        /** Reads a pulled file (the PC's summary). */
        fun parse(text: String): List<BackgroundMinute> {
            val json = Json { ignoreUnknownKeys = true }
            return text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }
                .mapNotNull { runCatching { json.decodeFromString(BackgroundMinute.serializer(), it) }.getOrNull() }.toList()
        }
    }
}
