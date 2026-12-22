package com.jd.core.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

/**
 * The Hebrew texts match the English ones (ISSUE-NOV25.22-O152): each `values-iw` string names an English one and
 * takes the same arguments, so getString cannot fail or drop a value; a module listed as translated has every string
 * in Hebrew. Gradle does not track these files as inputs of this test, so run it with --rerun.
 */
class TranslationGuardTest {

    private val modules = listOf("app-monitor", "core-ui")

    /** Modules whose every English string has its Hebrew one. */
    private val translated = listOf("app-monitor")

    /** The translated chunks of a module not yet complete: every string whose name starts so has its Hebrew one. */
    private val translatedPrefixes = mapOf(
        "core-ui" to listOf(
            "alerts_", "slider_", "sound_", "events_", "info_", "satellites_", "graphs_", "text_",
            "placement_", "drive_question_", "teach_", "verdict_"
        )
    )

    private val placeholder = Regex("%(\\d+\\$)?[-#+ 0,(]*\\d*(\\.\\d+)?[a-zA-Z%]")

    private fun strings(module: String, folder: String): Map<String, String>? {
        val file = File("../$module/src/main/res/$folder/strings.xml")
        if (!file.isFile) return null
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.documentElement.getElementsByTagName("string")
        return (0 until nodes.length).associate { i ->
            (nodes.item(i) as Element).let { it.getAttribute("name") to StringsXmlTexts.unescape(it.textContent) }
        }
    }

    private fun placeholders(text: String) = placeholder.findAll(text).map { it.value }.filter { it != "%%" }.sorted().toList()

    @Test
    fun placeholderPatternFindsTheArguments() {
        assertEquals(listOf("%1\$d", "%2\$02d"), placeholders("%1\$d h %2\$02d min"))
        assertEquals(listOf("%.1f"), placeholders("%.1f dB-Hz"))
        assertTrue(placeholders("100%% sure").isEmpty())
    }

    @Test
    fun everyHebrewStringHasItsEnglishOneWithTheSameArguments() {
        val found = modules.flatMap { module ->
            val english = requireNotNull(strings(module, "values")) { "No English strings in $module" }
            strings(module, "values-iw").orEmpty().mapNotNull { (name, hebrew) ->
                val source = english[name]
                when {
                    source == null -> "$module: $name has no English string"
                    placeholders(source) != placeholders(hebrew) -> "$module: $name takes ${placeholders(source)}, Hebrew ${placeholders(hebrew)}"
                    hebrew.isBlank() -> "$module: $name is empty in Hebrew"
                    else -> null
                }
            }
        }

        assertEquals(emptyList<String>(), found)
    }

    @Test
    fun aTranslatedModuleHasEveryStringInHebrew() {
        val missing = translated.flatMap { module ->
            val hebrew = requireNotNull(strings(module, "values-iw")) { "No Hebrew strings in $module" }
            requireNotNull(strings(module, "values")).keys.filter { it !in hebrew }.map { "$module: $it" }
        }

        assertEquals(emptyList<String>(), missing)
    }

    @Test
    fun aTranslatedChunkHasEveryStringInHebrew() {
        val missing = translatedPrefixes.flatMap { (module, prefixes) ->
            val hebrew = requireNotNull(strings(module, "values-iw")) { "No Hebrew strings in $module" }
            requireNotNull(strings(module, "values")).keys
                .filter { name -> prefixes.any(name::startsWith) && name !in hebrew }
                .map { "$module: $it" }
        }

        assertEquals(emptyList<String>(), missing)
    }

    /** The drive question sends the user to the seat placement page by its title, in each language. */
    @Test
    fun theDriveQuestionNamesThePlacementPageByItsTitle() {
        listOf("values", "values-iw").forEach { folder ->
            val texts = requireNotNull(strings("core-ui", folder))
            val title = requireNotNull(texts["placement_title"])
            assertTrue("$folder: ${texts["text_drive_no_car_seat"]}", texts.getValue("text_drive_no_car_seat").contains(title))
        }
    }
}
