package com.jd.app.monitor

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

/** The Setup's language row names the chosen language in itself (ISSUE-NOV25.22-O152). */
class AppLanguageTest {

    @Test
    fun aLanguageIsNamedInItself() {
        assertEquals("English", languageName(Locale.forLanguageTag("en")))
        assertEquals("עברית", languageName(Locale.forLanguageTag("iw")))
        assertEquals("עברית", languageName(Locale.forLanguageTag("he")))
    }
}
