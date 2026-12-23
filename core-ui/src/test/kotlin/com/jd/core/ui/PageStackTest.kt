package com.jd.core.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Back closes only the top page, so it returns one level up, not to the main screen (ISSUE-DEC23.16-O271). */
class PageStackTest {

    private enum class Page { SETUP, SETTINGS, ALERTS, EVENTS, INFO, GRAPHS }

    @Test
    fun aSetupSubPageReturnsToSetupThenToTheMainScreen() {
        val stack = PageStack<Page>()
        stack.open(Page.SETUP)
        stack.open(Page.SETTINGS)
        stack.open(Page.ALERTS)
        stack.back()
        assertEquals(Page.SETTINGS, stack.top)
        stack.back()
        assertEquals(Page.SETUP, stack.top)
        stack.back()
        assertNull(stack.top)
    }

    @Test
    fun aPageReachedByAHeaderIconReturnsToThePageBefore() {
        val stack = PageStack<Page>()
        stack.open(Page.EVENTS)
        stack.open(Page.INFO)
        stack.open(Page.GRAPHS)
        stack.back()
        assertEquals(Page.INFO, stack.top)
        stack.back()
        assertEquals(Page.EVENTS, stack.top)
    }

    @Test
    fun reopeningAnEarlierPageGoesBackToItWithoutALoop() {
        val stack = PageStack<Page>()
        stack.open(Page.EVENTS)
        stack.open(Page.INFO)
        stack.open(Page.EVENTS)
        assertEquals(listOf(Page.EVENTS), stack.pages)
        stack.open(Page.EVENTS)
        assertEquals(listOf(Page.EVENTS), stack.pages)
    }

    @Test
    fun theMainScreenIconClosesEveryPage() {
        val stack = PageStack(listOf(Page.EVENTS, Page.GRAPHS))
        stack.clear()
        assertNull(stack.top)
        assertFalse(Page.EVENTS in stack)
    }

    @Test
    fun aPageCoveredByAnotherStaysOpenBelowIt() {
        val stack = PageStack<Page>()
        stack.open(Page.EVENTS)
        stack.open(Page.GRAPHS)
        assertTrue(Page.EVENTS in stack)
        assertEquals(Page.GRAPHS, stack.top)
    }

    @Test
    fun backOnTheMainScreenStaysThere() {
        val stack = PageStack<Page>()
        stack.back()
        assertNull(stack.top)
    }
}
