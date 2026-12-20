package com.jd.core.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** The unit tests' text lookup reads strings.xml as Android does (ISSUE-NOV25.22-O152). */
class StringsXmlTextsTest {

    private val texts = StringsXmlTexts(listOf(R.string::class.java), listOf("core-ui"))

    @Test
    fun unescapesAsAndroidDoes() {
        assertEquals("the relay's limit", StringsXmlTexts.unescape("the relay\\'s limit"))
        assertEquals("a\nb", StringsXmlTexts.unescape("a\\nb"))
        assertEquals("one space", StringsXmlTexts.unescape("  one \n   space  "))
        assertEquals("kept  two", StringsXmlTexts.unescape("\"kept  two\""))
        assertEquals("ends with a line\n", StringsXmlTexts.unescape("ends with a line\\n"))
    }

    @Test
    fun formatsArgumentsLikeGetString() {
        assertEquals("1. Location", texts.get(R.string.setup_location_title, 1))
        assertEquals("Volume: 80% loud", texts.get(R.string.sound_volume_value, 80, "loud"))
    }

    @Test
    fun everyStringOfTheModuleIsFound() {
        R.string::class.java.fields.forEach { texts.get(it.getInt(null)) }
    }
}
