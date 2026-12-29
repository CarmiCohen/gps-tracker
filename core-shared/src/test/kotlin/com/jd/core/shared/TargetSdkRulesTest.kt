package com.jd.core.shared

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * ISSUE-DEC27.16-O352 (28): both apps target SDK 36, whose rules on an Android 16 phone are: predictive back
 * (`onBackPressed` is not called and `KEYCODE_BACK` not dispatched, so back goes through the activity's
 * `OnBackPressedDispatcher`, i.e. Compose's `BackHandler`), no edge-to-edge opt-out, orientation and resizability
 * limits ignored on screens of 600 dp and more, at most one missed `scheduleAtFixedRate` run, `elegantTextHeight`
 * ignored and `BODY_SENSORS` replaced by health permissions. These checks keep code relying on the old behaviour out.
 */
class TargetSdkRulesTest {

    private val modules = listOf("app-sensor", "app-monitor", "core-ui", "core-network", "core-shared")

    private fun mainFiles(module: String, extensions: Set<String>) =
        File("../$module/src/main").walkTopDown().filter { it.isFile && it.extension in extensions }.toList()

    private val sources = modules.flatMap { mainFiles(it, setOf("kt", "java")) }
    private val xml = modules.flatMap { mainFiles(it, setOf("xml")) }

    /** The files among [files] whose text matches [pattern], by name. */
    private fun offenders(files: List<File>, pattern: Regex) =
        files.filter { pattern.containsMatchIn(it.readText(Charsets.UTF_8)) }.map { it.name }

    @Test
    fun theScanSeesBothAppsSourcesAndManifests() {
        assertTrue(sources.any { it.name == "SensorService.kt" } && sources.any { it.name == "MonitorActivity.kt" })
        for (app in listOf("app-sensor", "app-monitor")) {
            assertTrue(xml.any { it.path.replace('\\', '/').endsWith("$app/src/main/AndroidManifest.xml") }, "$app's manifest not scanned")
        }
    }

    @Test
    fun backIsHandledOnlyThroughTheDispatcher() {
        assertEquals(emptyList(), offenders(sources, Regex("""fun\s+onBackPressed\s*\(|KEYCODE_BACK""")),
            "Android 16 neither calls onBackPressed nor dispatches KEYCODE_BACK; use BackHandler")
        assertEquals(emptyList(), offenders(xml, Regex("""enableOnBackInvokedCallback\s*=\s*"false"""")),
            "an opt-out of predictive back hides the Android 16 behaviour the apps are built for")
        assertTrue(offenders(sources, Regex("""\bBackHandler\b""")).isNotEmpty(), "the apps' back handling was expected in BackHandler")
    }

    @Test
    fun noEdgeToEdgeOptOut() {
        assertEquals(emptyList(), offenders(xml + sources, Regex("""windowOptOutEdgeToEdgeEnforcement""")))
    }

    @Test
    fun noOrientationOrResizabilityLimits() {
        assertEquals(emptyList(), offenders(xml, Regex(
            """screenOrientation|resizeableActivity|minAspectRatio|maxAspectRatio|PROPERTY_COMPAT_ALLOW_RESTRICTED_RESIZABILITY"""
        )), "Android 16 ignores these on large screens; lay the screens out for any size")
        assertEquals(emptyList(), offenders(sources, Regex("""setRequestedOrientation|requestedOrientation\s*=""")))
    }

    @Test
    fun noFixedRateExecutorOrRetiredTextAndSensorApis() {
        assertEquals(emptyList(), offenders(sources, Regex("""scheduleAtFixedRate""")),
            "Android 16 runs at most one missed fixed-rate execution; use a coroutine loop")
        assertEquals(emptyList(), offenders(xml + sources, Regex("""elegantTextHeight""")))
        assertEquals(emptyList(), offenders(xml, Regex("""BODY_SENSORS""")))
    }
}
