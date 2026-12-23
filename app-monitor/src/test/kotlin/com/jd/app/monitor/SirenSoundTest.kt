package com.jd.app.monitor

import com.jd.core.shared.AlarmStyle
import com.jd.core.shared.AlertKind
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

    // ISSUE-DEC23.9-O278: each alarm its own siren and vibration.
    @Test
    fun defaultStylesSoundAsTheSharedSettings() {
        val settings = AlertSettings()
        assertEquals(settings.sirenSound(), settings.sirenSoundFor(setOf(AlarmType.TRACKER_OFFLINE)))
        assertEquals(settings.sirenSound(), settings.sirenSoundFor(setOf(AlarmType.SIT_ALERT, AlarmType.LOW_BATTERY)))
        assertNull("no pending alarm, no siren", settings.sirenSoundFor(emptySet()))
    }

    @Test
    fun eachAlarmTakesItsOwnStyle() {
        val settings = AlertSettings(useMaxVolume = false).withStyle(AlertKind.TILT, AlarmStyle(sound = false, vibrate = true))
        val tilt = settings.sirenSoundFor(setOf(AlarmType.TILT_ALERT))!!
        assertFalse("the tilt alarm only vibrates", tilt.audible)
        assertTrue(tilt.vibrate)
        assertFalse("a silent siren never forces the volume", settings.copy(useMaxVolume = true).sirenSoundFor(setOf(AlarmType.TILT_ALERT))!!.forceMaxVolume)

        val lift = settings.sirenSoundFor(setOf(AlarmType.LIFT_ALERT))!!
        assertTrue("another event alarm keeps its own style", lift.audible && lift.vibrate)
        assertEquals("no style scales the volume", settings.sirenSound().gain, lift.gain, 0f)
    }

    @Test
    fun theTypesOfOneRowShareItsStyle() {
        val settings = AlertSettings().withStyle(AlertKind.JAMMER, AlarmStyle(sound = false, vibrate = false))
        assertNull(settings.sirenSoundFor(setOf(AlarmType.GPS_JUMP)))
        assertNull(settings.sirenSoundFor(setOf(AlarmType.JAMMING_SUSPECTED)))
        val peer = AlertSettings().withStyle(AlertKind.PEER_CONNECTION, AlarmStyle(sound = false))
        assertFalse(peer.sirenSoundFor(setOf(AlarmType.TRACKER_OFFLINE))!!.audible)
        assertFalse(peer.sirenSoundFor(setOf(AlarmType.TRACKER_FORCED_OFFLINE))!!.audible)
        assertEquals(AlarmStyle(sound = false), peer.styleOf(AlarmType.TRACKER_FORCED_OFFLINE))
    }

    @Test
    fun aVibrateOnlyAlarmNeverMutesASirenPendingWithIt() {
        val settings = AlertSettings()
            .withStyle(AlertKind.SIGNAL_LOSS, AlarmStyle(sound = true, vibrate = false))
            .withStyle(AlertKind.LIFT, AlarmStyle(sound = false, vibrate = true))
        val both = settings.sirenSoundFor(setOf(AlarmType.LIFT_ALERT, AlarmType.GPS_SIGNAL_LOSS))!!
        assertTrue(both.audible)
        assertTrue(both.vibrate)
    }

    @Test
    fun anAlarmWithoutSoundOrVibrationRaisesNoSiren() {
        val settings = AlertSettings().withStyle(AlertKind.NOISE, AlarmStyle(sound = false, vibrate = false))
        assertNull(settings.sirenSoundFor(setOf(AlarmType.ACOUSTIC_ALERT)))
        assertNull("the noise warning follows the noise row", settings.sirenSoundFor(setOf(AlarmType.NOISE_DETECTION_OFF)))
        val vibrateOnly = AlertSettings(vibrationEnabled = false).withStyle(AlertKind.NOISE, AlarmStyle(sound = false))
        assertNull("the shared vibration switch also counts", vibrateOnly.sirenSoundFor(setOf(AlarmType.ACOUSTIC_ALERT)))
        assertTrue(settings.sirenSoundFor(setOf(AlarmType.ACOUSTIC_ALERT, AlarmType.LOW_BATTERY))!!.audible)
    }

    @Test
    fun stylesSurviveTheSettingsFileAndOlderFilesGetTheDefaults() {
        val settings = AlertSettings().withStyle(AlertKind.SIT, AlarmStyle(sound = false, vibrate = true))
        val json = SettingsFileJson.encodeToString(AlertSettings.serializer(), settings)
        assertEquals(settings, SettingsFileJson.decodeFromString(AlertSettings.serializer(), json))
        val older = SettingsFileJson.decodeFromString(AlertSettings.serializer(), """{"tiltAlert":false}""")
        AlertKind.entries.forEach { assertEquals(AlarmStyle(), older.styleOf(it)) }
    }

    @Test
    fun anUnknownWaveTypePlaysTheSiren() {
        assertTrue(sirenWave("Unknown").contentEquals(sirenWave("Siren")))
    }
}
