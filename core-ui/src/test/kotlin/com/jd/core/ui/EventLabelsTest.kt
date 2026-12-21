package com.jd.core.ui

import com.jd.core.shared.EventFilter
import com.jd.core.shared.EventLevel
import com.jd.core.shared.EventSource
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The Events list's filter, phone and level names come from strings.xml (ISSUE-NOV25.22-O152); in English they are the
 * names the exported events file and the logs use, so the list and its file agree.
 */
class EventLabelsTest {

    private val texts = StringsXmlTexts(listOf(R.string::class.java), listOf("core-ui"))

    @Test
    fun filterNamesAreTheEnglishLabels() {
        assertEquals(EventFilter.entries.map { it.label }, EventFilter.entries.map { texts.get(filterLabel(it)) })
    }

    @Test
    fun phoneNamesAreTheEnglishLabels() {
        assertEquals(EventSource.entries.map { it.label }, EventSource.entries.map { texts.get(sourceLabel(it)) })
    }

    @Test
    fun levelNamesAreTheEnglishOnes() {
        assertEquals(EventLevel.entries.map { it.name }, EventLevel.entries.map { texts.get(levelLabel(it)) })
    }
}
