package com.jd.core.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Every ID and relay-address field is an [IdentifierTextField] (ISSUE-DEC30.1-O375): a plain value-based TextField let
 * Gboard write its word in progress a second time ("S-S2S-S21"). Gradle does not track the scanned files as inputs of
 * this test, so run it with --rerun.
 */
class IdentifierFieldGuardTest {

    private val plainTextField = Regex("(?<![A-Za-z])(Outlined)?TextField\\(")

    private val identifierScreens = listOf(
        "../app-sensor/src/main/kotlin/com/jd/app/sensor/SensorIdChoice.kt",
        "../app-sensor/src/main/kotlin/com/jd/app/sensor/AdminActivity.kt",
        "../app-monitor/src/main/kotlin/com/jd/app/monitor/PairingWizard.kt",
        "../app-monitor/src/main/kotlin/com/jd/app/monitor/MonitorSetupDialog.kt"
    ).map(::File)

    @Test
    fun theScreensAreScannedAndUseTheIdentifierField() {
        identifierScreens.forEach { file ->
            assertTrue("${file.path} exists", file.isFile)
            assertTrue("${file.name} uses IdentifierTextField", file.readText().contains("IdentifierTextField("))
        }
    }

    @Test
    fun patternFindsAPlainTextField() {
        assertTrue(plainTextField.containsMatchIn("        TextField(value = text, onValueChange = {})"))
        assertTrue(plainTextField.containsMatchIn("OutlinedTextField("))
        assertTrue(!plainTextField.containsMatchIn("com.jd.core.ui.IdentifierTextField("))
    }

    @Test
    fun noIdOrAddressScreenUsesAPlainTextField() {
        val found = identifierScreens.flatMap { file ->
            file.readLines().filter(plainTextField::containsMatchIn).map { "${file.name}: ${it.trim()}" }
        }

        assertEquals(emptyList<String>(), found)
    }
}
