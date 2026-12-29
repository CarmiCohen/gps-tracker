package com.jd.core.network

import com.jd.core.shared.LocationUpdate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** SIMP-NOV22.8-S2: the Monitor's view message and the paced rows' mark. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class MonitorViewWireTest {

    @Test
    fun theViewTravelsWithTheMonitorsId() {
        val payload = SettingsWire.fromMonitor(MonitorViewWire.encode("T", isForeground = true), "M1")
        val message = SettingsWire.decode(payload)
        assertEquals(SettingsMessage.View(true), message)
        assertEquals("M1", SettingsWire.monitorIdOf(payload, message))
        assertEquals(SettingsMessage.View(false), SettingsWire.decode(MonitorViewWire.encode("T", isForeground = false)))
    }

    @Test
    fun aViewWithoutItsFlagIsIgnored() {
        assertNull(SettingsWire.decode(org.json.JSONObject().put("id", "T").put("type", MonitorViewWire.TYPE)))
    }

    @Test
    fun thePacedMarkTravelsOnLiveRowsOnly() {
        val row = LocationUpdate(deviceId = "T", sequenceId = 110L, pacedFromSeq = 100L)
        assertEquals(100L, LocationRowWire.decode(LocationRowWire.encode(row, "T", live = true)).pacedFromSeq)
        assertNull(LocationRowWire.decode(LocationRowWire.encode(row, "T", live = false)).pacedFromSeq)
        assertNull(LocationRowWire.decode(LocationRowWire.encode(row.copy(pacedFromSeq = null), "T", live = true)).pacedFromSeq)
    }

    @Test
    fun viewsGoAtEachChangeAndConnectionAndEveryRefresh() = runTest {
        val foreground = MutableStateFlow(false)
        val connected = MutableStateFlow(false)
        val sent = mutableListOf<Boolean>()
        val job = launch { monitorViewReports(foreground, connected, refreshMs = 30_000L).collect { sent += it } }
        runCurrent()
        assertEquals("Nothing while disconnected", emptyList<Boolean>(), sent)

        connected.value = true
        runCurrent()
        assertEquals(listOf(false), sent)

        foreground.value = true
        runCurrent()
        assertEquals(listOf(false, true), sent)

        advanceTimeBy(30_001L)
        assertEquals("Refreshed", listOf(false, true, true), sent)

        connected.value = false
        runCurrent()
        advanceTimeBy(60_000L)
        assertEquals("No refresh while disconnected", listOf(false, true, true), sent)

        connected.value = true
        runCurrent()
        assertEquals("Again on reconnecting", listOf(false, true, true, true), sent)
        job.cancel()
    }
}
