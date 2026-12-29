package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Chapter 188 (ISSUE-NOV10.8-O83): the Sensor's switches and limits are set on the Monitor. A change to them gets a new
 * revision, so the Sensor takes it; a change to the Monitor's own alarms does not; a switched-off kind sends no alert.
 */
class SensorBehaviourTest {

    @Test
    fun `the Monitor's switches and sliders make the Sensor's settings`() {
        val settings = AlertSettings(
            tiltAlert = false, tamperAlert = true, acousticAlert = false, liftAlert = true,
            tiltSensitivity = 0.3f, vibrationSensitivity = 0.7f, noiseSensitivity = 0.9f, sitAlert = false, sensorRevision = 42L
        )
        assertEquals(
            SensorBehaviour(
                tiltAlert = false, vibrationAlert = true, noiseAlert = false, liftAlert = true,
                tiltSensitivity = 0.3f, vibrationSensitivity = 0.7f, noiseSensitivity = 0.9f, sitAlert = false, revision = 42L
            ),
            settings.sensorBehaviour()
        )
    }

    @Test
    fun `a change to the Sensor's part gets a new revision, other changes keep it`() {
        val stored = AlertSettings(sensorRevision = 1_000L)
        assertEquals(5_000L, stored.copy(tiltSensitivity = 0.9f).revisedAfter(stored, nowMs = 5_000L).sensorRevision)
        assertEquals(5_000L, stored.copy(acousticAlert = false).revisedAfter(stored, nowMs = 5_000L).sensorRevision)
        assertEquals(
            "A Monitor-only alarm switch is not sent again",
            1_000L, stored.copy(lowBattery = false, globalMute = true).revisedAfter(stored, nowMs = 5_000L).sensorRevision
        )
        assertEquals(
            "A clock that went back still gives a newer revision",
            1_001L, stored.copy(liftAlert = false).revisedAfter(stored, nowMs = 10L).sensorRevision
        )
        assertEquals("The sit switch is the Sensor's", 5_000L, stored.copy(sitAlert = false).revisedAfter(stored, nowMs = 5_000L).sensorRevision)
        assertEquals(
            "A stale revision in the edited copy is replaced by the stored one",
            1_000L, stored.copy(sensorRevision = 3L).revisedAfter(stored, nowMs = 5_000L).sensorRevision
        )
    }

    /** ISSUE-DEC23.20-O287: one shared detection set; the siren, the styles and the volume stay the Monitor's. */
    @Test
    fun `a Monitor takes the shared set as its Sensor part under the set's revision`() {
        val sofa = SeatPlacement(id = 7L, name = "Sofa", type = SeatType.SOFA)
        val shared = SensorBehaviour(
            tiltAlert = false, vibrationAlert = false, noiseAlert = false, liftAlert = false, lightAlert = false, sitAlert = false,
            tiltSensitivity = 0.2f, vibrationSensitivity = 0.3f, noiseSensitivity = 0.4f, lightSensitivity = 0.6f,
            useMicrophone = false, placement = sofa, trafficPlan = TrafficPlan(limitMb = 900), revision = 9_000L
        )
        val own = AlertSettings(
            globalMute = true, alarmVolume = 0.3f, useCustomVolume = true, sirenType = "Beep", lowBattery = false,
            alarmStyles = mapOf(AlertKind.TILT to AlarmStyle(sound = false)), sensorRevision = 1_000L
        )

        val taken = own.adopting(shared)
        assertEquals("The Sensor part is the shared set, revision too", shared, taken.sensorBehaviour())
        assertEquals(listOf(DEFAULT_SEAT_PLACEMENT, sofa), taken.seatPlacements)
        assertEquals(
            "The Monitor's own settings stay",
            own.copy(sensorRevision = 0L), taken.copy(
                tiltAlert = true, tamperAlert = true, acousticAlert = true, liftAlert = true, lightAlert = true, sitAlert = true,
                tiltSensitivity = own.tiltSensitivity, vibrationSensitivity = own.vibrationSensitivity,
                noiseSensitivity = own.noiseSensitivity, lightSensitivity = own.lightSensitivity, useMicrophone = true,
                seatPlacements = own.seatPlacements, activePlacementId = own.activePlacementId, trafficPlan = own.trafficPlan,
                sensorRevision = 0L
            )
        )
        assertEquals("Taking it is no edit of its own: no new revision", 9_000L, taken.revisedAfter(taken, nowMs = 20_000L).sensorRevision)

        val renamed = taken.adopting(shared.copy(placement = sofa.copy(name = "Couch"), revision = 9_001L))
        assertEquals("A known placement is updated, not added", listOf(DEFAULT_SEAT_PLACEMENT, sofa.copy(name = "Couch")), renamed.seatPlacements)
    }

    @Test
    fun `only a newer detection set replaces one`() {
        val older = SensorBehaviour(revision = 5L)
        assertTrue(SensorBehaviour(revision = 6L).supersedes(older))
        assertFalse("An older set never replaces a newer one", older.supersedes(SensorBehaviour(revision = 6L)))
        assertFalse("The same revision: no reply, no loop", older.supersedes(older.copy(tiltAlert = false)))
    }

    @Test
    fun `a switched-off kind sends no alert, other rows always pass`() {
        val behaviour = SensorBehaviour(tiltAlert = false, vibrationAlert = false, noiseAlert = false, liftAlert = false, sitAlert = false)
        listOf(RowStatus.TILT_ALERT, RowStatus.VIBRATION_ALERT, RowStatus.ACOUSTIC_ALERT, RowStatus.LIFT_ALERT, RowStatus.SIT_ALERT).forEach {
            assertFalse(it.code, behaviour.allows(it))
            assertTrue(it.code, SensorBehaviour().allows(it))
        }
        assertTrue(behaviour.allows(RowStatus.GEOFENCE_BREACH))
        assertTrue(behaviour.allows(RowStatus.VALID))
    }

    @Test
    fun `the noise slider sets the jump over the background, 30 dB in the middle`() {
        assertEquals(45.0, noiseJumpForSensitivity(0.1f), 1e-6)
        assertEquals(ACOUSTIC_JUMP_DB, noiseJumpForSensitivity(DEFAULT_NOISE_SENSITIVITY), 1e-6)
        assertEquals(15.0, noiseJumpForSensitivity(1.0f), 1e-6)
        assertEquals("Out of range is clamped", 45.0, noiseJumpForSensitivity(0f), 1e-6)
        assertEquals("30 dB", noiseLimitLabel(0.5f))
    }

    @Test
    fun `a slider change applies to a listening detector at once`() {
        val detector = AcousticDetector(warmUpMs = 0L)
        detector.onLevel(-70.0, 0L) // Quiet enough that the O181 ceiling (-40 dBFS) does not apply.
        assertFalse("20 dB is below the default 30 dB jump", detector.onLevel(-50.0, 100L))
        detector.jumpDb = 15.0
        // Loud for ACOUSTIC_CONFIRM_MS (ISSUE-NOV17.10-O111, 2 s since ISSUE-NOV17.12-O112): the last loud frame alerts.
        val frames = ACOUSTIC_CONFIRM_MS / ACOUSTIC_FRAME_MS
        val alerts = (2L until 2L + frames).map { it * ACOUSTIC_FRAME_MS }.filter { detector.onLevel(-50.0, it) }
        assertEquals(listOf((1L + frames) * ACOUSTIC_FRAME_MS), alerts)
    }
}
