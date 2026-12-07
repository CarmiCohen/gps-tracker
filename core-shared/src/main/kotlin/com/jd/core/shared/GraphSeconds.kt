package com.jd.core.shared

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The Graphs' short periods (ISSUE-NOV30.1-O180): the Sensor samples noise and light each second, so a sound of a few
 * seconds shows in the 1 min and 6 min periods. The samples are [GraphSample]s of the same fields, each covering the
 * second before its time, kept [RETENTION_MS] in memory only: on the Sensor its own, on a Monitor the copy it asked for
 * while its Graphs show a short period.
 */
class SecondHistory {
    private val _samples = MutableStateFlow<List<GraphSample>>(emptyList())

    /** The samples of the last [RETENTION_MS] before the newest, oldest first. */
    val samples: StateFlow<List<GraphSample>> = _samples.asStateFlow()

    /** The newest sample's time, or 0 without one. */
    val newestTimeMs: Long get() = _samples.value.lastOrNull()?.timeMs ?: 0L

    /** Adds [received] samples; a second already kept is skipped. */
    @Synchronized
    fun add(received: List<GraphSample>) {
        if (received.isEmpty()) return
        // The kept samples last, so they win over a second received again.
        val all = (received + _samples.value).associateBy { it.timeMs }.values.sortedBy { it.timeMs }
        val newestMs = all.last().timeMs
        _samples.value = all.filter { it.timeMs > newestMs - RETENTION_MS }
    }

    fun add(sample: GraphSample) = add(listOf(sample))

    @Synchronized
    fun clear() {
        _samples.value = emptyList()
    }

    companion object {
        /** The longest short period. */
        const val RETENTION_MS = 6 * 60_000L
    }
}

/** The Sensor samples noise and light this often for the short periods. */
const val GRAPH_SECOND_INTERVAL_MS = 1_000L

/** While a Monitor's Graphs show a short period it asks the Sensor for its newer seconds this often. */
const val GRAPH_SECONDS_REQUEST_INTERVAL_MS = 5_000L
