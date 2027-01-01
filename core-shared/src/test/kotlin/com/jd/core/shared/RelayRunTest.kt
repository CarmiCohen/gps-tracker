package com.jd.core.shared

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** ISSUE-JAN1.7-O387: a reconnect tells by the relay's start time whether the relay restarted or kept running. */
@OptIn(ExperimentalCoroutinesApi::class)
class RelayRunTest {
    private val links = MutableStateFlow(LinkStats())
    private val runs = MutableStateFlow<RelayRun?>(null)

    private fun link(connected: Boolean, atMs: Long) {
        links.value = links.value.afterLink(connected, atMs)
    }

    @Test
    fun `the run before the drop against the one after it`() {
        assertEquals(RelayRunChange.RESTARTED, relayRunChange(1_000L, 2_000L))
        assertEquals(RelayRunChange.KEPT_RUNNING, relayRunChange(1_000L, 1_000L))
        assertEquals(RelayRunChange.UNKNOWN, relayRunChange(null, 2_000L))
        assertEquals(RelayRunChange.UNKNOWN, relayRunChange(1_000L, null))
    }

    @Test
    fun `a restart and a kept run are told, the first connection is plain`() = runTest {
        val seen = mutableListOf<RelayLinkChange>()
        val job = launch { relayLinkChanges(links, runs).toList(seen) }
        runCurrent()
        link(true, 1_000L); runs.value = RelayRun(500L, 1_100L); runCurrent()
        link(false, 2_000L); runCurrent()
        link(true, 16_000L); runs.value = RelayRun(15_000L, 16_200L); runCurrent()
        link(false, 20_000L); runCurrent()
        // A stalled link answering again on its socket re-hears the same run.
        link(true, 22_000L); runs.value = RelayRun(15_000L, 22_100L); runCurrent()
        job.cancel()
        assertEquals(
            listOf(
                RelayLinkChange(true, 1_000L, RelayRunChange.UNKNOWN),
                RelayLinkChange(false, 2_000L),
                RelayLinkChange(true, 16_000L, RelayRunChange.RESTARTED),
                RelayLinkChange(false, 20_000L),
                RelayLinkChange(true, 22_000L, RelayRunChange.KEPT_RUNNING)
            ),
            seen
        )
    }

    @Test
    fun `a relay that tells no start, or a run heard only before the drop, leaves the cause unknown`() = runTest {
        val seen = mutableListOf<RelayLinkChange>()
        val job = launch { relayLinkChanges(links, runs).toList(seen) }
        runCurrent()
        runs.value = RelayRun(500L, 1_100L)
        link(true, 1_000L); runCurrent()
        link(false, 2_000L); runCurrent()
        link(true, 16_000L); runCurrent()
        assertEquals("still waiting for the relay's start", 2, seen.size)
        advanceTimeBy(RELAY_RUN_WAIT_MS + 1); runCurrent()
        job.cancel()
        assertEquals(RelayLinkChange(true, 16_000L, RelayRunChange.UNKNOWN), seen.last())
    }

    @Test
    fun `the Events text tells the cause where it is known`() {
        assertEquals(UserTextKey.RELAY_CONNECTION_LOST.name, RelayLinkChange(false, 0L).text().key)
        assertEquals(UserTextKey.RELAY_CONNECTED.name, RelayLinkChange(true, 0L).text().key)
        assertEquals(UserTextKey.RELAY_CONNECTED_RESTARTED.name, RelayLinkChange(true, 0L, RelayRunChange.RESTARTED).text().key)
        assertEquals(UserTextKey.RELAY_CONNECTED_KEPT_RUNNING.name, RelayLinkChange(true, 0L, RelayRunChange.KEPT_RUNNING).text().key)
    }
}
