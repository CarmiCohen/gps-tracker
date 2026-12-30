package com.jd.core.shared

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * ISSUE-DEC2.0-O189: from targetSdk 35 Android draws every window edge-to-edge and ignores the system bar colours.
 * Each activity therefore turns edge-to-edge on itself before `setContent` (so the navigation bar's icons are
 * chosen, not left to the theme), core-ui's `SystemBarsFrame` keeps the screens in the safe area, and an activity
 * with a text field resizes for the keyboard. These checks keep a new activity or a colour write from slipping in.
 */
class EdgeToEdgeSetupTest {

    private val apps = listOf("app-sensor", "app-monitor")

    private fun mainSources(module: String) =
        File("../$module/src/main").walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    private fun manifest(module: String) = File("../$module/src/main/AndroidManifest.xml").readText(Charsets.UTF_8)

    /** The activity classes of [module]: the Kotlin classes extending `ComponentActivity`, with their source. */
    private fun activities(module: String): Map<String, String> = mainSources(module).flatMap { file ->
        val text = file.readText(Charsets.UTF_8)
        Regex("""class\s+(\w+)\s*:\s*ComponentActivity\(\)""").findAll(text).map { it.groupValues[1] to text }.toList()
    }.toMap()

    /** The `<activity>` element of [name] in [manifest]. */
    private fun activityElement(manifest: String, name: String): String =
        Regex("""<activity\b[^>]*android:name="\.$name"[^>]*>""").find(manifest)?.value
            ?: error("$name is not declared in the manifest")

    @Test
    fun bothAppsTargetSdk36() {
        for (module in apps) {
            val script = File("../$module/build.gradle.kts").readText(Charsets.UTF_8)
            val target = Regex("""targetSdk\s*=\s*(\d+)""").find(script)?.groupValues?.get(1)?.toInt()
            val compile = Regex("""compileSdk\s*=\s*(\d+)""").find(script)?.groupValues?.get(1)?.toInt()
            assertEquals(36, target, "$module must target SDK 36 (O352; edge-to-edge since 35, O189)")
            assertTrue(compile != null && compile >= 35, "$module compiles against SDK $compile, below its target $target")
        }
    }

    @Test
    fun everyActivityEnablesEdgeToEdgeBeforeSetContent() {
        val all = apps.flatMap { activities(it).entries }
        assertEquals(setOf("AdminActivity", "MonitorActivity", "AlarmOverlayActivity"), all.map { it.key }.toSet())
        for ((name, source) in all) {
            val enable = source.indexOf("enableAppEdgeToEdge()")
            val content = source.indexOf("setContent {")
            assertTrue(enable in 0 until content, "$name must call enableAppEdgeToEdge() before setContent")
            // Each names its phone's colour for the shared pages (ISSUE-DEC24.2-O291): the default is the Monitor's.
            assertTrue("RevolutionTheme(appColor = " in source, "$name must lay its screens out in RevolutionTheme's safe area")
        }
    }

    @Test
    fun activitiesWithTextFieldsResizeForTheKeyboard() {
        val withFields = mapOf("app-monitor" to "MonitorActivity", "app-sensor" to "AdminActivity")
        // Where an activity's fields are written when not in its own file: a screen it shows (ISSUE-DEC27.16-O352 (19)).
        val fieldScreens = mapOf("MonitorActivity" to "PairingWizard")
        for ((module, name) in withFields) {
            val source = activities(module).getValue(name)
            val fieldSource = fieldScreens[name]?.let { screen ->
                assertTrue("$screen(" in source, "$name was expected to show $screen")
                mainSources(module).single { it.nameWithoutExtension == screen }.readText(Charsets.UTF_8)
            } ?: source
            assertTrue("TextField(" in fieldSource, "$name was expected to hold a text field")
            assertTrue(
                "android:windowSoftInputMode=\"adjustResize\"" in activityElement(manifest(module), name),
                "$name has text fields, so it must resize for the keyboard"
            )
        }
    }

    @Test
    fun noSourceSetsSystemBarColours() {
        val modules = apps + "core-ui"
        for (file in modules.flatMap { mainSources(it) }) {
            val text = file.readText(Charsets.UTF_8)
            assertTrue(
                !Regex("""\.(statusBarColor|navigationBarColor)\s*=""").containsMatchIn(text),
                "${file.name} sets a system bar colour, which targetSdk 35 ignores; draw it in SystemBarsFrame"
            )
        }
    }

    @Test
    fun themeLaysScreensOutInTheSafeArea() {
        val theme = File("../core-ui/src/main/kotlin/com/jd/core/ui/Theme.kt").readText(Charsets.UTF_8)
        assertTrue("SystemBarsFrame(statusBarColor = colorScheme.primary" in theme, "RevolutionTheme must wrap the screens in SystemBarsFrame")
        assertTrue(".safeDrawingPadding()" in theme, "SystemBarsFrame must pad its content by the safe drawing insets")
    }
}
