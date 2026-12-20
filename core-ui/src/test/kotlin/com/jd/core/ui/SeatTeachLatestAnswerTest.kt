package com.jd.core.ui

import com.jd.core.shared.EventEntry
import com.jd.core.shared.EventLevel
import com.jd.core.shared.EventSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-DEC10.2-O230: the teach page's line under its buttons shows the newest answer; texts from strings.xml (ISSUE-NOV25.22-O152). */
class SeatTeachLatestAnswerTest {
    private val texts = StringsXmlTexts(listOf(R.string::class.java), listOf("core-ui"))

    private fun answer(atMs: Long, message: String) = EventEntry("e$atMs", atMs, EventSource.SENSOR, EventLevel.INFO, message, kind = "SEAT_TEACH:SIT")

    @Test
    fun `the newest answer is shown`() {
        val line = seatTeachLatestAnswer(listOf(answer(2_000L, "Taught: sit, new"), answer(1_000L, "Taught: sit, old")), tapped = true, texts)
        assertTrue(line, line.startsWith("Latest answer: "))
        assertTrue(line, line.endsWith("  Taught: sit, new"))
    }

    @Test
    fun `before any answer it says what to expect`() {
        assertEquals("Latest answer: none yet.", seatTeachLatestAnswer(emptyList(), tapped = false, texts))
        assertEquals(
            "No answer yet: the Sensor answers about 10 s after a tap; none at all means it is offline or older than Dec9.1.",
            seatTeachLatestAnswer(emptyList(), tapped = true, texts)
        )
    }
}
