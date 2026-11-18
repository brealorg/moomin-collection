package no.mummi.samling.data

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks the bundled catalog.json itself, so a bad rebuild of it is caught. */
class CatalogAssetTest {
    private val items = JSONObject(File("src/main/assets/catalog.json").readText()).getJSONArray("items")
        .let { a -> (0 until a.length()).map { a.getJSONObject(it) } }

    @Test fun everyMugHasAFinnishNameWithoutYearsInIt() {
        val mugs = items.filter { it.optString("category", "Kopp") == "Kopp" }
        assertEquals(191, mugs.size)   // the 189 guide mugs + m190 Winternight glow + m191 Love beige 0.4l (tools/add_new_mugs.py, sync_moomin_arabia.py)
        mugs.forEach { o ->
            val fi = o.optString("nameFi")
            assertTrue("${o.getString("id")} has no nameFi", fi.isNotBlank())
            assertTrue("${o.getString("id")} nameFi has a year: $fi", !Regex("(19|20)\\d\\d").containsMatchIn(fi))
        }
    }

    @Test fun englishNamesHaveNoYearsInThem() {
        items.forEach { o ->
            val name = o.getString("name")
            assertTrue("${o.getString("id")} name has a year: $name", !Regex("(19|20)\\d\\d\\s*[–-]").containsMatchIn(name))
        }
    }

    @Test fun idsAreUniqueAndEveryEntryHasAPicture() {
        val ids = items.map { it.getString("id") }
        assertEquals("duplicate ids", ids.size, ids.toSet().size)
        // Porsgrund's discontinued Moomin line has no official pictures online; the owner's own photo shows instead.
        items.filter { !it.has("maker") }.map { it.getString("id") }
            .forEach { assertTrue("$it has no picture", File("src/main/assets/catalog-img/$it.jpg").isFile) }
    }
}
