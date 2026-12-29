package com.jd.app.sensor

import com.jd.core.shared.GeofenceConfig
import com.jd.core.shared.HomePoint
import com.jd.core.shared.LocationUpdate
import com.jd.core.shared.RowStatus
import com.jd.core.shared.SensorBehaviour
import com.jd.core.shared.SettingsFileException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/**
 * Chapter 194.2 (ISSUE-NOV10.8-O80, ISSUE-NOV5.2-O16): the Sensor's settings file keeps its ID, relay and the Monitor's
 * settings across a reinstall, and the imported Sensor continues its sequence numbers above any the Monitor holds.
 */
class SensorSettingsFileTest {

    private val file = SensorSettingsFile(
        exportedAtMs = 1_000_000L,
        appVersion = "Nov16.1",
        sensorId = "T",
        relayUrl = "wss://relay.example",
        behaviour = SensorBehaviour(noiseAlert = false, tiltSensitivity = 0.7f, revision = 12L),
        geofence = GeofenceConfig(listOf(HomePoint(32.1, 34.8)), radiusMeters = 150.0, revision = 11L),
        nextSequenceId = 500_000L
    )

    @Test
    fun everyFieldSurvivesTheFile() {
        val bytes = ByteArrayOutputStream().also { writeSensorSettings(file, it) }.toByteArray()
        assertEquals(file, readSensorSettings(ByteArrayInputStream(bytes)))
    }

    @Test
    fun importedAtOnceTheNumberingContinuesAboveTheExportedNumber() {
        assertEquals(500_000L + SEQUENCE_FLOOR_MARGIN, file.sequenceFloor(nowMs = file.exportedAtMs))
    }

    @Test
    fun theFloorCoversEveryRowTheOldSensorCouldHaveSentSinceTheExport() {
        val oneHourLater = file.exportedAtMs + 3_600_000L
        // At most one row per 100 ms: 36,000 numbers in an hour.
        assertEquals(500_000L + 36_000L + SEQUENCE_FLOOR_MARGIN, file.sequenceFloor(oneHourLater))
    }

    @Test
    fun aClockBehindTheExportAddsNothing() {
        assertEquals(500_000L + SEQUENCE_FLOOR_MARGIN, file.sequenceFloor(nowMs = file.exportedAtMs - 60_000L))
    }

    @Test
    fun withoutANumberNoFloorIsSet() {
        assertNull(file.copy(nextSequenceId = null).sequenceFloor(file.exportedAtMs))
        assertNull(file.copy(nextSequenceId = 0L).sequenceFloor(file.exportedAtMs))
    }

    /** ISSUE-DEC27.6-O343: the stored rows go into the file oldest first, with their satellites, and come back from it. */
    @Test
    fun theHistoryRowsSurviveTheFileOldestFirst() {
        val newer = LocationUpdate(lat = 32.2, lng = 34.9, accuracy = 1f, speed = 0.5f, timestamp = 2_000L, sequenceId = 8L,
            status = RowStatus.JUMP, satsUsed = 21, satsInView = 30, meanCn0DbHz = 31.5f, vibrationG = 0.2f)
        val older = LocationUpdate(lat = 32.1, lng = 34.8, accuracy = 3f, timestamp = 1_000L, sequenceId = 7L, satsUsed = 18, satsInView = 28)
        val history = sensorHistory(listOf(newer, older))
        assertEquals(listOf(7L, 8L), history.map { it.sequenceId })
        assertEquals(SensorHistoryRow(2_000L, 8L, 32.2, 34.9, 1f, 0.5f, "JUMP", 21, 30, 31.5f, 0.2f), history[1])
        assertEquals(-1f, history[0].speed)
        assertNull(history[0].meanCn0DbHz)

        val withHistory = file.copy(history = history)
        val bytes = ByteArrayOutputStream().also { writeSensorSettings(withHistory, it) }.toByteArray()
        assertEquals(withHistory, readSensorSettings(ByteArrayInputStream(bytes)))
    }

    @Test
    fun aMonitorFileOrAFileWithoutFormatIsRefused() {
        for (json in listOf("""{"format":"GPS Monitor settings","formatVersion":1,"trackerId":"T"}""", """{"sensorId":"T"}""")) {
            try {
                readSensorSettings(json.byteInputStream())
                fail("Read: $json")
            } catch (e: SettingsFileException) {
                assertEquals("Not a $SENSOR_SETTINGS_FORMAT file", e.message)
            }
        }
    }
}
