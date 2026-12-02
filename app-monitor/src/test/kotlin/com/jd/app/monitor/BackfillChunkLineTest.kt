package com.jd.app.monitor

import com.jd.core.shared.LocationUpdate
import org.junit.Assert.assertEquals
import org.junit.Test

/** ISSUE-NOV22.5-O133 (244.3): a backfill chunk's log line counts the rows that carry the light. */
class BackfillChunkLineTest {

    @Test
    fun countsTheRowsWithLight() {
        val rows = listOf(
            LocationUpdate(sequenceId = 1, lightLux = 212f),
            LocationUpdate(sequenceId = 2, lightLux = null),
            LocationUpdate(sequenceId = 3, lightLux = 0f)
        )
        assertEquals("Received backfill chunk for req: r1, 3 rows, 2 with light", backfillChunkLine("r1", rows))
    }

    @Test
    fun anEmptyChunkCountsNone() {
        assertEquals("Received backfill chunk for req: r2, 0 rows, 0 with light", backfillChunkLine("r2", emptyList()))
    }
}
