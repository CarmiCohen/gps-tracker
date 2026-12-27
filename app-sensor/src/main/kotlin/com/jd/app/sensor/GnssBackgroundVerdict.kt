package com.jd.app.sensor

import android.content.Context

/**
 * Whether this phone withholds the satellite status from the Sensor in the background (ISSUE-DEC26.5-O335): the only
 * sign of a maker's battery saver that Android lets the app see (MIUI's own "No restrictions" is not readable). Kept
 * across restarts for the Phone Setup's battery item; in Direct Boot storage like the settings, and not backed up
 * (the backup rules list their files), as it belongs to this phone.
 */
internal object GnssBackgroundVerdict {
    private const val FILE_NAME = "sensor_gnss_background"
    private const val WITHHELD_KEY = "withheld"

    private fun preferences(context: Context) =
        context.createDeviceProtectedStorageContext().getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    fun isWithheld(context: Context): Boolean = preferences(context).getBoolean(WITHHELD_KEY, false)

    fun setWithheld(context: Context, isWithheld: Boolean) {
        preferences(context).edit().putBoolean(WITHHELD_KEY, isWithheld).apply()
    }
}

/** The battery item: Android's exemption, and no satellite status withheld in the background (ISSUE-DEC26.5-O335). */
internal fun batteryUnrestricted(isIgnoringBatteryOptimizations: Boolean, isStatusWithheld: Boolean): Boolean =
    isIgnoringBatteryOptimizations && !isStatusWithheld
