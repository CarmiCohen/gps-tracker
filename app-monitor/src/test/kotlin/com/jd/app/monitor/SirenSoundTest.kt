package com.jd.app.monitor

import com.jd.core.shared.AlarmStyle
import com.jd.core.shared.AlertSettings
import com.jd.core.shared.SettingsFileJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Verifies Chapter 129.4: the siren follows the Siren & Audio settings, and each wave type has its own sound. */
class SirenSoundTest {

    @Test
    fun defaultsPlayAtForcedMaximumOnTheAlarmStreamWithVibration() {
        val sound = AlertSettings().sirenSound()

        assertEquals(1f, sound.gain, 0f)
        assertTrue(sound.useAlarmStream)
        assertTrue(sound.forceMaxVolume)
        assertTrue(sound.vibrate)
    }

    @Test
    fun customVolumeAppliesOnlyWithoutForcedMaximum() {
        val custom = AlertSettings(useMaxVolume = false, useCustomVolume = true, alarmVolume = 0.3f)

        assertEquals(0.3f, custom.sirenSound().gain, 0.0001f)
        assertEquals(1f, custom.copy(useMaxVolume = true).sirenSound().gain, 0f)
        assertEquals(1f, custom.copy(useCustomVolume = false).sirenSound().gain, 0f)
    }

    @Test
    fun withoutOverridingSilenceTheSirenFollowsTheNotificationStream() {
        val quiet = AlertSettings(overrideSilence = false, useMaxVolume = false, vibrationEnabled = false, sirenType = "Pulse")
        val sound = quiet.sirenSound() // The wave is the settings' own siren type (SIMP-NOV7.3-S1).

        assertFalse(sound.useAlarmStream)
        assertFalse(sound.forceMaxVolume)
        assertFalse(sound.vibrate)
        assertEquals("Pulse", sound.waveType)
    }

    @Test
    fun eachWaveTypeHasItsOwnLoop() {
        val siren = sirenWave("Siren")
        val chimes = sirenWave("Chimes")
        val pulse = sirenWave("Pulse")

        assertEquals(44_100, siren.size)
        assertEquals(17_640, chimes.size)
        assertEquals(11_024, pulse.size)
        assertTrue(siren.any { it > 20_000 })
        assertTrue("Pulse is silent in its second half", pulse.drop(pulse.size / 2).all { it.toInt() == 0 })
        assertTrue(pulse.take(pulse.size / 2).any { it > 20_000 })
    }

    // ISSUE-NOV22.10-O138: one style per alarm group.
    @Test
    fun defaultStylesSoundAsTheSharedSettings() {
        val settings = AlertSettings()
        assertEquals(settings.sirenSound(), settings.sirenSoundFor(setOf(AlarmType.TRACKER_OFFLINE)))
        assertEquals(settings.sirenSound(), settings.sirenSoundFor(setOf(AlarmType.SIT_ALERT, AlarmType.LOW_BATTERY)))
        assertNull("no pending alarm, no siren", settings.sirenSoundFor(emptySet()))
    }

    @Test
    fun eachGroupTakesItsOwnStyle() {
        val settings = AlertSettings(
            useMaxVolume = false,
            stateStyle = AlarmStyle(volume = 0.5f),
            eventStyle = AlarmStyle(sound = false, vibrate = true)
        )
        val state = settings.sirenSoundFor(setOf(AlarmType.POWER_DISCONNECTED))!!
        assertTrue(state.audible)
        assertEquals(0.5f, state.gain, 0.0001f)

        val event = settings.sirenSoundFor(setOf(AlarmType.TILT_ALERT))!!
        assertFalse("the event group only vibrates", event.audible)
        assertTrue(event.vibrate)
        assertFalse("a silent siren never forces the volume", settings.copy(useMaxVolume = true).sirenSoundFor(setOf(AlarmType.TILT_ALERT))!!.forceMaxVolume)
    }

    @Test
    fun aQuietGroupNeverMutesALouderOnePendingWithIt() {
        val settings = AlertSettings(
            useMaxVolume = false,
            stateStyle = AlarmStyle(vibrate = false, volume = 0.4f),
            eventStyle = AlarmStyle(sound = false, vibrate = true)
        )
        val both = settings.sirenSoundFor(setOf(AlarmType.LIFT_ALERT, AlarmType.GPS_SIGNAL_LOSS))!!
        assertTrue(both.audible)
        assertTrue(both.vibrate)
        assertEquals(0.4f, both.gain, 0.0001f)
    }

    @Test
    fun aGroupWithoutSoundOrVibrationRaisesNoSiren() {
        val settings = AlertSettings(eventStyle = AlarmStyle(sound = false, vibrate = false))
        assertNull(settings.sirenSoundFor(setOf(AlarmType.ACOUSTIC_ALERT)))
        assertNull("the shared vibration switch also counts", AlertSettings(vibrationEnabled = false, eventStyle = AlarmStyle(sound = false)).sirenSoundFor(setOf(AlarmType.ACOUSTIC_ALERT)))
        assertTrue(settings.sirenSoundFor(setOf(AlarmType.ACOUSTIC_ALERT, AlarmType.LOW_BATTERY))!!.audible)
    }

    @Test
    fun stylesSurviveTheSettingsFileAndOlderFilesGetTheDefaults() {
        val settings = AlertSettings(eventStyle = AlarmStyle(sound = false, vibrate = true, volume = 0.3f))
        val json = SettingsFileJson.encodeToString(AlertSettings.serializer(), settings)
        assertEquals(settings, SettingsFileJson.decodeFromString(AlertSettings.serializer(), json))
        val older = SettingsFileJson.decodeFromString(AlertSettings.serializer(), """{"tiltAlert":false}""")
        assertEquals(AlarmStyle(), older.stateStyle)
        assertEquals(AlarmStyle(), older.eventStyle)
    }

    @Test
    fun anUnknownWaveTypePlaysTheSiren() {
        assertTrue(sirenWave("Unknown").contentEquals(sirenWave("Siren")))
    }
}
