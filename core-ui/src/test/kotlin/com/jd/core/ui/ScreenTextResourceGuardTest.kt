package com.jd.core.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The apps' and the shared screens' texts come from strings.xml, so a translation can be added (ISSUE-NOV25.22-O152,
 * the Sensor's since ISSUE-DEC23.2-O272): no screen, dialog, notification or toast call in app-monitor, app-sensor or
 * core-ui is given an English literal. A call's whole argument is read, over several lines, through `if`/`else`,
 * `when` and `?:`, and any argument named as a text (`actionLabel =`, `confirmText =`) counts. Texts built by tested
 * functions (setup steps, chips, HUD values) and core-shared's texts are not covered here; the events take texts by
 * key only. Gradle does not track these files as inputs of this test, so run it with --rerun.
 */
class ScreenTextResourceGuardTest {

    private val modules = listOf("app-monitor", "app-sensor", "core-ui")

    /** A call whose argument is put on the screen, the argument starting after the match. */
    private val screenCall = Regex(
        "\\b(?:Text|AlarmToggle|AlarmCheckbox|SetupGroupHeader|Legend|EventChip|CommandButton|SetupIdentityRow|" +
            "setContentTitle|setContentText)\\(|Toast\\.makeText\\(\\w+,\\s*|\\bMenuBarIcon\\([^,]+,\\s*|" +
            "\\bNotificationChannel\\([^,]+,\\s*"
    )

    /** An argument or value named as a text: `text =`, `title =`, `actionLabel =`, `contentDescription =`, ... */
    private val textNamed = Regex(
        "\\b\\w*(?:[Tt]ext|[Tt]itle|[Ll]abel|[Dd]escription|[Mm]essage|[Hh]int|[Dd]etail|[Cc]aption|[Pp]laceholder)\\s*=(?!=)\\s*"
    )

    /** Units, symbols and the HUD's LED codes (as `INT`, `SRV`, `GPS`), the same in every language. */
    private val allowed = setOf("%.1f dB-Hz", "TRK", "VWR")

    /** An animation's debug label, such as `MovingAlpha`: never shown. */
    private val animationLabel = Regex("[A-Z][a-z]+[A-Z][A-Za-z]*")

    private fun sources(module: String) =
        File("../$module/src/main/kotlin").walkTopDown().filter { it.extension == "kt" }.toList()

    /** Each English screen literal of [source] with its line number. */
    private fun englishLiterals(source: String): List<Pair<Int, String>> {
        val code = KotlinCode(source)
        fun starts(pattern: Regex) = pattern.findAll(code.text)
            .filterNot { code.isInsideString(it.range.first) }
            .filterNot { m -> code.lineAt(m.range.first).let { "Transition(" in it || "animate" in it } }
            .map { it.range.last + 1 }.toList()
        val literals = starts(screenCall).flatMap { code.argumentLiterals(it, isInCall = true) } +
            starts(textNamed).flatMap { code.argumentLiterals(it, isInCall = false) }
        return literals.distinct().sortedBy { it.first }
            .map { code.lineNumber(it.first) to code.text.substring(it).removeSurrounding("\"\"\"").removeSurrounding("\"") }
            .filter { (_, text) -> text !in allowed && !animationLabel.matches(text) }
            .filter { (_, text) -> Regex("[A-Za-z]{2,}").containsMatchIn(text.replace(Regex("\\$\\{[^}]*\\}|\\$\\w+"), "")) }
    }

    private fun englishWords(source: String) = englishLiterals(source).map { it.second }

    @Test
    fun everyModuleIsScanned() {
        modules.forEach { assertTrue("No sources found in $it", sources(it).isNotEmpty()) }
    }

    @Test
    fun patternFindsAScreenLiteralAndNotAResourceOrATemplate() {
        assertEquals(listOf("Cancel"), englishWords("""TextButton(onClick = onDismiss) { Text("Cancel") }"""))
        assertEquals(listOf("ALARM"), englishWords("""            .setContentTitle("ALARM")"""))
        assertEquals(listOf("Setup"), englishWords("""MenuBarIcon(Icons.Default.Build, "Setup", MonitorPurple, onSetup, share)"""))
        assertTrue(englishWords("""Text(stringResource(R.string.cancel))""").isEmpty())
        assertTrue(englishWords("""warnings.forEach { Text("- ${'$'}it") }""").isEmpty())
        assertTrue(englishWords("""MapToolButton(label = stringResource(R.string.map_in), symbol = "+")""").isEmpty())
        assertTrue(englishWords("""val pulse = rememberInfiniteTransition(label = "ChipPulse")""").isEmpty())
        assertTrue(englishWords("""        label = "MovingAlpha"""").isEmpty())
        assertTrue(englishWords("""/** Shows Text("Cancel") in the dialog. */""").isEmpty())
        assertTrue(englishWords("""Text(x) // Text("Cancel") was here""").isEmpty())
    }

    /** ISSUE-DEC23.2-O272: literals inside a condition's branches, after `?:`, over lines, and in an unlisted text argument. */
    @Test
    fun patternFindsLiteralsInBranchesAndUnlistedTextArguments() {
        assertEquals(listOf("On", "Off"), englishWords("""Text(if (isOn) "On" else "Off")"""))
        assertEquals(listOf("Unknown"), englishWords("""Text(name ?: "Unknown", color = Gray)"""))
        assertEquals(listOf("Armed", "Waiting"), englishWords("Text(\n    if (armed) \"Armed\"\n    else \"Waiting\",\n    fontSize = 12.sp\n)"))
        assertEquals(listOf("Sitting", "Moving"), englishWords("Text(when (state) {\n    State.SIT -> \"Sitting\"\n    else -> \"Moving\"\n})"))
        assertEquals(listOf("Undo"), englishWords("""snackbar.showSnackbar(message = msg, actionLabel = "Undo")"""))
        assertEquals(listOf("Keep"), englishWords("""ConfirmDialog(confirmText = "Keep", onConfirm = onKeep)"""))
        assertEquals(listOf("Close"), englishWords("title = if (wide) stringResource(R.string.close)\n    else \"Close\""))
        assertTrue("A condition's literal is no text", englishWords("""Text(if (mode == "auto") a else b)""").isEmpty())
        assertTrue("A when branch's key is no text", englishWords("Text(when (wire) {\n    \"tilt\" -> a\n    else -> b\n})").isEmpty())
        assertTrue("A nested call's argument is not this call's", englishWords("""Text(format(pattern, "unit"))""").isEmpty())
        assertTrue("A comparison is no argument", englishWords("""if (title == "Main") show()""").isEmpty())
        assertTrue("Inside a string", englishWords("""val s = "the text = shown"""").isEmpty())
    }

    @Test
    fun noScreenCallIsGivenAnEnglishLiteral() {
        val found = modules.flatMap(::sources).flatMap { file ->
            englishLiterals(file.readText()).map { (line, text) -> "${file.name}:$line: \"$text\"" }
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

/**
 * Kotlin source read as far as the guard needs: its comments blanked (newlines kept), its string literals found with
 * their `${...}` templates, and an argument's literals at its own level.
 */
private class KotlinCode(source: String) {
    val text: String = blankComments(source)
    private val strings: List<IntRange> = findStrings()

    fun isInsideString(at: Int): Boolean = strings.any { at in it }

    fun lineNumber(at: Int): Int = text.substring(0, at).count { it == '\n' } + 1

    fun lineAt(at: Int): String = text.substring(text.lastIndexOf('\n', at).let { it + 1 }, text.indexOf('\n', at).let { if (it < 0) text.length else it })

    /**
     * The string literals of the argument starting at [from], up to its `,` or the call's `)`; a named one ([isInCall]
     * false) also ends with its line unless the next goes on with `else` or `?:`. Literals inside nested calls and
     * conditions are left out (a `when`'s braces are not), and so are a `when` branch's key and a compared value.
     */
    fun argumentLiterals(from: Int, isInCall: Boolean): List<IntRange> {
        val found = ArrayList<IntRange>()
        var parens = 0
        var braces = 0
        var i = from
        while (i < text.length) {
            val c = text[i]
            when {
                c == '"' -> {
                    val end = stringEnd(i)
                    if (parens == 0 && !isCompared(i, end)) found += i until end
                    i = end
                    continue
                }
                c == '\'' -> { i = charEnd(i); continue }
                c == '(' || c == '[' -> parens++
                c == ')' || c == ']' -> if (parens == 0) break else parens--
                c == '{' -> braces++
                c == '}' -> if (braces == 0) break else braces--
                c == ',' && parens == 0 && braces == 0 -> break
                c == '\n' && !isInCall && parens == 0 && braces == 0 && !goesOn(i) -> break
            }
            i++
        }
        return found
    }

    /** The line ending at [newline] goes on in the next: it ends in `else`, `?:` or `=`, or the next starts with them. */
    private fun goesOn(newline: Int): Boolean {
        val before = text.substring(text.lastIndexOf('\n', newline - 1) + 1, newline).trimEnd()
        val next = text.substring(newline + 1).trimStart()
        return before.endsWith("else") || before.endsWith("?:") || before.endsWith("=") ||
            next.startsWith("else") || next.startsWith("?:")
    }

    private fun isCompared(start: Int, end: Int): Boolean =
        Regex("^\\s*(?:->|[=!]=|in\\b)").containsMatchIn(text.substring(end, minOf(text.length, end + 6))) ||
            Regex("[=!]=\\s*$").containsMatchIn(text.substring(maxOf(0, start - 6), start))

    private fun findStrings(): List<IntRange> {
        val found = ArrayList<IntRange>()
        var i = 0
        while (i < text.length) {
            when (text[i]) {
                '"' -> stringEnd(i).also { found += i until it; i = it }
                '\'' -> i = charEnd(i)
                else -> i++
            }
        }
        return found
    }

    /** Past the closing quote of the string literal opening at [start]. */
    fun stringEnd(start: Int): Int = stringEnd(text, start)

    private fun charEnd(start: Int): Int = charEnd(text, start)

    companion object {
        fun stringEnd(s: String, start: Int): Int {
            if (s.startsWith("\"\"\"", start)) return s.indexOf("\"\"\"", start + 3).let { if (it < 0) s.length else it + 3 }
            var i = start + 1
            while (i < s.length) {
                when (s[i]) {
                    '\\' -> i += 2
                    '"' -> return i + 1
                    '\n' -> return i
                    '$' -> i = if (s.startsWith("\${", i)) templateEnd(s, i + 2) else i + 1
                    else -> i++
                }
            }
            return s.length
        }

        private fun templateEnd(s: String, from: Int): Int {
            var depth = 0
            var i = from
            while (i < s.length) {
                when (s[i]) {
                    '"' -> { i = stringEnd(s, i); continue }
                    '{' -> depth++
                    '}' -> if (depth == 0) return i + 1 else depth--
                }
                i++
            }
            return s.length
        }

        fun charEnd(s: String, start: Int): Int {
            var i = start + 1
            while (i < s.length && s[i] != '\'' && s[i] != '\n') i += if (s[i] == '\\') 2 else 1
            return minOf(s.length, i + 1)
        }

        /** [source] with its `//` and `/* */` comments turned to spaces, newlines kept, strings untouched. */
        fun blankComments(source: String): String {
            val out = StringBuilder(source)
            var i = 0
            while (i < source.length) {
                when {
                    source[i] == '"' -> i = stringEnd(source, i)
                    source[i] == '\'' -> i = charEnd(source, i)
                    source.startsWith("//", i) -> while (i < source.length && source[i] != '\n') out[i++] = ' '
                    source.startsWith("/*", i) -> {
                        val end = source.indexOf("*/", i + 2).let { if (it < 0) source.length else it + 2 }
                        while (i < end) { if (source[i] != '\n') out[i] = ' '; i++ }
                    }
                    else -> i++
                }
            }
            return out.toString()
        }
    }
}
