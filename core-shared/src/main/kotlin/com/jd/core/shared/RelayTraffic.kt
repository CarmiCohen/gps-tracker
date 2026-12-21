package com.jd.core.shared

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/**
 * The relay traffic meter (ISSUE-NOV27.1-O166): the relay counts the bytes it receives and sends since it started and
 * reports the totals to the Sensor, which keeps the month, as the free host wipes the relay's memory on each restart.
 */

/** The Monitor's plan for the meter: the host's monthly limit, the day the month starts again and the alert levels. */
@Serializable
data class TrafficPlan(
    val limitMb: Int = DEFAULT_TRAFFIC_LIMIT_MB,
    val resetDay: Int = 1,
    val warnPercent: Int = 70,
    val alarmPercent: Int = 90
) {
    val limitBytes: Long get() = limitMb.toLong() * BYTES_PER_MB

    /** A limit above 0, a day of the month, and the warning below the alarm, both within 1 to 100%. */
    val isValid: Boolean get() = limitMb > 0 && resetDay in 1..31 && warnPercent in 1 until alarmPercent && alarmPercent <= 100
}

/** Render's free plan: 5 GB a month. */
const val DEFAULT_TRAFFIC_LIMIT_MB = 5 * 1024
const val BYTES_PER_MB = 1024L * 1024L

/** The relay's totals since [startedAtMs], its start: bytes in and out, and in plus out per message kind. */
@Serializable
data class RelayTrafficReport(
    val startedAtMs: Long,
    val inBytes: Long,
    val outBytes: Long,
    val kinds: Map<String, Long> = emptyMap()
) {
    val totalBytes: Long get() = inBytes + outBytes
}

/**
 * The Sensor's month: [bytes] since [periodStartMs], the sum of the relay runs, and the newest totals of the current run
 * ([runStartedAtMs], [runBytes], [runKinds]), so the next report adds only what is new. [warned] and [alarmed] keep each
 * alert to once a month. [limitBytes] is the plan's limit when last counted, for the Monitor's Info.
 */
@Serializable
data class RelayTrafficMonth(
    val periodStartMs: Long = 0L,
    val bytes: Long = 0L,
    val kinds: Map<String, Long> = emptyMap(),
    val runStartedAtMs: Long = 0L,
    val runBytes: Long = 0L,
    val runKinds: Map<String, Long> = emptyMap(),
    val warned: Boolean = false,
    val alarmed: Boolean = false,
    val limitBytes: Long = 0L,
    val updatedAtMs: Long = 0L
) {
    val percent: Int get() = if (limitBytes <= 0L) 0 else (bytes * 100 / limitBytes).toInt()

    /**
     * This month after [report] at [nowMs], and the alert level it newly crossed, if any. A new month starts at the
     * plan's reset day, counting from the current run's totals; a report of another run (the relay restarted) counts
     * whole, as does one whose totals fell (the same start time cannot fall, so it is a new run too).
     */
    fun after(report: RelayTrafficReport, plan: TrafficPlan, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): TrafficStep {
        val period = trafficPeriodStart(nowMs, plan.resetDay, zone)
        val base = if (period == periodStartMs) this else
            RelayTrafficMonth(periodStartMs = period, runStartedAtMs = runStartedAtMs, runBytes = runBytes, runKinds = runKinds)
        val sameRun = report.startedAtMs == base.runStartedAtMs && report.totalBytes >= base.runBytes
        val delta = if (sameRun) report.totalBytes - base.runBytes else report.totalBytes
        val kindDeltas = report.kinds.mapValues { (kind, total) ->
            if (sameRun) (total - (base.runKinds[kind] ?: 0L)).coerceAtLeast(0L) else total
        }
        val counted = base.copy(
            bytes = base.bytes + delta,
            kinds = (base.kinds.keys + kindDeltas.keys).associateWith { (base.kinds[it] ?: 0L) + (kindDeltas[it] ?: 0L) },
            runStartedAtMs = report.startedAtMs,
            runBytes = report.totalBytes,
            runKinds = report.kinds,
            limitBytes = plan.limitBytes,
            updatedAtMs = nowMs
        )
        val percent = counted.percent
        return when {
            !counted.alarmed && percent >= plan.alarmPercent ->
                TrafficStep(counted.copy(warned = true, alarmed = true), EventLevel.ALARM)
            !counted.warned && percent >= plan.warnPercent -> TrafficStep(counted.copy(warned = true), EventLevel.WARNING)
            else -> TrafficStep(counted, null)
        }
    }

    /** `Relay traffic this month: 31 GB of 100 GB (31%)`. */
    fun summary(): UserText = userText(UserTextKey.RELAY_TRAFFIC_MONTH, formatTrafficBytes(bytes), formatTrafficBytes(limitBytes), percent)

    /** The [count] heaviest message kinds, heaviest first. */
    fun heaviestKinds(count: Int = 3): List<Pair<String, Long>> =
        kinds.entries.sortedByDescending { it.value }.take(count).map { it.key to it.value }
}

/** One step of [RelayTrafficMonth.after]: the new month, and the alert level newly crossed or null. */
data class TrafficStep(val month: RelayTrafficMonth, val crossed: EventLevel?)

/** The start (local midnight) of the traffic month holding [nowMs]: the latest [resetDay] not after it, kept within each month's days. */
fun trafficPeriodStart(nowMs: Long, resetDay: Int, zone: ZoneId = ZoneId.systemDefault()): Long {
    val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
    fun resetIn(month: LocalDate): LocalDate = month.withDayOfMonth(resetDay.coerceIn(1, month.lengthOfMonth()))
    val thisMonth = resetIn(today.withDayOfMonth(1))
    val start = if (!today.isBefore(thisMonth)) thisMonth else resetIn(today.withDayOfMonth(1).minusMonths(1))
    return start.atStartOfDay(zone).toInstant().toEpochMilli()
}

/** Bytes as `850 KB`, `46 MB` or `4.6 GB`. */
fun formatTrafficBytes(bytes: Long): String = when {
    bytes < BYTES_PER_MB -> "${bytes / 1024} KB"
    bytes < 1024 * BYTES_PER_MB -> "${bytes / BYTES_PER_MB} MB"
    else -> String.format(Locale.US, "%.1f GB", bytes.toDouble() / (1024 * BYTES_PER_MB))
}
