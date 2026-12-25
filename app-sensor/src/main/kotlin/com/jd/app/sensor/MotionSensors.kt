package com.jd.app.sensor

import android.hardware.Sensor
import com.jd.core.shared.FeatureBuffer

/**
 * The motion sensors the service registers and their sampling periods, µs (ISSUE-DEC25.8-O321). Each runs only as fast
 * as its reader needs: the accelerometer at about 50 Hz for the lift integration and the vibration band; the magnetometer
 * once per feature row, which keeps only its last reading. No fusion sensor (gravity, rotation): on some phones (the
 * Redmi's AKM fusion) it keeps the magnetometer and gyroscope running fast in the vendor's driver and floods the log;
 * gravity comes from the accelerometer's low-pass ([com.jd.core.shared.MotionSentinel.gravity]).
 */
object MotionSensors {
    data class Registration(val type: Int, val samplingPeriodUs: Int)

    const val ACCELEROMETER_PERIOD_US = 20_000
    const val PRESSURE_PERIOD_US = 200_000
    val MAGNETOMETER_PERIOD_US = (FeatureBuffer.DEFAULT_PERIOD_MS * 1000).toInt()

    val registrations = listOf(
        Registration(Sensor.TYPE_ACCELEROMETER, ACCELEROMETER_PERIOD_US),
        Registration(Sensor.TYPE_PRESSURE, PRESSURE_PERIOD_US),
        Registration(Sensor.TYPE_MAGNETIC_FIELD, MAGNETOMETER_PERIOD_US)
    )
}
