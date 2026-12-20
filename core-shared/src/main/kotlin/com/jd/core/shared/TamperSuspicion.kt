package com.jd.core.shared

/**
 * One kind of tamper evidence and its points (ISSUE-NOV25.9-O140): each Sensor detection counts once per kind, also when
 * its alarm is silent; alerts the Sensor's cool-down held back count once when several are; the Sensor going offline
 * right after other evidence counts most. Home Points and GPS jumps do not count.
 */
enum class TamperEvidence(val labelKey: UserTextKey, val points: Int) {
    SIT(UserTextKey.EVIDENCE_SIT, 1),
    VIBRATION(UserTextKey.EVIDENCE_VIBRATION, 1),
    TILT(UserTextKey.EVIDENCE_TILT, 1),
    LIFT(UserTextKey.EVIDENCE_LIFT, 1),
    NOISE(UserTextKey.EVIDENCE_NOISE, 1),
    LIGHT(UserTextKey.EVIDENCE_LIGHT, 1),
    REPEATS(UserTextKey.EVIDENCE_REPEATS, 1),
    OFFLINE(UserTextKey.EVIDENCE_OFFLINE, 2);

    companion object {
        /** The evidence a telemetry row of [status] gives, or null. */
        fun ofStatus(status: String): TamperEvidence? = when (status) {
            SIT_ALERT_STATUS -> SIT
            VIBRATION_ALERT_STATUS -> VIBRATION
            TILT_ALERT_STATUS -> TILT
            LIFT_ALERT_STATUS -> LIFT
            ACOUSTIC_ALERT_STATUS -> NOISE
            LIGHT_ALERT_STATUS -> LIGHT
            else -> null
        }
    }
}

/** Evidence counts while it is younger than this. */
const val TAMPER_WINDOW_MS = 3 * 60_000L

/** Alerts held back by the Sensor's cool-down within the window that make [TamperEvidence.REPEATS]. */
const val TAMPER_REPEATS_FOR_EVIDENCE = 2

const val DEFAULT_TAMPER_SENSITIVITY = 0.5f

/** The score a suspicion must exceed: at the default two kinds, or one kind and the Sensor going offline. */
fun tamperLimitForSensitivity(sensitivity: Float): Int = when {
    sensitivity < 0.4f -> 2
    sensitivity < 0.8f -> 1
    else -> 0
}

fun tamperLimitLabel(sensitivity: Float): String = tamperLimitText(sensitivity).english().orEmpty()

/** The tamper score limit by key (ISSUE-NOV25.22-O152): `1 point`, `2 points`. */
fun tamperLimitText(sensitivity: Float): UserText =
    tamperLimitForSensitivity(sensitivity).let {
        if (it == 1) userText(UserTextKey.TAMPER_LIMIT_ONE_POINT) else userText(UserTextKey.TAMPER_LIMIT_POINTS, it)
    }

/** What raised or raised again a tamper suspicion, at [atMs] (Monitor time). */
data class TamperFinding(val atMs: Long, val evidence: List<TamperEvidence>) {
    /** `Tamper evidence within 3 min: sit, vibration`, by key (ISSUE-NOV25.22-O152). */
    val text: UserText get() =
        userText(UserTextKey.TAMPER_EVIDENCE, TAMPER_WINDOW_MS / 60_000, UserTextArg.list(evidence.map { UserTextArg.of(it.labelKey) }))
}

/**
 * The Monitor's tamper evidence of the last [TAMPER_WINDOW_MS] (ISSUE-NOV25.9-O140). One incident sounds once: a finding
 * comes when the score first exceeds the limit, and again only when it grows; the incident ends once the score is back
 * at the limit. Times are Monitor time.
 */
data class TamperWatch(
    val seenAtMs: Map<TamperEvidence, Long> = emptyMap(),
    val heldAtMs: List<Long> = emptyList(),
    val isOffline: Boolean = false,
    val incidentScore: Int? = null
) {
    /** A new row of [status], with [heldBack] alerts the Sensor's cool-down kept since the previous row. */
    fun onRow(status: String, heldBack: Int, atMs: Long): TamperWatch {
        val kind = TamperEvidence.ofStatus(status)
        return copy(
            seenAtMs = if (kind != null) seenAtMs + (kind to atMs) else seenAtMs,
            heldAtMs = if (heldBack > 0) heldAtMs + List(heldBack) { atMs } else heldAtMs
        )
    }

    /** The Sensor's link: going offline is recorded when it starts. */
    fun onLink(isOffline: Boolean, atMs: Long): TamperWatch = when {
        isOffline == this.isOffline -> this
        isOffline -> copy(isOffline = true, seenAtMs = seenAtMs + (TamperEvidence.OFFLINE to atMs))
        else -> copy(isOffline = false)
    }

    fun evidence(nowMs: Long): List<TamperEvidence> {
        val fresh = seenAtMs.filter { (kind, atMs) -> kind != TamperEvidence.OFFLINE && nowMs - atMs < TAMPER_WINDOW_MS }.toMutableMap()
        val held = heldAtMs.filter { nowMs - it < TAMPER_WINDOW_MS }
        if (held.size >= TAMPER_REPEATS_FOR_EVIDENCE) fresh[TamperEvidence.REPEATS] = held[TAMPER_REPEATS_FOR_EVIDENCE - 1]
        val offlineAtMs = seenAtMs[TamperEvidence.OFFLINE]?.takeIf { nowMs - it < TAMPER_WINDOW_MS }
        if (offlineAtMs != null && fresh.values.any { it <= offlineAtMs }) fresh[TamperEvidence.OFFLINE] = offlineAtMs
        return fresh.keys.sortedBy { it.ordinal }
    }

    fun score(nowMs: Long): Int = evidence(nowMs).sumOf { it.points }

    /** This watch at [nowMs], without expired evidence, and a finding when the incident starts or grows. */
    fun evaluate(nowMs: Long, limit: Int): Pair<TamperWatch, TamperFinding?> {
        val evidence = evidence(nowMs)
        val score = evidence.sumOf { it.points }
        val pruned = copy(
            seenAtMs = seenAtMs.filterValues { nowMs - it < TAMPER_WINDOW_MS },
            heldAtMs = heldAtMs.filter { nowMs - it < TAMPER_WINDOW_MS }
        )
        return when {
            score <= limit -> pruned.copy(incidentScore = null) to null
            incidentScore == null || score > incidentScore -> pruned.copy(incidentScore = score) to TamperFinding(nowMs, evidence)
            else -> pruned to null
        }
    }
}
