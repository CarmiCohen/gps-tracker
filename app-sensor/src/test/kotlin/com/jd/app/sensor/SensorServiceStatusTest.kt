package com.jd.app.sensor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Chapter 138 (ISSUE-NOV6.4-O34, updated Nov7.34 for ISSUE-NOV7.2-O36): the console and the Info screen show the service's real state and uptime (the Setup dialog no longer does, SIMP-NOV15.5-S1). */
class SensorServiceStatusTest {

    private val texts = com.jd.core.ui.StringsXmlTexts(listOf(R.string::class.java), listOf("app-sensor"))

    @Test
    fun aNewStatusIsStopped() {
        val status = SensorServiceStatus()
        assertFalse(status.isRunning.value)
        assertEquals(0L, status.startTimeMillis.value)
    }

    @Test
    fun markRunningThenStoppedFollowsTheService() {
        val status = SensorServiceStatus()

        status.markRunning(1000L)
        assertTrue(status.isRunning.value)
        assertEquals(1000L, status.startTimeMillis.value)

        status.markStopped()
        assertFalse(status.isRunning.value)
        assertEquals(0L, status.startTimeMillis.value)
    }

    @Test
    fun resetUptimeResetsStartTimeWhenRunning() {
        val status = SensorServiceStatus()
        status.markRunning(1000L)
        assertEquals(1000L, status.startTimeMillis.value)

        status.resetUptime(5000L)
        assertEquals(5000L, status.startTimeMillis.value)

        status.markStopped()
        status.resetUptime(6000L)
        assertEquals(0L, status.startTimeMillis.value)
    }

    @Test
    fun uptimeFormattingIsCorrect() {
        assertEquals("00:00:00", formatUptime(0L, 1000L))
        assertEquals("00:00:00", formatUptime(1000L, 500L))
        assertEquals("00:01:04", formatUptime(1000L, 65000L))
        assertEquals("01:01:00", formatUptime(1000L, 3661000L))
    }

    // The service and relay lines and their three tests went with SIMP-NOV15.5-S1 (user-confirmed, Rule 17): the Info
    // screen shows both states. The microphone and motion values below carry no label since then; Info adds it.

    /** Chapter 161 (ISSUE-NOV5.2-O11 Group 4) and chapter 51: the microphone value, "Audio Denied" without the permission. */
    @Test
    fun microphoneLineFollowsTheServiceAndIsOffWhenStopped() {
        val status = SensorServiceStatus()
        assertEquals(MicrophoneState.OFF, status.microphone.value)

        status.markRunning(1000L)
        status.setMicrophone(MicrophoneState.LISTENING)
        assertEquals("Listening", microphoneStatusText(status.microphone.value).message())

        status.markStopped()
        assertEquals(MicrophoneState.OFF, status.microphone.value)
        assertEquals("Audio Denied", microphoneStatusText(MicrophoneState.NO_PERMISSION).message())
        assertEquals(
            "Off after a restart: tap its notification or open the Sensor app",
            microphoneStatusText(MicrophoneState.NEEDS_APP_OPEN).message()
        )
    }

    /** Chapter 163 (ISSUE-NOV8.103-O60): which microphone states tell the Monitor that noise detection is off. */
    @Test
    fun noiseDetectionIsReportedOffOnlyWhenTheRunningServiceCannotListen() {
        val off = MicrophoneState.entries.filter { it.isNoiseDetectionOff }.toSet()
        assertEquals(
            setOf(MicrophoneState.NO_PERMISSION, MicrophoneState.NEEDS_APP_OPEN, MicrophoneState.SILENCED, MicrophoneState.UNAVAILABLE),
            off
        )
        // OFF is a stopped or starting service, which sends no row or has not opened the microphone yet.
        assertFalse(MicrophoneState.OFF.isNoiseDetectionOff)
        assertFalse(MicrophoneState.LISTENING.isNoiseDetectionOff)
    }

    /** ISSUE-DEC22.7-O264: chase mode closes the microphone and motion sensors on purpose, so the Monitor gets no mic-off alarm. */
    @Test
    fun chaseModePausesMicrophoneAndMotionWithoutAFault() {
        assertFalse(MicrophoneState.CHASE_PAUSED.isNoiseDetectionOff)
        assertEquals("Paused (chase mode)", microphoneStatusText(MicrophoneState.CHASE_PAUSED).message())
        assertEquals("Paused (chase mode)", motionStatusText(MotionState(isRunning = true, isArmed = true, isChasePaused = true)).message())
    }

