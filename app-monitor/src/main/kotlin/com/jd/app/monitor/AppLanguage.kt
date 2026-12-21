package com.jd.app.monitor

import android.app.LocaleManager
import android.content.Context
import androidx.annotation.RequiresApi
import java.util.Locale

/**
 * The Monitor's own language, chosen in Android's per-app language settings (ISSUE-NOV25.22-O152): its name in that
 * language, or null while the app follows the phone's language.
 */
@RequiresApi(33)
fun appLanguageName(context: Context): String? {
    val locales = context.getSystemService(LocaleManager::class.java).applicationLocales
    return if (locales.isEmpty) null else languageName(locales.get(0))
}

/** A language's name in itself, capitalised: "English", "עברית". */
fun languageName(locale: Locale): String = locale.getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }
