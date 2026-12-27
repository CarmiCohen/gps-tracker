package com.jd.app.sensor

import com.jd.core.shared.SentinelLogic
import com.jd.core.shared.SentinelLogic.SentinelStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Verifies Chapter 139.2: the Sensor checks movement once per new fix, timed by the fixes (ISSUE-NOV7.17-O42). */
class MovementCheckTest {

    private val second = 1_000_000_000L // elapsedRealtimeNanos

    // The two A15 fixes behind the false "OUTLIER - Speed Outlier: 346 m/s" of 2026-11-07 19:46:12 (about 34.5 m apart).
    private fun networkFix(atNanos: Long) = fixForMovementCheck(32.652890, 35.301359, 82.5f, 0f, atNanos)
    private fun gpsFix(atNanos: Long) = fixForMovementCheck(32.653092, 35.301082, 14.3f, 0f, atNanos)

    @Test
    fun theFirstFixIsValid() {
        assertEquals(SentinelStatus.VALID, MovementCheck().check(gpsFix(10 * second))?.status)
    }

    @Test
    fun aFixSentAgainOnTheNextTicksIsNotCheckedAgain() {
        val check = MovementCheck()
        check.check(gpsFix(10 * second))

        assertNull(check.check(gpsFix(10 * second)))
        assertNull(check.check(networkFix(9 * second)))
    }

    @Test
    fun theCoarseToGpsCorrectionSeenOnTheA15IsValid() {
        val check = MovementCheck()
        check.check(networkFix(10 * second))

        // One second is the shortest fix interval the Sensor requests (setMinUpdateIntervalMillis(1000));
        // the 34.5 m lie inside the 82.5 m error of the network fix.
        assertEquals(SentinelStatus.VALID, check.check(gpsFix(11 * second))?.status)
    }

    @Test
    fun timingByTheFixesKeepsAStillPhoneValid() {
        val check = MovementCheck()
        check.check(gpsFix(10 * second))
        // About 6 m of drift (0.00005 degrees of latitude) between two fixes 5 s apart is 1.1 m/s, not a jump.
        val drifted = fixForMovementCheck(32.653142, 35.301082, 14.3f, 0f, 15 * second)

        assertEquals(SentinelStatus.VALID, check.check(drifted)?.status)
    }

    @Test
    fun aRealJumpBetweenFixesIsStillReported() {
        val check = MovementCheck()
        check.check(gpsFix(10 * second))
        // About 1.1 km in 5 s is 222 m/s.
        val far = fixForMovementCheck(32.663092, 35.301082, 14.3f, 0f, 15 * second)

        assertEquals(SentinelStatus.OUTLIER, check.check(far)?.status)
    }

    @Test
    fun theCellFixAfterAGpsLossSeenOnTheA15IsNotJudged() {
        // ISSUE-NOV7.19-O43, A15 2026-11-07 20:38: location off for 30 s on a still phone, then a cell fix 3352 m off at
        // 700 m accuracy (reported JUMP 97.5 m/s), then a GPS fix back home (reported OUTLIER 488 m/s).
        val check = MovementCheck()
        check.check(gpsFix(10 * second))
        val cellFix = fixForMovementCheck(32.683092, 35.301082, 700f, 0f, 44 * second)

        assertNull("A cell fix cannot tell a movement", check.check(cellFix))
        assertEquals(
            "The GPS fix after it is compared with the last usable fix",
            SentinelStatus.VALID,
            check.check(gpsFix(50 * second))?.status
        )
    }

    @Test
    fun aFixWithoutAccuracyIsNotJudged() {
        val check = MovementCheck()
        assertNull(check.check(fixForMovementCheck(32.65, 35.30, 0f, 0f, 10 * second)))
        assertEquals(SentinelStatus.VALID, check.check(gpsFix(11 * second))?.status)
    }

    @Test
    fun aRealJumpAcrossAGpsLossIsStillReported() {
        val check = MovementCheck()
        check.check(gpsFix(10 * second))
        check.check(fixForMovementCheck(32.683092, 35.301082, 700f, 0f, 44 * second))
        // About 11 km (0.1 degrees of latitude) in 40 s is 278 m/s.
        val far = fixForMovementCheck(32.753092, 35.301082, 14.3f, 0f, 50 * second)

        assertEquals(SentinelStatus.OUTLIER, check.check(far)?.status)
    }

    @Test
    fun theFixTimeComesFromTheMonotonicClockInMilliseconds() {
        assertEquals(12_345L, fixForMovementCheck(1.0, 2.0, 3f, 4f, 12_345_000_000L).timestamp)
    }

    // ISSUE-DEC6.4-O208: the A15 in a car, 2026-12-04 11:29:56 to 11:30:25. Fixes 5 s apart moved 20 m to 25 m at
    // 2 m accuracy; four of them were reported JUMP because the smooth ride hardly shook the phone.
    private val drive = listOf(
        Triple(32.6128919, 35.2883673, 2.0f),
        Triple(32.6129527, 35.2885909, 1.95f),
        Triple(32.6129852, 35.2888550, 2.1f),
        Triple(32.6128573, 35.2890070, 2.0f),
        Triple(32.6127420, 35.2890084, 2.1f),
        Triple(32.6127040, 35.2889876, 1.95f),
        Triple(32.6127048, 35.2889920, 1.1f)
    )
    private val driveSeconds = listOf(0L, 5L, 10L, 15L, 20L, 24L, 29L)

