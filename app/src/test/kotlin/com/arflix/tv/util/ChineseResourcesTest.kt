package com.arflix.tv.util

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class ChineseResourcesTest {
    private val resources = File("src/main/res").takeIf { it.isDirectory } ?: File("app/src/main/res")
    private val placeholders = Regex("""%(\d+\$)?[-#+ 0,(]*\d*(?:\.\d+)?([tT][A-Za-z]|[A-Za-z%])""")

    @Test fun simplifiedChineseHasNoStaleKeysAndPreservesFormatArguments() {
        val base = loadLocaleResources("values", translatableOnly = true)
        val zh = loadLocaleResources("values-zh-rCN", translatableOnly = false)

        // New English strings fall back to English at runtime, so a missing translation
        // must not fail the build. Only stale keys and broken format arguments do.
        val missingStrings = base.strings.keys - zh.strings.keys
        if (missingStrings.isNotEmpty()) println("Untranslated Simplified Chinese strings: $missingStrings")

        val unknownStrings = zh.strings.keys - base.strings.keys
        assertTrue("Unknown resource in values-zh-rCN: $unknownStrings", unknownStrings.isEmpty())

        zh.strings.forEach { (name, translated) ->
            val expected = arguments(base.strings.getValue(name))
            val actual = arguments(translated)
            assertEquals("Format arguments: values-zh-rCN/$name", expected, actual)
        }

        val missingPlurals = base.plurals.keys - zh.plurals.keys
        if (missingPlurals.isNotEmpty()) println("Untranslated Simplified Chinese plurals: $missingPlurals")

        val unknownPlurals = zh.plurals.keys - base.plurals.keys
        assertTrue("Unknown plural in values-zh-rCN: $unknownPlurals", unknownPlurals.isEmpty())

        zh.plurals.forEach { (name, translatedItems) ->
            assertTrue("Empty plural items in values-zh-rCN/$name", translatedItems.isNotEmpty())
            val expected = base.plurals.getValue(name).values.firstOrNull().orEmpty().let(::arguments)
            translatedItems.forEach { (quantity, translated) ->
                val actual = arguments(translated)
                assertEquals("Format arguments: values-zh-rCN/$name[$quantity]", expected, actual)
            }
        }
    }

    private fun arguments(text: String): List<String> =
        placeholders.findAll(text).map { it.groupValues[1] + it.groupValues[2] }.sorted().toList()

    private data class LocaleResources(
        val strings: Map<String, String>,
        val plurals: Map<String, Map<String, String>>,
    )

    private fun loadLocaleResources(locale: String, translatableOnly: Boolean): LocaleResources {
        val dir = File(resources, locale)
        val files = dir.listFiles { file -> file.isFile && file.extension == "xml" }?.sortedBy { it.name }.orEmpty()
        assertTrue("No XML resource files in $locale", files.isNotEmpty())

        val factory = DocumentBuilderFactory.newInstance().apply {
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }
        val builder = factory.newDocumentBuilder()
        val strings = LinkedHashMap<String, String>()
        val plurals = LinkedHashMap<String, Map<String, String>>()

        files.forEach { file ->
            val doc = builder.parse(file)
            val stringNodes = doc.getElementsByTagName("string")
            for (i in 0 until stringNodes.length) {
                val node = stringNodes.item(i) as Element
                if (translatableOnly && node.getAttribute("translatable").equals("false", ignoreCase = true)) {
                    continue
                }
                val name = node.getAttribute("name")
                val previous = strings.put(name, node.textContent)
                assertTrue("Duplicate string resource $name in $locale (${file.name})", previous == null)
            }

            val pluralNodes = doc.getElementsByTagName("plurals")
            for (i in 0 until pluralNodes.length) {
                val plural = pluralNodes.item(i) as Element
                val name = plural.getAttribute("name")
                val itemNodes = plural.getElementsByTagName("item")
                val items = LinkedHashMap<String, String>()
                for (j in 0 until itemNodes.length) {
                    val item = itemNodes.item(j) as Element
                    val quantity = item.getAttribute("quantity")
                    items[quantity] = item.textContent
                }
                val previous = plurals.put(name, items)
                assertTrue("Duplicate plurals resource $name in $locale (${file.name})", previous == null)
            }
        }

        return LocaleResources(strings, plurals)
    }
}
