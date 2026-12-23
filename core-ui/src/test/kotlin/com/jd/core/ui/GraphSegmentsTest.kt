package com.jd.core.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** ISSUE-DEC22.10-O267: the pieces of a graph's line reaching a spike above the scale are drawn dashed. */
class GraphSegmentsTest {

    @Test
    fun `the pieces to and from a point above the top are dashed, the rest solid`() {
        val segments = graphSegments(listOf(200f, 400f, 9555f, 500f, 300f), top = 600f)
        assertEquals(
            listOf(GraphSegment(0, 1, false), GraphSegment(1, 2, true), GraphSegment(2, 3, true), GraphSegment(3, 4, false)),
            segments
        )
    }

    @Test
    fun `a gap breaks the line and a point at the top is not above it`() {
        assertEquals(listOf(GraphSegment(2, 3, false)), graphSegments(listOf(100f, null, 600f, 500f), top = 600f))
        assertEquals(emptyList<GraphSegment>(), graphSegments(listOf(9000f), top = 600f))
    }
}