    private fun replayDrive(speed: (Int) -> Float): List<SentinelStatus?> {
        val check = MovementCheck()
        return drive.mapIndexed { i, (lat, lng, accuracy) ->
            check.check(fixForMovementCheck(lat, lng, accuracy, speed(i), (100 + driveSeconds[i]) * second))?.status
        }
    }

    @Test
    fun theDec4DriveWithItsGpsSpeedHasNoJump() {
        // The GPS's own speed of a car in slow traffic: 4 to 5 m/s, slowing to a stop at the end.
        val speeds = listOf(5f, 5f, 5f, 5f, 3f, 1f, 0f)
        assertEquals(List(drive.size) { SentinelStatus.VALID }, replayDrive { speeds[it] })
    }

    @Test
    fun theDec4DriveWithoutAGpsSpeedHasNoJump() {
        assertEquals(List(drive.size) { SentinelStatus.VALID }, replayDrive { -1f })
    }

    @Test
    fun aFakeFixAwayFromAStillPhoneIsAJump() {
        // As in the Dec4.1 simulation: a still phone (GPS speed 0), then a test-provider fix 334 m north 10 s later,
        // without a speed: 33 m/s, slower than the speed limit, but far beyond what a still phone reaches in 10 s.
        val check = MovementCheck()
        check.check(fixForMovementCheck(32.653092, 35.301082, 5f, 0f, 10 * second))
        val fake = fixForMovementCheck(32.656092, 35.301082, 5f, -1f, 20 * second)

        assertEquals(SentinelStatus.JUMP, check.check(fake)?.status)
    }

    // ISSUE-DEC26.4-O334: a still phone (GPS speed 0, 2 m accuracy) at home, fixes 1 s apart, [north] metres off.
    private fun stillFix(north: Double, seconds: Long, accuracy: Float = 2f) =
        fixForMovementCheck(32.653092 + north / 111_320.0, 35.301082, accuracy, 0f, seconds * second)

    @Test
    fun aJumpIsNotTheReferenceSoTheSnapBackIsNoSecondJump() {
        // As on the A15 at home 2026-12-26 20:24:51: 9 m in 1 s at 2 m accuracy, then back.
        val check = MovementCheck()
        check.check(stillFix(0.0, 10))

        assertEquals(SentinelStatus.JUMP, check.check(stillFix(9.0, 11))?.status)
        assertTrue("The jumped fix is off the trusted path", check.isSuspect(11_000L))
        assertEquals(SentinelStatus.VALID, check.check(stillFix(0.5, 12))?.status)
        assertFalse(check.isSuspect(12_000L))
    }

    @Test
    fun aNewPlaceHeldByThreeFixesIsTrusted() {
        val check = MovementCheck()
        check.check(stillFix(0.0, 10))

        // 20 m in 1 s from a still phone, then held: beyond the reach of a still phone for 3 s.
        val verdicts = (11L..13L).map { check.check(stillFix(20.0, it)) to check.isSuspect(it * 1000) }
        assertEquals(listOf(SentinelStatus.JUMP, SentinelStatus.VALID, SentinelStatus.VALID), verdicts.map { it.first?.status })
        assertEquals("Holds the jumped position (2 of 3)", verdicts[1].first?.reason)
        assertEquals("New position confirmed", verdicts[2].first?.reason)
        assertEquals("Suspect until the third fix", listOf(true, true, false), verdicts.map { it.second })
        assertEquals(SentinelStatus.VALID, check.check(stillFix(20.5, 14))?.status)
    }

    @Test
    fun aFixRepeatedOnTheNextTicksStaysSuspect() {
        val check = MovementCheck()
        check.check(stillFix(0.0, 10))
        check.check(stillFix(20.0, 11))

        assertNull(check.check(stillFix(20.0, 11)))
        assertTrue(check.isSuspect(11_000L))
    }

    @Test
    fun jumpsToDifferentPlacesEachStartAgain() {
        val check = MovementCheck()
        check.check(stillFix(0.0, 10))

        assertEquals(SentinelStatus.JUMP, check.check(stillFix(20.0, 11))?.status)
        assertEquals(SentinelStatus.JUMP, check.check(stillFix(-20.0, 12))?.status)
        assertTrue(check.isSuspect(12_000L))
    }

    @Test
    fun aCoarseFixIsNotSuspect() {
        val check = MovementCheck()
        check.check(stillFix(0.0, 10))
        check.check(stillFix(20.0, 11))

        assertNull(check.check(stillFix(500.0, 12, accuracy = 700f)))
        assertFalse("The home area judges it with its own accuracy margin", check.isSuspect(12_000L))
    }

