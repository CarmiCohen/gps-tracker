package com.jd.core.ui

import android.app.LocaleManager
import android.content.Context
import android.os.LocaleList
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import java.util.Locale

/**
 * Each app's own language (ISSUE-DEC21.6-O259, the Sensor's since ISSUE-DEC23.2-O272): the phone's, English or Hebrew,
 * kept as Android's per-app language so the in-app dialog and Android's own page always agree. [tags] is the per-app
 * locale list, empty for the phone's.
 */
enum class AppLanguage(val tags: String) {
    PHONE(""),
    ENGLISH("en"),
    HEBREW("iw");

    /** The language's name in itself, or null for the phone's. */
    val locale: Locale? get() = if (this == PHONE) null else Locale.forLanguageTag(tags)

    companion object {
        /** The choice a per-app locale list stands for; a region chosen on Android's page counts as its language. */
        fun of(tags: String): AppLanguage =
            when (tags.substringBefore(',').substringBefore('-').substringBefore('_').trim().lowercase()) {
                "en" -> ENGLISH
                "iw", "he" -> HEBREW
                else -> PHONE
            }
    }
}

@RequiresApi(33)
fun appLanguage(context: Context): AppLanguage =
    AppLanguage.of(context.getSystemService(LocaleManager::class.java).applicationLocales.toLanguageTags())

/** Saves [language] as the per-app language; Android recreates the activity in it. */
@RequiresApi(33)
fun setAppLanguage(context: Context, language: AppLanguage) {
    context.getSystemService(LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags(language.tags)
}

/**
 * The language an app's first start sets (ISSUE-DEC22.6-O262): English, not the phone's, unless a language was
 * already chosen; null once the default was applied, so a later choice of the phone's language stays.
 */
fun firstStartLanguage(isDefaultApplied: Boolean, current: AppLanguage): AppLanguage? =
    if (!isDefaultApplied && current == AppLanguage.PHONE) AppLanguage.ENGLISH else null

private const val LANGUAGE_PREFS = "app_language"
private const val DEFAULT_APPLIED_KEY = "default_applied"

/**
 * Applies [firstStartLanguage] once per install; called before any activity starts. Its flag is device-protected: the
 * Sensor's app starts before the phone's first unlock after a reboot (ISSUE-DEC24.20-O313).
 */
@RequiresApi(33)
fun applyDefaultLanguage(context: Context) {
    val prefs = context.createDeviceProtectedStorageContext().getSharedPreferences(LANGUAGE_PREFS, Context.MODE_PRIVATE)
    val isApplied = prefs.getBoolean(DEFAULT_APPLIED_KEY, false)
    firstStartLanguage(isApplied, appLanguage(context))?.let { setAppLanguage(context, it) }
    if (!isApplied) prefs.edit().putBoolean(DEFAULT_APPLIED_KEY, true).apply()
}

/** A language's name in itself, capitalised: "English", "עברית". */
fun languageName(locale: Locale): String = locale.getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }

/** The Setup line naming the language: "Language: English", or the phone's. */
@Composable
fun languageLineText(language: AppLanguage): String =
    textResource(R.string.setup_language, language.locale?.let(::languageName) ?: stringResource(R.string.setup_language_phone))

/** The tags of Setup's language row and of the language dialog, for tests. */
const val LANGUAGE_ROW_TAG = "language_row"
const val LANGUAGE_DIALOG_TAG = "language_dialog"

/** Setup's language choice (ISSUE-DEC21.6-O259): picking a language saves it and closes the dialog. */
@Composable
fun LanguageDialog(current: AppLanguage, onChoose: (AppLanguage) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag(LANGUAGE_DIALOG_TAG),
        title = { Text(stringResource(R.string.language_title)) },
        text = {
            Column(Modifier.selectableGroup()) {
                AppLanguage.entries.forEach { option ->
                    val label = option.locale?.let(::languageName) ?: stringResource(R.string.language_phone)
                    ChoiceRow(label, option == current) { onChoose(option) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

/** One radio choice of a dialog, the whole row tappable. */
@Composable
fun ChoiceRow(label: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected = selected, onClick = onSelect, role = Role.RadioButton).padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, modifier = Modifier.padding(start = 8.dp))
    }
}
