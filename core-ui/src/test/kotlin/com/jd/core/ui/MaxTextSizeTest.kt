package com.jd.core.ui

import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Test

/** ISSUE-DEC24.10-O303: the map in landscape draws no text above 10 sp, at any system font scale. */
class MaxTextSizeTest {

    @Test
    fun aLargeTextOrALargeFontScaleIsCappedAtTenSpOnScreen() {
        assertEquals(10f, capTextSize(18.sp, 10f, fontScale = 1f).value, 0.001f)
        val scaled = capTextSize(10.sp, 10f, fontScale = 1.3f)
        assertEquals("10 sp at scale 1.3 would show as 13", 10f, scaled.value * 1.3f, 0.001f)
        assertEquals(10f, capTextSize(24.sp, 10f, fontScale = 1.3f).value * 1.3f, 0.001f)
    }

    @Test
    fun aSmallTextOrNoLimitKeepsItsSize() {
        assertEquals(6.sp, capTextSize(6.sp, 10f, fontScale = 1.3f))
        assertEquals(18.sp, capTextSize(18.sp, null, fontScale = 1.3f))
        assertEquals(1.2f, capTextSize(TextUnit(1.2f, TextUnitType.Em), 10f, 1.3f).value, 0f)
    }
}