    /** ISSUE-DEC26.5-O338: a JUMP or OUTLIER verdict is a map marker and an event, never an alarm. */
    // The walk of 2026-12-27 17:34 on the A15: the chip held one place for 12 s, then let go with a 9.6 m step in 1 s.
    private val heldLat = 32.6530
    private val stepLat = heldLat + 9.6 / 111_195.0
    private fun walkFix(lat: Double, atSecond: Long, speed: Float) = fixForMovementCheck(lat, 35.3010, 1.5f, speed, atSecond * second)

    /** Holds [heldLat] from second 0 to 12, each fix with [atRest]; returns the check. */
    private fun heldFor12s(atRest: Boolean) = MovementCheck().apply {
        for (s in 0L..12L) check(walkFix(heldLat, s, speed = 0f), isPhoneAtRest = atRest)
    }

    /** ISSUE-DEC27.6-O343: the step after a hold on a carried phone covers the hold's time, so it is no jump. */
    @Test
    fun theStepAfterAHeldPositionOnACarriedPhoneIsValid() {
        val check = heldFor12s(atRest = false)
        assertEquals(SentinelStatus.VALID, check.check(walkFix(stepLat, 13, speed = 1f), isPhoneAtRest = false)?.status)
        assertFalse(check.isSuspect(13_000L))
    }

    /** ISSUE-DEC25.6-O317: on a phone felt at rest, the step after a hold is the chip catching up, no jump. */
    @Test
    fun theStepAfterAHeldPositionOnAPhoneAtRestIsValid() {
        val check = heldFor12s(atRest = true)
        val verdict = check.check(walkFix(stepLat, 13, speed = 1f), isPhoneAtRest = true)
        assertEquals(SentinelStatus.VALID, verdict?.status)
        assertEquals("Held position released at rest", verdict?.reason)
        assertFalse(check.isSuspect(13_000L))
    }

    @Test
    fun aMotionAtTheStepJudgesItAgainstTheHoldsFirstFix() {
        val check = heldFor12s(atRest = true)
        // Moved since the last held fix: judged as on a carried phone, 9.6 m over 13 s.
        val verdict = check.check(walkFix(stepLat, 13, speed = 1f), isPhoneAtRest = false)
        assertEquals(SentinelStatus.VALID, verdict?.status)
        assertFalse(verdict?.reason == "Held position released at rest")
    }

    @Test
    fun aStepWithoutAHoldOnAPhoneAtRestStaysAJump() {
        val check = MovementCheck()
        check.check(walkFix(heldLat, 0, speed = 0f))
        assertEquals(SentinelStatus.JUMP, check.check(walkFix(stepLat, 1, speed = 0f))?.status)
    }

    /** The A15 lying still at home, 2026-12-27 16:48:25 to 16:48:34 (its history rows): held, a 9.1 m step, settling. */
    @Test
    fun theA15sHoldReleaseAtRestHasNoJump() {
        val check = MovementCheck()
        val held = (25L..28L).map { fixForMovementCheck(32.6531424, 35.3010513, 2.98f, 0f, it * second) }
        val after = listOf(
            fixForMovementCheck(32.6530619, 35.3010708, 2.96f, 0.41f, 29 * second),
            fixForMovementCheck(32.6530502, 35.3010719, 2.95f, 0.37f, 30 * second),
            fixForMovementCheck(32.6530442, 35.3010696, 2.95f, 0.41f, 31 * second),
            fixForMovementCheck(32.6530402, 35.3010696, 2.92f, 0.41f, 32 * second),
            fixForMovementCheck(32.6530398, 35.3010694, 2.916f, 0.22f, 33 * second)
        )
        val verdicts = (held + after).map { check.check(it, isPhoneAtRest = true)?.status }
        assertEquals(List(held.size + after.size) { SentinelStatus.VALID }, verdicts)
    }

    @Test
    fun aStepWithoutAHoldIsJudgedAgainstThePreviousFix() {
        val check = heldFor12s(atRest = false)
        check.check(walkFix(stepLat, 13, speed = 1f), isPhoneAtRest = false)
        // The hold ended with the step: the next 9.6 m in 1 s at 1 m/s is a jump again.
        val farther = stepLat + 9.6 / 111_195.0
        assertEquals(SentinelStatus.JUMP, check.check(walkFix(farther, 14, speed = 1f), isPhoneAtRest = false)?.status)
    }

    @Test
    fun aHeldPositionIsValid() {
        val check = MovementCheck()
        check.check(walkFix(heldLat, 0, speed = 0f))
        assertEquals("Held position", check.check(walkFix(heldLat, 1, speed = 0f))?.reason)
    }

    @Test
    fun aJumpIsAMarkerOnly() {
        listOf(SentinelStatus.JUMP, SentinelStatus.OUTLIER).forEach { status ->
            assertEquals(status, jumpMark(SentinelLogic.ValidationResult(status, "far"))?.status)
        }
        assertNull(jumpMark(SentinelLogic.ValidationResult(SentinelStatus.VALID)))
        assertNull("A fix sent again carries no verdict", jumpMark(null))
    }
}
