package no.mummi.samling

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Test

/** Keeps the English and Norwegian string files in step: same names, same placeholders. */
class StringsParityTest {
    private fun load(path: String): Map<String, String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(path))
        val nodes = doc.getElementsByTagName("string")
        return (0 until nodes.length).associate { nodes.item(it).attributes.getNamedItem("name").nodeValue to nodes.item(it).textContent }
    }

    private val en = load("src/main/res/values/strings.xml")
    private val nb = load("src/main/res/values-nb/strings.xml")

    @Test fun bothLanguagesHaveTheSameStrings() {
        assertEquals("only in English", emptySet<String>(), en.keys - nb.keys)
        assertEquals("only in Norwegian", emptySet<String>(), nb.keys - en.keys)
    }

    @Test fun placeholdersMatchBetweenLanguages() {
        val placeholder = Regex("%(\\d\\$)?[,\\d]*[ds]|%%")
        for (key in en.keys.intersect(nb.keys)) {
            assertEquals("placeholders in $key", placeholder.findAll(en.getValue(key)).map { it.value }.sorted().toList(),
                placeholder.findAll(nb.getValue(key)).map { it.value }.sorted().toList())
        }
    }
}
