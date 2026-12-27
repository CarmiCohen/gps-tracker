package com.jd.core.ui

import android.content.Context

/**
 * Whether this phone withholds the satellite status from the app in the background (ISSUE-DEC26.5-O335, ISSUE-DEC26.5-O341):
 * the only sign of a maker's battery saver that Android lets an app see (MIUI's own "No restrictions" is not readable).
 * Kept across restarts for the Phone Setup's battery item of either app; in Direct Boot storage, and not backed up
 * (the backup rules list their files), as it belongs to this phone.
 */
object GnssBackgroundVerdict {
    private const val FILE_NAME = "gnss_background"
    private const val WITHHELD_KEY = "withheld"

    private fun preferences(context: Context) =
        context.createDeviceProtectedStorageContext().getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    fun isWithheld(context: Context): Boolean = preferences(context).getBoolean(WITHHELD_KEY, false)

    fun setWithheld(context: Context, isWithheld: Boolean) {
        preferences(context).edit().putBoolean(WITHHELD_KEY, isWithheld).apply()
    }
}

/** The battery item: Android's exemption, and no satellite status withheld in the background (ISSUE-DEC26.5-O335). */
fun batteryUnrestricted(isIgnoringBatteryOptimizations: Boolean, isStatusWithheld: Boolean): Boolean =
    isIgnoringBatteryOptimizations && !isStatusWithheld
