package com.jd.core.shared

/**
 * A name on a phone's own settings pages that a Phone Setup text quotes (ISSUE-NOV25.22-O152): shown in the system
 * language of the phone that has the page, while the sentence around it is in the app's language. [hebrew] as the
 * Samsung A15's Settings, Permission controller and Device care apps name it (One UI 8, Android 16), null where not
 * known (MIUI's pages): English then. Makers word their pages differently, so the names are a best effort.
 */
enum class SettingsName(val english: String, val hebrew: String? = null) {
    // Android's App info and permission pages (Google's permission controller).
    PERMISSIONS("Permissions", "הרשאות"),
    LOCATION("Location", "מיקום"),
    MICROPHONE("Microphone", "מיקרופון"),
    CAMERA("Camera", "מצלמה"),
    NOTIFICATIONS("Notifications", "התראות"),
    LOCATION_PERMISSION_PAGE("Location permission", "הרשאה: מיקום"),
    ALLOW_ALL_THE_TIME("Allow all the time", "כן, כל הזמן"),
    DONT_ALLOW("Don't allow", "אין אישור"),
    USE_PRECISE_LOCATION("Use precise location", "שימוש במיקום מדויק"),
    WHILE_USING_THE_APP("While using the app", "בזמן השימוש באפליקציה"),
    ALLOW_ONLY_WHILE_USING("Allow only while using the app", "רק כשהאפליקציה בשימוש"),
    PAUSE_APP_ACTIVITY_IF_UNUSED("Pause app activity if unused", "השהיית האפליקציה אם מזמן לא נפתחה"),

    // Android's Settings pages.
    UNRESTRICTED("Unrestricted", "לא מוגבל"),
    BATTERY_QUESTION("Let app always run in background?", "האם להפסיק את מיטוב השימוש בסוללה?"),
    /** Android 16's name of the same question. */
    BATTERY_QUESTION_36("Stop optimizing battery usage?", "האם להפסיק את מיטוב השימוש בסוללה?"),
    ALLOW("Allow", "אפשר"),
    ALLOW_NOTIFICATIONS("Allow notifications", "אפשר התראות"),
    NOTIFICATION_CATEGORIES("Notification categories", "קטגוריות התראות"),
    NOTIFICATION_ACCESS("Notification access", "גישה להתראות"),
    DND_ACCESS("Do Not Disturb access", "הרשאת 'נא לא להפריע'"),
    ALLOW_DND("Allow Do Not Disturb", "אפשר 'נא לא להפריע'"),
    DISPLAY_OVER_OTHER_APPS("Display over other apps", "הצג על גבי יישומים אחרים"),
    ALLOW_DISPLAY_OVER_OTHER_APPS("Allow display over other apps", "אישור הרשאה"),
    FULL_SCREEN_NOTIFICATIONS("Full screen notifications", "התראות במסך מלא"),
    ALLOW_PERMISSION("Allow permission", "אשר הרשאה"),

    // Samsung's own pages (One UI's Settings and Battery).
    SAMSUNG_DND_ACCESS("Do not disturb access", "הרשאת 'נא לא להפריע'"),
    SAMSUNG_APPEAR_ON_TOP("Appear on top", "מוצג מעל פריטים אחרים"),
    SAMSUNG_MANAGE_APP_IF_UNUSED("Manage app if unused", "נהל יישום אם לא נעשה בו שימוש"),
    SAMSUNG_BACKGROUND_USAGE_LIMITS("Background usage limits", "מגבלות שימוש ברקע"),
    SAMSUNG_NEVER_SLEEPING_APPS("Never auto sleeping apps", "לעולם אין להפעיל אפליקציות שינה אוטומטית"),
    SAMSUNG_ADD("Add", "הוסף"),
    SAMSUNG_SLEEPING_APPS("Sleeping apps", "יישומים במצב שינה"),
    SAMSUNG_DEEP_SLEEPING_APPS("Deep sleeping apps", "יישומים במצב 'שינה עמוקה'"),
    SAMSUNG_REMOVE("Remove", "הסר"),

    // MIUI's own pages, read on the Redmi Note 9 in English (MIUI 13, Android 12).
    MIUI_APP_PERMISSIONS("App permissions"),
    MIUI_UNUSED_APPS("Unused apps"),
    MIUI_REMOVE_PERMISSIONS("Remove permissions and free up space"),
    MIUI_NO_RESTRICTIONS("No restrictions"),
    MIUI_SHOW_NOTIFICATIONS("Show notifications"),
    MIUI_NOTIFICATION_CATEGORIES("Notification categories"),
    MIUI_AUTOSTART("Autostart"),
    MIUI_OK("OK"),
    MIUI_OTHER_PERMISSIONS("Other permissions"),
    MIUI_ALWAYS_ALLOW("Always allow"),
    MIUI_POPUP_ROW("Display pop-up windows while running in the background"),
    MIUI_LOCK_SCREEN_ROW("Show on Lock screen"),
    MIUI_DEVICE_APP_NOTIFICATIONS("Device & app notifications"),
    MIUI_NOT_ALLOWED("Not allowed"),
    MIUI_ALLOW_NOTIFICATION_ACCESS("Allow notification access");

    /** The name in a phone's system [language] (an ISO 639 code); English for a language without its names. */
    fun shown(language: String?): String = if (isHebrew(language)) hebrew ?: english else english
}

/** The settings names of one phone, in its system [language]. */
class SettingsNames(val language: String) {
    operator fun get(name: SettingsName): String = name.shown(language)

    companion object {
        val ENGLISH = SettingsNames("en")
    }
}

/** Android and Java give Hebrew as `he` or, in older versions, `iw`. */
fun isHebrew(language: String?): Boolean = language?.lowercase() in setOf("he", "iw")
