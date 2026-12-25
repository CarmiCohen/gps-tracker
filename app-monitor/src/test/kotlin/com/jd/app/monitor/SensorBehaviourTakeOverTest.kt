package com.jd.app.monitor

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.jd.core.shared.AlarmStyle
import com.jd.core.shared.AlertKind
import com.jd.core.shared.AlertSettings
import com.jd.core.shared.SeatPlacement
import com.jd.core.shared.SeatType
import com.jd.core.shared.SensorBehaviour
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * ISSUE-DEC23.20-O287: one shared detection set. A Monitor takes a newer set from the Sensor or another Monitor as its
 * Sensor part, under that set's revision; its siren, styles and volume stay its own; an older or equal set is refused.
 */
class SensorBehaviourTakeOverTest {

    @get:Rule val folder = TemporaryFolder()

    private fun store() = MonitorDataStore(PreferenceDataStoreFactory.create { folder.newFile("monitor.preferences_pb").also { it.delete() } })

    private val own = AlertSettings(
        sirenType = "Pulse",
        alarmVolume = 0.4f,
        useCustomVolume = true,
        globalMute = true,
        alarmStyles = mapOf(AlertKind.NOISE to AlarmStyle(sound = false))
    )

    @Test
    fun aNewerSetIsTakenAndTheMonitorsOwnPartsStay() = runBlocking {
        val store = store()
        store.saveAlertSettings(own, nowMs = 1_000L)
        val before = store.alertSettings.first()
        val car = SeatPlacement(id = 7L, name = "Driver", type = SeatType.CAR_SEAT)
        val shared = SensorBehaviour(
            tiltAlert = false, noiseAlert = false, noiseSensitivity = 0.9f, useMicrophone = false,
            placement = car, revision = before.sensorRevision + 100L
        )

        assertTrue(store.adoptSensorBehaviour(shared))

        val after = store.alertSettings.first()
        assertEquals("The Sensor part is the shared set, with its revision", shared, after.sensorBehaviour())
        assertEquals("Pulse", after.sirenType)
        assertEquals(0.4f, after.alarmVolume)
        assertTrue(after.useCustomVolume)
        assertTrue(after.globalMute)
        assertEquals(own.alarmStyles, after.alarmStyles)
        assertTrue("The shared placement joins this Monitor's list", after.seatPlacements.any { it == car })
    }

    @Test
    fun anOlderOrEqualSetIsRefused() = runBlocking {
        val store = store()
        store.saveAlertSettings(own.copy(tiltAlert = false), nowMs = 5_000L)
        val before = store.alertSettings.first()

        assertFalse(store.adoptSensorBehaviour(SensorBehaviour(revision = before.sensorRevision - 1L)))
        assertFalse(store.adoptSensorBehaviour(SensorBehaviour(revision = before.sensorRevision)))

        assertEquals(before, store.alertSettings.first())
    }

    @Test
    fun anEditAfterTheTakeOverGetsANewerRevision() = runBlocking {
        val store = store()
        val shared = SensorBehaviour(lightAlert = false, revision = 9_000L)
        store.adoptSensorBehaviour(shared)

        // Saving a draft older than the take-over still stamps past the shared revision, so the Sensor takes the edit.
        store.saveAlertSettings(store.alertSettings.first().copy(lightAlert = true), nowMs = 2_000L)

        val after = store.alertSettings.first()
        assertTrue(after.lightAlert)
        assertTrue(after.sensorRevision > shared.revision)
    }
}
