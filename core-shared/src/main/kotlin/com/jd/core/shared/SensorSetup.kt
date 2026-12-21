package com.jd.core.shared

/**
 * The Sensor's one-time Phone Setup items (ISSUE-NOV10.8-O81): only what the Sensor needs. Shared with the Monitor,
 * which names the missing ones (ISSUE-NOV10.8-O83 part 2); [labelKey] is the item's name on both phones, with the
 * Sensor phone's [setting] page name quoted in it where it has one (ISSUE-NOV25.22-O152).
 */
enum class SensorSetupItem(val labelKey: UserTextKey, val optional: Boolean = false, val setting: SettingsName? = null) {
    PRECISE_LOCATION(UserTextKey.SETUP_ITEM_PRECISE_LOCATION),
    BACKGROUND_LOCATION(UserTextKey.SETUP_ITEM_BACKGROUND_LOCATION, setting = SettingsName.ALLOW_ALL_THE_TIME),
    MICROPHONE(UserTextKey.SETUP_ITEM_MICROPHONE),
    NOTIFICATIONS(UserTextKey.SETUP_ITEM_NOTIFICATIONS),
    BATTERY_UNRESTRICTED(UserTextKey.SETUP_ITEM_BATTERY_UNRESTRICTED, setting = SettingsName.UNRESTRICTED),
    KEEP_WHEN_UNUSED(UserTextKey.SETUP_ITEM_KEEP_WHEN_UNUSED),
    SAMSUNG_NEVER_SLEEPING(UserTextKey.SETUP_ITEM_SAMSUNG_NEVER_SLEEPING, setting = SettingsName.SAMSUNG_NEVER_SLEEPING_APPS),
    /** MIUI starts no app on its own without it, not even after a reboot (ISSUE-DEC13.5-O237 F5). */
    XIAOMI_AUTOSTART(UserTextKey.SETUP_ITEM_XIAOMI_AUTOSTART, setting = SettingsName.MIUI_AUTOSTART),
    NOTIFICATION_ACCESS(UserTextKey.SETUP_ITEM_NOTIFICATION_ACCESS, optional = true),
    /** The front camera as a second light meter (ISSUE-DEC1.3-O187); last, as optional items are never sent. */
    CAMERA(UserTextKey.SETUP_ITEM_CAMERA, optional = true);

    /** The item's name, its page name in the Sensor phone's system [language]. */
    fun labelText(language: String): UserText =
        setting?.let { UserText(labelKey, UserTextArg.setting(it, language)) } ?: UserText(labelKey)

    /** The item's English name. */
    val label: String get() = labelText("en").message()
}

/**
 * What the running Sensor cannot do now although its Phone Setup allows it (ISSUE-NOV10.8-O83 part 2). [text] is the
 * Monitor's warning; [isMicrophone] faults matter only while noise detection is switched on, [isLight] ones only while
 * light detection is (ISSUE-NOV22.4-O130). A Monitor before Nov22.4 ignores a fault it does not know.
 */
enum class SensorFault(val textKey: UserTextKey, val isMicrophone: Boolean = false, val isLight: Boolean = false) {
    LOCATION_NEEDS_TAP(UserTextKey.FAULT_LOCATION_NEEDS_TAP),
    MICROPHONE_NEEDS_TAP(UserTextKey.FAULT_MICROPHONE_NEEDS_TAP, isMicrophone = true),
    MICROPHONE_SILENCED(UserTextKey.FAULT_MICROPHONE_SILENCED, isMicrophone = true),
    MICROPHONE_UNAVAILABLE(UserTextKey.FAULT_MICROPHONE_UNAVAILABLE, isMicrophone = true),
    NO_LIGHT_SENSOR(UserTextKey.FAULT_NO_LIGHT_SENSOR, isLight = true),
    /** ISSUE-DEC1.3-O187: without the camera a 0 lx the light sensor cannot measure is held as the last light. */
    CAMERA_NEEDS_TAP(UserTextKey.FAULT_CAMERA_NEEDS_TAP, isLight = true);

    /** The fault's English text (ISSUE-NOV25.22-O152: [textKey] in each phone's language). */
    val text: String get() = textKey.english
}

/**
 * What the Sensor [trackerId] tells its Monitors about its phone (ISSUE-NOV10.8-O83 part 2): the required Phone Setup
 * items known to be [missing] (an optional item, or one Android does not let the app read, is never listed), the
 * [faults] of the running service, and [behaviourRevision], the revision of the detection settings it applies
 * (ISSUE-NOV15.2-O97). The Sensor leaves [trackerId] empty; the signaling client fills it. [sentAtMs] is the Sensor's
 * clock when the signaling client sent the report (0 from a Sensor before Nov18.12): the same report reaches the Monitor
 * by the relay connection and by push, and the later sent one wins (ISSUE-NOV10.8-O86). [language] is the Sensor phone's
 * system language, in which the Monitor quotes that phone's settings page names (ISSUE-NOV25.22-O152).
 */
data class SensorSetupReport(
    val trackerId: String = "",
    val missing: List<SensorSetupItem> = emptyList(),
    val faults: List<SensorFault> = emptyList(),
    val behaviourRevision: Long = 0L,
    val sentAtMs: Long = 0L,
    val language: String = "en"
)
