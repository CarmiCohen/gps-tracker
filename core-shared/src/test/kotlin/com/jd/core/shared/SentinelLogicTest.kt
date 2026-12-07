package com.jd.core.shared

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

/**
 * SentinelLogicTest: Ported from OLD MainAlarmLogicTest.
 * Validates core movement validation, jump detection, and geofence transitions.
 */
class SentinelLogicTest {

    // Nov23.12 (SIMP-NOV8.13-S1): the geofence test uses the apps' own rule, evaluateHomeZone.
    private val homeGeofence = GeofenceConfig(points = listOf(HomePoint(32.7940, 34.9896)), radiusMeters = 100.0, revision = 1L)

    @Test
    fun `Verify movement validation logic`() {
        val last = LocationUpdate(lat = 32.7940, lng = 34.9896, accuracy = 5f, timestamp = 1000L, speed = 14f)
        
        // 1. Valid movement: about 15 m in 1 s, the GPS measuring 14 m/s (50 km/h).
        val currentValid = LocationUpdate(lat = 32.7941, lng = 34.9897, accuracy = 5f, timestamp = 2000L, speed = 14f)
        val res1 = SentinelLogic.validateMovement(last, currentValid)
        assertEquals(SentinelLogic.SentinelStatus.VALID, res1.status)

        // 2. Outlier movement (Speed > 300km/h)
        val currentOutlier = LocationUpdate(lat = 33.0, lng = 35.0, timestamp = 2000L)
        val res2 = SentinelLogic.validateMovement(last, currentOutlier)
        assertEquals(SentinelLogic.SentinelStatus.OUTLIER, res2.status)
        assertTrue(res2.reason.contains("Speed Outlier"))
    }

    // Chapter 139.3, ISSUE-NOV7.17-O42: drift inside the GPS error radius is not a movement.
    @Test
    fun `Drift inside the GPS error radius of a still phone is valid`() {
        // The A15 lying still, 2026-11-07 20:10:54: 23 m in 1.6 s between fixes of 68 m and 59 m accuracy.
        val last = LocationUpdate(lat = 32.653092, lng = 35.301082, accuracy = 68f, timestamp = 10_000L)
        val current = LocationUpdate(lat = 32.653299, lng = 35.301082, accuracy = 59f, timestamp = 11_600L)

        val result = SentinelLogic.validateMovement(last, current)

        assertEquals(SentinelLogic.SentinelStatus.VALID, result.status)
        assertEquals("Within GPS error", result.reason)
    }

    @Test
    fun `A move beyond the GPS error radius is still judged and reported with its measurements`() {
        // About 111 m in 5 s with 14 m fixes, while the GPS measures the phone still.
        val last = LocationUpdate(lat = 32.653092, lng = 35.301082, accuracy = 14f, speed = 0f, timestamp = 10_000L)
        val current = LocationUpdate(lat = 32.654092, lng = 35.301082, accuracy = 14f, speed = 0f, timestamp = 15_000L)

        val result = SentinelLogic.validateMovement(last, current)

        assertEquals(SentinelLogic.SentinelStatus.JUMP, result.status)
        assertTrue(result.reason, result.reason.startsWith("Kinematic Violation: 22.2 m/s, 111 m in 5.0 s, accuracy 14 to 14 m"))
        assertTrue(result.reason, result.reason.endsWith("; GPS speed 0.0 m/s, reachable 59 m"))
    }

    // ISSUE-DEC6.4-O208: the same move by a car the GPS measures at 80 km/h is a movement, however smooth the ride.
    @Test
    fun `The same move at the speed the GPS measures is valid`() {
        val last = LocationUpdate(lat = 32.653092, lng = 35.301082, accuracy = 14f, speed = 22f, timestamp = 10_000L)
        val current = LocationUpdate(lat = 32.654092, lng = 35.301082, accuracy = 14f, speed = 22f, timestamp = 15_000L)

        assertEquals(SentinelLogic.SentinelStatus.VALID, SentinelLogic.validateMovement(last, current).status)
    }

    // ISSUE-DEC6.4-O208: without a measured speed only the speed limits judge a move.
    @Test
    fun `Without a measured speed a car's speed is valid and a faster move a jump`() {
        val last = LocationUpdate(lat = 32.653092, lng = 35.301082, accuracy = 14f, timestamp = 10_000L)
        val car = LocationUpdate(lat = 32.654092, lng = 35.301082, accuracy = 14f, timestamp = 15_000L) // 22 m/s
        val tooFast = LocationUpdate(lat = 32.656092, lng = 35.301082, accuracy = 14f, timestamp = 15_000L) // 67 m/s

        assertEquals(SentinelLogic.SentinelStatus.VALID, SentinelLogic.validateMovement(last, car).status)
        val result = SentinelLogic.validateMovement(last, tooFast)
        assertEquals(SentinelLogic.SentinelStatus.JUMP, result.status)
        assertTrue(result.reason, result.reason.startsWith("Speed Threshold Exceeded"))
    }

    @Test
    fun `Verify Geofence transition detection`() {
        val insideUpdate = LocationUpdate(lat = 32.7940, lng = 34.9896)
        val outsideUpdate = LocationUpdate(lat = 32.8000, lng = 35.0000)

        // Transition OUT
        val exitRes = SentinelLogic.evaluateHomeZone(
            outsideUpdate.lat, outsideUpdate.lng, outsideUpdate.accuracy, homeGeofence, SentinelLogic.GeofenceState.INSIDE
        )
        assertEquals(SentinelLogic.GeofenceTransition.EXIT, exitRes.transition)

        // Transition IN
        val enterRes = SentinelLogic.evaluateHomeZone(
            insideUpdate.lat, insideUpdate.lng, insideUpdate.accuracy, homeGeofence, SentinelLogic.GeofenceState.OUTSIDE
        )
        assertEquals(SentinelLogic.GeofenceTransition.ENTER, enterRes.transition)
    }
}
