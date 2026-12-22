package com.jd.core.ui

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** Text arguments are isolated on a right-to-left screen only, so `23 h 58 min` keeps its order in Hebrew (ISSUE-NOV25.22-O152). */
class BidiArgsTest {

    @Test
    fun rightToLeftIsolatesEachTextArgument() {
        val args = arrayOf<Any>("23 h 58 min", "https://relay.example.com", 3)
        assertArrayEquals(
            arrayOf<Any>("⁨23 h 58 min⁩", "⁨https://relay.example.com⁩", 3),
            bidiArgs(rtl = true, args)
        )
    }

    @Test
    fun aSingleNumberStaysJoinedToTheUnitAfterIt() {
        val args = arrayOf<Any>("100", "-3.5", "1,234", "32.6, 35.3")
        assertArrayEquals(arrayOf<Any>("100", "-3.5", "1,234", "⁨32.6, 35.3⁩"), bidiArgs(rtl = true, args))
    }

    @Test
    fun leftToRightKeepsTheArgumentsAsTheyAre() {
        val args = arrayOf<Any>("23 h 58 min", 3)
        assertSame(args, bidiArgs(rtl = false, args))
    }
}
