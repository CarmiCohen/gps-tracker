package com.jd.core.ui

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext

/**
 * A text of strings.xml by its id, passed to the functions that build screen texts, so they work in the app (from the
 * resources, in the phone's language) and in a unit test (from the strings.xml files) (ISSUE-NOV25.22-O152).
 */
fun interface Texts {
    fun get(@StringRes id: Int, vararg args: Any): String
}

/** The texts of this context's resources. */
fun Context.texts(): Texts = Texts { id, args -> getString(id, *args) }

/** The texts of the current screen, renewed when its configuration (the language) changes. */
@Composable
fun rememberTexts(): Texts {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(context, configuration) { context.texts() }
}
