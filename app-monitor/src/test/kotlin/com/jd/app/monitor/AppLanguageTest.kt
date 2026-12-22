package com.jd.app.monitor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

/** The Setup's language row and dialog (ISSUE-NOV25.22-O152, ISSUE-DEC21.6-O259). */
class AppLanguageTest {

    @Test
    fun aLanguageIsNamedInItself() {
        assertEquals("English", languageName(Locale.forLanguageTag("en")))
        assertEquals("עברית", languageName(Locale.forLanguageTag("iw")))
        assertEquals("עברית", languageName(Locale.forLanguageTag("he")))
    }

    @Test
    fun eachChoiceReadsBackFromTheLocaleListItSaves() {
        AppLanguage.entries.forEach { assertEquals(it, AppLanguage.of(it.tags)) }
        assertEquals("", AppLanguage.PHONE.tags)
        assertNull(AppLanguage.PHONE.locale)
        assertEquals("English", languageName(AppLanguage.ENGLISH.locale!!))
        assertEquals("עברית", languageName(AppLanguage.HEBREW.locale!!))
    }

    @Test
    fun aRegionChosenOnAndroidsPageCountsAsItsLanguage() {
        assertEquals(AppLanguage.ENGLISH, AppLanguage.of("en-AU"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.of("en-GB,iw"))
        assertEquals(AppLanguage.HEBREW, AppLanguage.of("he-IL"))
        assertEquals(AppLanguage.HEBREW, AppLanguage.of("iw-IL"))
        assertEquals(AppLanguage.PHONE, AppLanguage.of("fr-FR"))
    }
}
