package com.jd.core.shared

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The relay's run as this phone last heard it (ISSUE-JAN1.7-O387): [startedAtMs] the relay's start time, told at each
 * join, [heardAtMs] when this phone heard it, or last heard the same run answer on the same link.
 */
data class RelayRun(val startedAtMs: Long, val heardAtMs: Long)

/** What a reconnect found of the relay's run (ISSUE-JAN1.7-O387). */
enum class RelayRunChange { RESTARTED, KEPT_RUNNING, UNKNOWN }

/** The run [after] a reconnect against the one [before] the drop; unknown when either was not told. */
fun relayRunChange(before: Long?, after: Long?): RelayRunChange = when {
    before == null || after == null -> RelayRunChange.UNKNOWN
    before == after -> RelayRunChange.KEPT_RUNNING
    else -> RelayRunChange.RESTARTED
}

/** A reconnect waits at most this long for the relay's start time; its join answers within a second. */
const val RELAY_RUN_WAIT_MS = 5_000L

/** One change of the relay link at [atMs]; for a reconnect, [run] tells whether the relay restarted meanwhile. */
data class RelayLinkChange(val isConnected: Boolean, val atMs: Long, val run: RelayRunChange = RelayRunChange.UNKNOWN)

/**
 * Each change of the relay link, as [linkStateChanges] gives it, with the cause of a reconnect (ISSUE-JAN1.7-O387): the
 * run heard before the drop against the first run heard after the link came back, waited for up to [waitMs]. A relay
 * that tells no start time (before v6.062) gives [RelayRunChange.UNKNOWN], as does the first connection.
 */
fun relayLinkChanges(
    links: Flow<LinkStats>,
    runs: StateFlow<RelayRun?>,
    waitMs: Long = RELAY_RUN_WAIT_MS
): Flow<RelayLinkChange> = flow {
    var runBefore: Long? = null
    links.linkStateChanges().collect { link ->
        if (!link.isConnected) {
            runBefore = runs.value?.startedAtMs
            emit(RelayLinkChange(false, link.changedAtMs))
            return@collect
        }
        val after = withTimeoutOrNull(waitMs) { runs.first { it != null && it.heardAtMs >= link.changedAtMs } }
        emit(RelayLinkChange(true, link.changedAtMs, relayRunChange(runBefore, after?.startedAtMs)))
        runBefore = null
    }
}

/** The Events text of a relay link change: a reconnect tells its cause where it is known. */
fun RelayLinkChange.text(): UserText = when {
    !isConnected -> userText(UserTextKey.RELAY_CONNECTION_LOST)
    run == RelayRunChange.RESTARTED -> userText(UserTextKey.RELAY_CONNECTED_RESTARTED)
    run == RelayRunChange.KEPT_RUNNING -> userText(UserTextKey.RELAY_CONNECTED_KEPT_RUNNING)
    else -> userText(UserTextKey.RELAY_CONNECTED)
}
