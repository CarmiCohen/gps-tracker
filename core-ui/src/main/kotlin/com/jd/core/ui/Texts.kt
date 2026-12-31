package com.jd.core.ui

import android.content.Context
import android.view.View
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

/** First strong isolate and its end: the text between them takes its direction from its own first letter. */
internal const val FIRST_STRONG_ISOLATE = '⁨'
internal const val POP_DIRECTIONAL_ISOLATE = '⁩'

/** A single number such as `100` or `-3.5`: it keeps its order anyway, and stays joined to a unit after it (`%1$s%%`). */
private val singleNumber = Regex("[-+−]?\\d[\\d.,]*")

/**
 * On a right-to-left screen each text argument is isolated, so a value such as `23 h 58 min`, a URL or `32.6, 35.3`
 * keeps its own order inside a Hebrew sentence instead of being split by it (ISSUE-NOV25.22-O152).
 */
internal fun bidiArgs(rtl: Boolean, args: Array<out Any>): Array<out Any> =
    if (!rtl) args
    else Array(args.size) { i ->
        args[i].let { if (it is CharSequence && !singleNumber.matches(it)) "$FIRST_STRONG_ISOLATE$it$POP_DIRECTIONAL_ISOLATE" else it }
    }

/**
 * [text] without an isolate that spans all of it (a text that is one argument, `%1$s`): it has no neighbours to keep
 * apart, and a first-strong direction skips an isolate's content, so a Hebrew value would read left to right
 * (ISSUE-DEC29.1-O365).
 */
internal fun withoutWholeIsolate(text: String): String {
    if (text.length < 2 || text.first() != FIRST_STRONG_ISOLATE || text.last() != POP_DIRECTIONAL_ISOLATE) return text
    var depth = 0
    for (i in 0 until text.length - 1) {
        when (text[i]) {
            FIRST_STRONG_ISOLATE -> depth++
            POP_DIRECTIONAL_ISOLATE -> if (--depth == 0) return text // The first isolate ends before the text does.
        }
    }
    return text.substring(1, text.length - 1)
}

/** The texts of this context's resources. */
fun Context.texts(): Texts = texts(rtl = resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL)

/** The texts of this context's resources as on a screen of this direction. */
internal fun Context.texts(rtl: Boolean): Texts =
    Texts { id, args -> withoutWholeIsolate(getString(id, *bidiArgs(rtl, args))) }

/** The texts of the current screen, renewed when its configuration (the language) changes. */
@Composable
fun rememberTexts(): Texts {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(context, configuration) { context.texts() }
}

/** A strings.xml text with arguments, isolated on a right-to-left screen: use it instead of `stringResource(id, args)`. */
@Composable
fun textResource(@StringRes id: Int, vararg args: Any): String = rememberTexts().get(id, *args)
