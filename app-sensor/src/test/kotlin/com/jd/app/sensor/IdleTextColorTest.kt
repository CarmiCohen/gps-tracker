package com.jd.app.sensor

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

/** The locked screen's "System Idle" stays readable in both themes (ISSUE-DEC22.6-O262). */
class IdleTextColorTest {

    private fun contrast(text: Color, background: Color): Float {
        val shown = text.compositeOver(background).luminance()
        val back = background.luminance()
        return (maxOf(shown, back) + 0.05f) / (minOf(shown, back) + 0.05f)
    }

    @Test
    fun `System Idle reads at the normal text contrast in a dark and a light theme`() {
        val dark = contrast(idleTextColor(Color.White), Color(0xFF121212))
        val light = contrast(idleTextColor(Color.Black), Color.White)
        assertTrue("Dark theme: $dark", dark >= 4.5f)
        assertTrue("Light theme: $light", light >= 4.5f)
    }

    @Test
    fun `the old faint gray was below it`() {
        assertTrue(contrast(Color.Gray.copy(alpha = 0.2f), Color(0xFF121212)) < 1.5f)
    }
}
