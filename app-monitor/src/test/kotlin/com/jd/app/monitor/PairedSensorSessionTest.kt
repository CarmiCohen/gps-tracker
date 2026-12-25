package com.jd.app.monitor

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** ISSUE-DEC24.20-O312: the relay session follows the paired Sensor, also when the pairing changes while it runs. */
@OptIn(ExperimentalCoroutinesApi::class)
class PairedSensorSessionTest {

    @Test
    fun `another pairing ends the old session and starts the new one`() = runTest {
        val target = MutableStateFlow<String?>("SENSOR-A")
        val log = mutableListOf<String>()
        val job = launch {
            followPairedSensor(target, onLeft = { log += "left $it" }) { id ->
                log += "start $id"
                try { awaitCancellation() } catch (e: CancellationException) { log += "end $id"; throw e }
            }
        }
        runCurrent()
        assertEquals(listOf("start SENSOR-A"), log)

        target.value = "SENSOR-B" // A settings import of another Sensor.
        runCurrent()
        assertEquals(listOf("start SENSOR-A", "end SENSOR-A", "left SENSOR-A", "start SENSOR-B"), log)

        target.value = "SENSOR-B" // The same pairing again keeps its session.
        runCurrent()
        assertEquals(4, log.size)
        job.cancel()
    }

    @Test
    fun `no session while unpaired, and unpairing leaves the Sensor`() = runTest {
        val target = MutableStateFlow<String?>(null)
        val log = mutableListOf<String>()
        val job = launch {
            followPairedSensor(target, onLeft = { log += "left $it" }) { id ->
                log += "start $id"
                awaitCancellation()
            }
        }
        runCurrent()
        assertEquals(emptyList<String>(), log)

        target.value = "SENSOR-A"
        runCurrent()
        target.value = null
        runCurrent()
        assertEquals(listOf("start SENSOR-A", "left SENSOR-A"), log)
        job.cancel()
    }
}
