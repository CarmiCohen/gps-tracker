package com.jd.core.ui

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * ISSUE-DEC25.8-O320: system broadcasts are registered without ContextCompat's unexported flag below Android 13, where
 * it makes the receiver require the app's own permission and the phone process's SIM_STATE_CHANGED is dropped. The
 * guard scans the apps' sources; Gradle does not track them as inputs of this test, so run it with --rerun.
 */
class SystemReceiverTest {

    @Test
    fun belowAndroid13TheReceiverIsRegisteredWithoutAFlag() {
        assertNull(systemReceiverFlag(26))
        assertNull(systemReceiverFlag(31))
        assertNull(systemReceiverFlag(32))
    }

    @Test
    fun fromAndroid13TheReceiverIsUnexported() {
        assertEquals(Context.RECEIVER_NOT_EXPORTED, systemReceiverFlag(33))
        assertEquals(Context.RECEIVER_NOT_EXPORTED, systemReceiverFlag(35))
    }

    @Test
    fun noAppRegistersWithContextCompatsUnexportedFlag() {
        val files = listOf("app-sensor", "app-monitor", "core-network", "core-ui")
            .flatMap { File("../$it/src/main").walkTopDown().filter { f -> f.extension == "kt" }.toList() }
        assertTrue(files.any { it.name == "SensorService.kt" })
        val hits = files.flatMap { file ->
            file.readLines().filter { "ContextCompat.RECEIVER_NOT_EXPORTED" in it }.map { "${file.name}: ${it.trim()}" }
        }
        assertEquals("Use registerSystemReceiver for system broadcasts", emptyList<String>(), hits)
    }
}