    /** Chapter 163 (ISSUE-NOV8.103-O60): what a background start was refused picks the tap-to-enable notification. */
    @Test
    fun refusedAccessPicksTheRestartNotificationAndClearsWhenStopped() {
        assertEquals("Tracking off - tap to enable", restartNotificationTitle(RefusedAccess(location = true, microphone = true), texts))
        assertEquals("Tracking off - tap to enable", restartNotificationTitle(RefusedAccess(location = true), texts))
        assertEquals("Noise detection off - tap to enable", restartNotificationTitle(RefusedAccess(microphone = true), texts))
        assertEquals(null, restartNotificationTitle(RefusedAccess(), texts))
        assertFalse(RefusedAccess().isAny)
        // ISSUE-DEC1.3-O187: the camera's light check comes last.
        assertEquals("Light check off - tap to enable", restartNotificationTitle(RefusedAccess(camera = true), texts))
        assertEquals("Noise detection off - tap to enable", restartNotificationTitle(RefusedAccess(microphone = true, camera = true), texts))
        // The text under the title names what stopped.
        assertEquals("Location and noise detection stopped when the phone restarted", restartNotificationText(RefusedAccess(location = true), texts))
        assertEquals("The microphone stopped when the phone restarted", restartNotificationText(RefusedAccess(microphone = true, camera = true), texts))
        assertEquals("The camera's light check stopped when the phone restarted", restartNotificationText(RefusedAccess(camera = true), texts))
        assertTrue(RefusedAccess(camera = true).isAny)

        val status = SensorServiceStatus()
        status.markRunning(1000L)
        status.setRefusedAccess(RefusedAccess(location = true, microphone = true))
        assertTrue(status.refusedAccess.value.isAny)
        status.markStopped()
        assertEquals(RefusedAccess(), status.refusedAccess.value)
    }

    /** Chapter 163 (ISSUE-NOV8.103-O60): the "Allow all the time" line. */
    @Test
    fun backgroundLocationLineTellsWhetherARestartNeedsATap() {
        assertEquals("Location after a restart: Automatic (allowed all the time)", backgroundLocationStatusText(true, texts))
        assertEquals("Location after a restart: Needs a tap on the notification", backgroundLocationStatusText(false, texts))
    }

    /** Chapters 162 and 164 (ISSUE-NOV5.2-O11 Groups 5 and 7): the tilt, lift, and vibration line. */
    @Test
    fun motionLineShowsArmedStateAndSensorsAndIsOffWhenStopped() {
        val status = SensorServiceStatus()
        assertEquals("Off", motionStatusText(status.motion.value).message())

        status.setMotion(MotionState(isRunning = true))
        assertEquals("Arms after the phone rests 30 s", motionStatusText(status.motion.value).message())
        status.setMotion(MotionState(isRunning = true, isArmed = true, isVibrationArmed = true))
        assertEquals("Armed (accelerometer)", motionStatusText(status.motion.value).message())
        assertEquals("Armed (accelerometer + barometer)", motionStatusText(MotionState(true, true, true, true)).message())
        // Each re-arms on its own: a knock leaves tilt and lift armed, a tilt leaves vibration armed.
        assertEquals(
            "Tilt, lift and sit armed, vibration after the phone rests 30 s",
            motionStatusText(MotionState(isRunning = true, isArmed = true)).message()
        )
        assertEquals(
            "Vibration armed, tilt, lift and sit after the phone rests 30 s",
            motionStatusText(MotionState(isRunning = true, isVibrationArmed = true)).message()
        )

        status.markStopped()
        assertEquals(MotionState(), status.motion.value)
    }

    /**
     * Chapter 209 (ISSUE-NOV15.2-O97 item 1): the motion line names the kinds switched off on the Monitor; since
     * ISSUE-NOV25.9-O140 they are still detected, only silent there.
     */
    @Test
    fun motionLineNamesTheKindsSwitchedOffOnTheMonitor() {
        val armed = MotionState(isRunning = true, isArmed = true, isVibrationArmed = true)
        val behaviour = com.jd.core.shared.SensorBehaviour()
        assertEquals("Armed (accelerometer)", motionStatusText(armed, behaviour).message())
        assertEquals(
            "Armed (accelerometer); vibration inhibited on the Monitor",
            motionStatusText(armed, behaviour.copy(vibrationAlert = false)).message()
        )
        assertEquals(
            "Arms after the phone rests 30 s; tilt and lift inhibited on the Monitor",
            motionStatusText(MotionState(isRunning = true), behaviour.copy(tiltAlert = false, liftAlert = false)).message()
        )
        // ISSUE-NOV25.22-O150: sit is a motion kind too.
        assertEquals(
            "Armed (accelerometer); tilt, sit and vibration inhibited on the Monitor",
            motionStatusText(armed, behaviour.copy(tiltAlert = false, sitAlert = false, vibrationAlert = false)).message()
        )
        val allOff = behaviour.copy(tiltAlert = false, liftAlert = false, sitAlert = false, vibrationAlert = false)
        assertEquals("Armed (accelerometer); tilt, lift, sit and vibration inhibited on the Monitor", motionStatusText(armed, allOff).message())
        // A stopped service says Off, whatever the switches.
        assertEquals("Off", motionStatusText(MotionState(), allOff).message())
        // Noise is the microphone line's, not this one's.
        assertEquals("Armed (accelerometer)", motionStatusText(armed, behaviour.copy(noiseAlert = false)).message())
    }

    @Test
    fun microphoneIsAskedForButNotRequired() {
        assertEquals(android.Manifest.permission.RECORD_AUDIO, OPTIONAL_MICROPHONE_PERMISSION)
        assertFalse(getRequiredSensorPermissions(android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE).contains(OPTIONAL_MICROPHONE_PERMISSION))
    }
}

