package com.jd.core.shared

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-NOV5.0-O7: (0,0) is the one "no position" marker, and only (0,0). */
class PositionTest {

    @Test
    fun zeroZeroIsNoPosition() {
        assertFalse(isKnownPosition(0.0, 0.0))
        assertFalse(LocationUpdate(status = RowStatus.NO_FIX).hasPosition())
        assertFalse(TrailPoint(1L, 0.0, 0.0, 0f, RowStatus.NO_FIX).hasPosition())
    }

    @Test
    fun onePositiveOrNegativeCoordinateIsAPosition() {
        assertTrue("on the equator", isKnownPosition(0.0, 34.8))
        assertTrue("on the prime meridian", isKnownPosition(51.5, 0.0))
        assertTrue(isKnownPosition(-33.9, -70.6))
        assertTrue(LocationUpdate(lat = 32.08, lng = 34.78).hasPosition())
    }

    @Test
    fun aRowWithoutAPositionIsNotALinePoint() {
        assertFalse(TrailPoint(1L, 0.0, 0.0, 5f, RowStatus.VALID).isLinePoint())
        assertTrue(TrailPoint(1L, 32.08, 34.78, 5f, RowStatus.VALID).isLinePoint())
    }

    @Test
    fun theNewestRowSectionShowsNoFixWithoutAPosition() {
        val section = newestRowSection(LocationUpdate(timestamp = 1_000L, status = RowStatus.NO_FIX), nowMs = 2_000L, isStale = false)
        assertTrue(section.lines.any { it.label == "Fix" && it.value == "None" })
        assertFalse(section.lines.any { it.label == "Position" })
    }
}
