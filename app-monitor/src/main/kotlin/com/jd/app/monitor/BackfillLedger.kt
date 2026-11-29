package com.jd.app.monitor

import com.jd.core.shared.BackfillRequest

/** At most this many stored rows between two holes make them one request (SIMP-NOV22.8-S1). */
const val GAP_MERGE_BRIDGE_ROWS = 20L

/**
 * Joins holes, newest first, that at most [bridgeRows] stored rows separate, so a Sensor that sent one row per 10 s
 * while no Monitor watched costs one request, not one per row (SIMP-NOV22.8-S1). The bridging rows come again and
 * replace their stored copies.
 */
fun mergeNearGaps(gaps: List<SequenceGap>, bridgeRows: Long = GAP_MERGE_BRIDGE_ROWS): List<SequenceGap> {
    val merged = mutableListOf<SequenceGap>()
    for (gap in gaps) {
        val newer = merged.lastOrNull()
        if (newer != null && newer.firstMissing > gap.lastMissing && newer.firstMissing - gap.lastMissing - 1 <= bridgeRows) {
            merged[merged.lastIndex] = SequenceGap(gap.firstMissing, newer.lastMissing)
        } else {
            merged += gap
        }
    }
    return merged
}

/**
 * BackfillLedger: Decides which missing ranges to request (ISSUE-NOV6.3-O32).
 *
 * The trail table says what is missing; this class only remembers what was asked. Answered
 * ranges are not asked again, because a hole can be unfillable: the Sensor buffer overwrites
 * old rows, and a Sensor restart can skip sequence numbers. That memory ends with the process,
 * so each remaining hole costs one more request after a restart.
 *
 * Not thread safe: callers hold a lock.
 */
class BackfillLedger(
    private val maxActive: Int = MAX_ACTIVE_REQUESTS,
    private val timeoutMs: Long = REQUEST_TIMEOUT_MS
) {
    private class ActiveRequest(val request: BackfillRequest, var lastActivityMs: Long)

    private val active = mutableMapOf<String, ActiveRequest>()
    private val answered = mutableListOf<BackfillRequest>()

    /**
     * The rows of [gaps] the Sensor may still send: answered ranges are left out, as the Sensor no longer holds
     * them (ISSUE-NOV15.6-O100 part 2). Call after [gapsToRequest], which forgets answers whose hole is gone.
     */
    fun openRows(deviceId: String, gaps: List<SequenceGap>): Long =
        gaps.filterNot { gap -> answered.any { gap.isInside(it, deviceId) } }
            .sumOf { it.lastMissing - it.firstMissing + 1 }

    /**
     * Returns the gaps to request now, in the given order. The rest wait for a free slot. [merge] joins only the holes
     * not yet asked, so an answered or pending hole is never bridged into a new request (ISSUE-NOV29.33-O174).
     */
    fun gapsToRequest(
        deviceId: String,
        gaps: List<SequenceGap>,
        nowMs: Long,
        merge: (List<SequenceGap>) -> List<SequenceGap> = { it }
    ): List<SequenceGap> {
        active.values.removeAll { nowMs - it.lastActivityMs >= timeoutMs }
        answered.removeAll { request -> request.deviceId == deviceId && gaps.none { it.overlaps(request) } }

        val open = gaps.filterNot { gap ->
            answered.any { gap.isInside(it, deviceId) } || active.values.any { gap.isInside(it.request, deviceId) }
        }
        return merge(open).take(maxActive - active.size)
    }

    /** Whether a request for [deviceId] is still waiting for its answer (ISSUE-NOV27.1-O168). */
    fun isBackfilling(deviceId: String, nowMs: Long): Boolean =
        active.values.any { it.request.deviceId == deviceId && nowMs - it.lastActivityMs < timeoutMs }

    fun onRequestSent(request: BackfillRequest, nowMs: Long) {
        active[request.requestId] = ActiveRequest(request, nowMs)
    }

    /** A large range can outlast the timeout, so each chunk restarts it. */
    fun onChunkReceived(requestId: String, nowMs: Long) {
        active[requestId]?.lastActivityMs = nowMs
    }

    /** Returns the finished request, or null if it had already timed out. */
    fun onRequestComplete(requestId: String): BackfillRequest? =
        active.remove(requestId)?.request?.also { answered += it }

    private fun SequenceGap.isInside(request: BackfillRequest, deviceId: String) =
        request.deviceId == deviceId &&
            request.startSequenceId <= firstMissing && request.endSequenceId >= lastMissing

    private fun SequenceGap.overlaps(request: BackfillRequest) =
        firstMissing <= request.endSequenceId && lastMissing >= request.startSequenceId

    companion object {
        const val MAX_ACTIVE_REQUESTS = 10
        const val REQUEST_TIMEOUT_MS = 30_000L
    }
}
