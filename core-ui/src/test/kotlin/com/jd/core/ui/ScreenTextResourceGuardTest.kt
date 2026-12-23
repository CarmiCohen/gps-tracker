package com.jd.core.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The apps' and the shared screens' texts come from strings.xml, so a translation can be added (ISSUE-NOV25.22-O152,
 * the Sensor's since ISSUE-DEC23.2-O272): no screen, dialog, notification or toast call in app-monitor, app-sensor or
 * core-ui is given an English literal. Texts built by
 * tested functions (setup steps, chips, HUD values) and core-shared's texts are not covered yet. Gradle does not track
 * these files as inputs of this test, so run it with --rerun.
 */
class ScreenTextResourceGuardTest {

    private val modules = listOf("app-monitor", "app-sensor", "core-ui")

    /** A call that puts its text on the screen, then its string literal. */
    private val screenLiteral = Regex(
        "(?:\\bText\\(|\\btext = |\\btitle = |\\bsubtitle = |\\blabel = |contentDescription = |buttonText = |" +
            "\\bdescription = |saveLabel = |\\bdetail = |setContentTitle\\(|setContentText\\(|Toast\\.makeText\\(\\w+, |" +
            "AlarmToggle\\(|AlarmCheckbox\\(|SetupGroupHeader\\(|Legend\\(|EventChip\\(|CommandButton\\(|" +
            "SetupIdentityRow\\(|MenuBarIcon\\([^,]+, |NotificationChannel\\([^,]+, )\"((?:[^\"\\\\]|\\\\.)*)\""
    )

    /** Units and symbols that stay as they are in every language. */
    private val allowed = setOf("%.1f dB-Hz")


    /** An animation's debug label, such as `MovingAlpha`: never shown. */
    private val animationLabel = Regex("[A-Z][a-z]+[A-Z][A-Za-z]*")

    private fun sources(module: String) =
        File("../$module/src/main/kotlin").walkTopDown().filter { it.extension == "kt" }.toList()

    /** The English words of a line's screen literals; string templates and animation labels do not count. */
    private fun englishLiterals(line: String): List<String> {
        val code = line.trim()
        if (code.startsWith("*") || code.startsWith("//") || code.startsWith("/*")) return emptyList()
        if ("Transition(" in code || "animate" in code) return emptyList()
        return screenLiteral.findAll(code).map { it.groupValues[1] }
            .filter { it !in allowed && !animationLabel.matches(it) }
            .filter { Regex("[A-Za-z]{2,}").containsMatchIn(it.replace(Regex("\\$\\{[^}]*\\}|\\$\\w+"), "")) }
            .toList()
    }

    @Test
    fun everyModuleIsScanned() {
        modules.forEach { assertTrue("No sources found in $it", sources(it).isNotEmpty()) }
    }

    @Test
    fun patternFindsAScreenLiteralAndNotAResourceOrATemplate() {
        assertEquals(listOf("Cancel"), englishLiterals("""TextButton(onClick = onDismiss) { Text("Cancel") }"""))
        assertEquals(listOf("ALARM"), englishLiterals("""            .setContentTitle("ALARM")"""))
        assertEquals(listOf("Setup"), englishLiterals("""MenuBarIcon(Icons.Default.Build, "Setup", MonitorPurple, onSetup, share)"""))
        assertTrue(englishLiterals("""Text(stringResource(R.string.cancel))""").isEmpty())
        assertTrue(englishLiterals("""warnings.forEach { Text("- ${'$'}it") }""").isEmpty())
        assertTrue(englishLiterals("""MapToolButton(label = stringResource(R.string.map_in), symbol = "+")""").isEmpty())
        assertTrue(englishLiterals("""val pulse = rememberInfiniteTransition(label = "ChipPulse")""").isEmpty())
        assertTrue(englishLiterals("""        label = "MovingAlpha"""").isEmpty())
        assertFalse(englishLiterals(""" * Shows Text("Cancel") in the dialog.""").isNotEmpty())
    }

    @Test
    fun noScreenCallIsGivenAnEnglishLiteral() {
        val found = modules.flatMap(::sources).flatMap { file ->
            file.readLines().flatMapIndexed { i, line -> englishLiterals(line).map { "${file.name}:${i + 1}: \"$it\"" } }
        }

        assertEquals(emptyList<String>(), found)
    }

    /** A text with arguments comes through `textResource` or `Texts`, which keep a value's order on a right-to-left screen. */
    private val unisolatedArgs = Regex("\\b(?:stringResource|getString)\\(R\\.string\\.\\w+,")

    @Test
    fun noTextWithArgumentsBypassesTheIsolation() {
        assertTrue(unisolatedArgs.containsMatchIn("""Text(stringResource(R.string.teach_title, name))"""))
        assertTrue(unisolatedArgs.containsMatchIn("""context.getString(R.string.marker_home, 1)"""))
        assertFalse(unisolatedArgs.containsMatchIn("""Text(stringResource(R.string.cancel))"""))
        val found = modules.flatMap(::sources).filter { it.name != "Texts.kt" }.flatMap { file ->
            file.readLines().mapIndexedNotNull { i, line -> if (unisolatedArgs.containsMatchIn(line)) "${file.name}:${i + 1}" else null }
        }

        assertEquals(emptyList<String>(), found)
    }
}
