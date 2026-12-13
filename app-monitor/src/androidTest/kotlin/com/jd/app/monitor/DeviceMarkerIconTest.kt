package com.jd.app.monitor

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** A current dot in the device color, an old one gray with its label under it, anchored on the dot (ISSUE-DEC13.1-O233). */
@RunWith(AndroidJUnit4::class)
class DeviceMarkerIconTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dotPx = (DEVICE_DOT_SIZE_DP * context.resources.displayMetrics.density).toInt()

    @Test
    fun currentDotIsInTheDeviceColorWithoutALabel() {
        val icon = deviceMarkerIcon(context, SENSOR_MARKER_COLOR)
        val bitmap = icon.drawable.bitmap

        assertEquals(dotPx, bitmap.width)
        assertEquals(dotPx, bitmap.height)
        assertEquals(SENSOR_MARKER_COLOR, bitmap.getPixel(dotPx / 2, dotPx / 2))
        assertEquals(0.5f, icon.anchorV, 0.001f)
    }

    @Test
    fun oldDotIsGrayWithItsLabelUnderIt() {
        val icon = deviceMarkerIcon(context, SENSOR_MARKER_COLOR, MarkerLook(isStale = true, label = "Last seen 3 h 07 min ago"))
        val bitmap = icon.drawable.bitmap
        val cx = bitmap.width / 2

        assertTrue("the label widens the icon", bitmap.width > dotPx)
        assertTrue("the label is under the dot", bitmap.height > dotPx)
        assertEquals(STALE_MARKER_COLOR, bitmap.getPixel(cx, dotPx / 2))
        // The anchor stays on the dot's center, so the dot keeps sitting on the position.
        assertEquals(dotPx / 2f / bitmap.height, icon.anchorV, 0.001f)
        val labelHasInk = (dotPx until bitmap.height).any { y -> (0 until bitmap.width).any { x -> bitmap.getPixel(x, y) ushr 24 != 0 } }
        assertTrue("the label is drawn", labelHasInk)
    }
}
