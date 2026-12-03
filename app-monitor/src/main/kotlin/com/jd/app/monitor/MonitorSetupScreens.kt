package com.jd.app.monitor

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

/** How a settings screen is pointed at this app. */
enum class SetupTarget { PACKAGE_URI, PACKAGE_EXTRA, LIST }

/**
 * The settings screen behind each Phone Setup button (ISSUE-NOV25.25-O159): this app's own page where Android has one,
 * the system list where it does not (Do not disturb access). The overlay page ("Appear on top") lets the alarm screen
 * open while another app is in use (ISSUE-DEC2.3-O191).
 */
@SuppressLint("BatteryLife") // The Monitor keeps its relay link and alarms all the time.
enum class MonitorSetupScreen(val action: String, val target: SetupTarget) {
    APP_INFO(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, SetupTarget.PACKAGE_URI),
    // The system's "Let app always run in the background?" dialog for this app; Allow is the Unrestricted battery choice.
    BATTERY_UNRESTRICTED(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, SetupTarget.PACKAGE_URI),
    NOTIFICATIONS(Settings.ACTION_APP_NOTIFICATION_SETTINGS, SetupTarget.PACKAGE_EXTRA),
    DND_ACCESS(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS, SetupTarget.LIST),
    FULL_SCREEN_INTENT(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, SetupTarget.PACKAGE_URI),
    OVERLAY(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, SetupTarget.PACKAGE_URI),
    // Samsung's Battery page, with its sleeping-apps lists (ISSUE-NOV29.36-O177); other phones get App info.
    SAMSUNG_BATTERY("com.samsung.android.sm.ACTION_BATTERY", SetupTarget.LIST);

    fun intent(packageName: String): Intent = when (target) {
        SetupTarget.PACKAGE_URI -> Intent(action, Uri.parse("package:$packageName"))
        SetupTarget.PACKAGE_EXTRA -> Intent(action).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        SetupTarget.LIST -> Intent(action)
    }
}

/** What the Location item's button does (ISSUE-NOV29.36-O176). */
enum class LocationSetupAction { ASK_ALL_THE_TIME, APP_INFO }

/**
 * Asks for `Allow all the time`, which opens this app's Location permission page, when the app already has a location
 * grant but not that one; Android ignores the request without a first grant, and opens nothing once it is given, so
 * then the button opens App info.
 */
fun locationSetupAction(sdkInt: Int, hasLocation: Boolean, hasBackgroundLocation: Boolean): LocationSetupAction =
    if (sdkInt >= android.os.Build.VERSION_CODES.Q && hasLocation && !hasBackgroundLocation) LocationSetupAction.ASK_ALL_THE_TIME
    else LocationSetupAction.APP_INFO

/** Opens [screen]; a phone without that page gets this app's App info, where every item can still be reached. */
fun Context.openSetupScreen(screen: MonitorSetupScreen) {
    try {
        startActivity(screen.intent(packageName))
    } catch (_: ActivityNotFoundException) {
        startActivity(MonitorSetupScreen.APP_INFO.intent(packageName))
    }
}
