package com.jd.app.sensor

import com.jd.core.shared.ForensicIdentity
import com.jd.core.shared.RelayConfig
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/** ISSUE-DEC25.11-O324: the Sensor joins the relay once per real change of its ID or address, not per data store write. */
class RelayTargetsTest {

    @Test
    fun repeatedSettingsJoinOnce() = runBlocking {
        val targets = relayTargets(flowOf("S-A15", "S-A15"), flowOf(null, null, null)).toList()
        assertEquals(listOf("S-A15" to RelayConfig.resolve(null)), targets)
    }

    @Test
    fun aSensorWithoutAnIdNeverJoins() = runBlocking {
        val targets = relayTargets(flowOf(ForensicIdentity.PENDING_ID, "S-A15"), flowOf(null)).toList()
        assertEquals(listOf("S-A15" to RelayConfig.resolve(null)), targets)
    }

    @Test
    fun aNewAddressJoinsAgain() = runBlocking {
        val targets = relayTargets(flowOf("S-A15"), flowOf(null, null, "wss://other.example")).toList()
        assertEquals(
            listOf("S-A15" to RelayConfig.resolve(null), "S-A15" to RelayConfig.resolve("wss://other.example")),
            targets
        )
    }
}
