package com.jd.app.monitor

import com.jd.core.shared.AlertSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The siren of the moment: Silence ends the episode, and the debug quiet test siren is inaudible (ISSUE-DEC2.13-O195). */
class SirenControlTest {

    private val settings = AlertSettings()
    private val pending = setOf(AlarmType.TILT_ALERT)

    @Test
    fun aPendingAlarmSoundsUntilItsEpisodeIsOverBySilenceOrTimeout() {
        assertEquals(settings.sirenSoundFor(pending), sirenSoundNow(pending, isEpisodeOver = false, isTesting = false, isQuiet = false, settings))
        assertNull(sirenSoundNow(pending, isEpisodeOver = true, isTesting = false, isQuiet = false, settings))
    }

    @Test
    fun theSirenTestPlaysEvenAfterAnEpisodeEnded() {
        assertEquals(settings.sirenSound(), sirenSoundNow(emptySet(), isEpisodeOver = true, isTesting = true, isQuiet = false, settings))
    }

    @Test
    fun theQuietSirenStillPlaysForTheLogsButAtGainZeroWithoutForcedMaximumOrVibration() {
        val sound = sirenSoundNow(pending, isEpisodeOver = false, isTesting = false, isQuiet = true, settings)

        assertNotNull(sound)
        assertEquals(0f, sound!!.gain, 0f)
        assertFalse(sound.forceMaxVolume)
        assertFalse(sound.vibrate)
        assertEquals(settings.sirenSoundFor(pending)!!.waveType, sound.waveType)
        assertNull(sirenSoundNow(pending, isEpisodeOver = true, isTesting = false, isQuiet = true, settings))
    }

    @Test
    fun theQuietSirenExpiresByItselfAndIsSwitchedOffWithZero() {
        val now = 1_000_000L
        val until = quietUntil(null, now)

        assertEquals(now + QUIET_SIREN_DEFAULT_MINUTES * 60_000L, until)
        assertTrue(isQuietAt(until, now))
        assertTrue(isQuietAt(until, until!! - 1))
        assertFalse(isQuietAt(until, until))
        assertNull(quietUntil(0, now))
        assertNull(quietUntil(-5, now))
        assertFalse(isQuietAt(null, now))
        assertEquals(now + QUIET_SIREN_MAX_MINUTES * 60_000L, quietUntil(100_000, now))
    }
}
