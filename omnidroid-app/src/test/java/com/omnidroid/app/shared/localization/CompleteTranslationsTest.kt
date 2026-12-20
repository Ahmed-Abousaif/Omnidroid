package com.omnidroid.app.shared.localization

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Keeps the finished translations complete and their placeholders in step with the English text. */
class CompleteTranslationsTest {
    private val modules =
        listOf(
            "omnidroid-app",
            "omnidroid-app-ext-free",
            "omnidroid-app-ext-play",
            "omnidroid-touchinput",
            "retrograde-app-shared",
        )

    /** Languages that cover the whole app. Add one here once it is finished. */
    private val languages = listOf("ar", "es-rES", "fr-rFR", "in-rID", "pt-rBR", "ru-rRU")

    @Test
    fun placeholdersMatchEnglish() {
        modules.forEach { module ->
            val english = strings(module, "values")
            languages.forEach { language ->
                val translated = strings(module, "values-$language")
                assertTrue("$module has no $language strings", translated.isNotEmpty())
                translated.forEach { (name, text) ->
                    val source = requireNotNull(english[name]) { "$language $module: $name is not in English" }
                    assertEquals("$language $module: $name", placeholders(source), placeholders(text))
                }
            }
        }
    }

    @Test
    fun sentencesAreTranslated() {
        val missing =
            modules.flatMap { module ->
                val sentences = strings(module, "values").filterValues(SENTENCE::containsMatchIn)
                languages.flatMap { language ->
                    val translated = strings(module, "values-$language")
                    sentences
                        .filterKeys { it !in translated }
                        .map { (name, text) -> "$language $module: $name = $text" }
                }
            }
        assertEquals("These still need translating", emptyList<String>(), missing)
    }

    private fun placeholders(text: String) =
        PLACEHOLDER
            .findAll(text)
            .map { it.value }
            .sorted()
            .toList()

    /** Translatable text by name. Names and specifications that read the same in both languages may be left out. */
    private fun strings(
        module: String,
        folder: String,
    ): Map<String, String> {
        val directory = File("../$module/src/main/res/$folder")
        val parser = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        return directory
            .listFiles { file -> file.extension == "xml" }
            .orEmpty()
            .flatMap { file ->
                val nodes = parser.parse(file).getElementsByTagName("string")
                (0 until nodes.length).map { nodes.item(it) as Element }
            }.filter { it.getAttribute("translatable") != "false" }
            .associate { it.getAttribute("name") to it.textContent }
    }

    private companion object {
        val PLACEHOLDER = Regex("""%(?:\d+\$)?[-,.\d]*[a-zA-Z%]""")

        /** Prose ends like a sentence or an ongoing action; brands, sizes and symbols do not. */
        val SENTENCE = Regex("""[a-z]{2}.*[.?!…]$""")
    }
}
