package com.jd.app.sensor

import android.hardware.Sensor
import com.jd.core.shared.FeatureBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-DEC25.8-O321: each motion sensor only as fast as its reader needs, and no fusion sensor. */
class MotionSensorsTest {

    private fun periodOf(type: Int) = MotionSensors.registrations.single { it.type == type }.samplingPeriodUs

    @Test
    fun noFusionSensorIsRegistered() {
        val fusion = setOf(Sensor.TYPE_GRAVITY, Sensor.TYPE_ROTATION_VECTOR, Sensor.TYPE_GAME_ROTATION_VECTOR, Sensor.TYPE_LINEAR_ACCELERATION, Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)
        assertTrue(MotionSensors.registrations.none { it.type in fusion })
    }

    @Test
    fun theMagnetometerIsSampledOncePerFeatureRow() {
        assertEquals(FeatureBuffer().periodMs * 1000, periodOf(Sensor.TYPE_MAGNETIC_FIELD).toLong())
    }

    @Test
    fun theAccelerometerKeepsAbout50Hz() {
        assertEquals(20_000, periodOf(Sensor.TYPE_ACCELEROMETER))
    }

    @Test
    fun eachSensorIsRegisteredOnceWithARealPeriod() {
        val types = MotionSensors.registrations.map { it.type }
        assertEquals(types.size, types.toSet().size)
        // 0 to 3 would be read as the SENSOR_DELAY_* codes, not as µs.
        assertTrue(MotionSensors.registrations.all { it.samplingPeriodUs > 3 })
    }
}
