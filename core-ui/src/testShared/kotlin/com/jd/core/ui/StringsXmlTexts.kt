package com.jd.core.ui

import java.io.File
import java.lang.reflect.Modifier
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

/**
 * [Texts] for unit tests: each id is named through the given R.string classes and read from the modules'
 * `src/main/res/values/strings.xml` (or the [folder] of another language, as `values-iw`), unescaped and formatted the
 * way Android's getString does, so a test checks the words the app shows (ISSUE-NOV25.22-O152).
 */
class StringsXmlTexts(rStringClasses: List<Class<*>>, modules: List<String>, folder: String = "values") : Texts {

    private val names: Map<Int, String> = rStringClasses.flatMap { cls ->
        cls.fields.filter { Modifier.isStatic(it.modifiers) && it.type == Int::class.javaPrimitiveType }.map { it.getInt(null) to it.name }
    }.toMap()

    private val values: Map<String, String> = modules.flatMap { module ->
        val file = File("../$module/src/main/res/$folder/strings.xml")
        require(file.isFile) { "No strings.xml at ${file.absolutePath}" }
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.documentElement.getElementsByTagName("string")
        (0 until nodes.length).map { i -> (nodes.item(i) as Element).let { it.getAttribute("name") to unescape(it.textContent) } }
    }.toMap()

    override fun get(id: Int, vararg args: Any): String {
        val name = requireNotNull(names[id]) { "Not a string id: $id" }
        val value = requireNotNull(values[name]) { "No string named $name in strings.xml" }
        return if (args.isEmpty()) value else String.format(Locale.US, value, *args)
    }

    companion object {
        /** Android's rules: whitespace runs become one space outside double quotes, which are removed; backslash escapes. */
        internal fun unescape(raw: String): String {
            val out = StringBuilder()
            var quoted = false
            var i = 0
            while (i < raw.length) {
                val c = raw[i]
                when {
                    c == '\\' && i + 1 < raw.length -> {
                        out.append(when (val n = raw[++i]) { 'n' -> '\n'; 't' -> '\t'; else -> n })
                    }
                    c == '"' -> quoted = !quoted
                    c.isWhitespace() && !quoted -> {
                        if (out.isEmpty() || out.last() != ' ') out.append(' ')
                        while (i + 1 < raw.length && raw[i + 1].isWhitespace()) i++
                    }
                    else -> out.append(c)
                }
                i++
            }
            return out.toString().trim(' ')
        }
    }
}
