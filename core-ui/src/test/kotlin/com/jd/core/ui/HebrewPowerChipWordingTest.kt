package com.jd.core.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The Monitor's chip for a Sensor whose charger was pulled says the power is disconnected, not that the phone is off. */
class HebrewPowerChipWordingTest {

    private val hebrew = File("../app-monitor/src/main/res/values-iw/strings.xml").readText(Charsets.UTF_8)

    @Test
    fun thePowerChipSaysPowerDisconnected() {
        assertTrue(hebrew.contains("<string name=\"chip_power_off\">חשמל מנותק</string>"))
    }
}
