package com.jd.core.shared

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

/** ISSUE-DEC15.7-O245: every line goes to the platform delegate with its level; none is kept. */
class SystemLoggerTest {

    @After
    fun clearDelegate() {
        SystemLogger.logDelegate = null
    }

    @Test
    fun eachLevelReachesTheDelegate() {
        val lines = mutableListOf<Triple<String, String, String>>()
        SystemLogger.logDelegate = { level, tag, message -> lines += Triple(level, tag, message) }

        SystemLogger.i("A", "info")
        SystemLogger.w("B", "warn")
        SystemLogger.e("C", "error")
        SystemLogger.log("D", "D-tag", "debug")

        assertEquals(
            listOf(
                Triple("I", "A", "info"),
                Triple("W", "B", "warn"),
                Triple("E", "C", "error"),
                Triple("D", "D-tag", "debug")
            ),
            lines
        )
    }

    @Test
    fun withoutDelegateALineIsDroppedSafely() {
        SystemLogger.logDelegate = null
        SystemLogger.i("A", "no delegate") // Must not throw.
    }
}
