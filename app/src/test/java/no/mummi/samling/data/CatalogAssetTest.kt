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
        assertEquals(189, items.size)
        items.forEach { o ->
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
}
