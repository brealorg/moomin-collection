package no.mummi.samling.data

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTest {
    private fun entry(id: String, name: String, category: Category = Category.Kopp, nameFi: String? = null, namesNo: List<String> = emptyList()) =
        CatalogEntry(
            id = id, name = name, otherNames = emptyList(), category = category, year = null, yearEnd = null,
            ongoing = false, season = null, series = null, designer = null, motifSource = null, stamp = null,
            nameFi = nameFi, namesNo = namesNo,
        )

    private val mug = entry("m182", "Holiday Rush", nameFi = "Lomakuumetta", namesNo = listOf("Ferieklar"))
    private val plate = entry("p040", "Holiday rush", Category.Tallerken)
    private val other = entry("m001", "Dive", nameFi = "Uimahyppy")
    private val catalog = Catalog(listOf(mug, plate, other))

    @Test fun ignoresCaseAccentsAndNordicLetters() {
        assertTrue(Search.matches("ferieklar", "Ferieklar"))
        assertTrue(Search.matches("kjaerlighet", "Kjærlighet 30 år"))
        assertTrue(Search.matches("30 ar", "Kjærlighet 30 år"))
        assertTrue(Search.matches("snorkfroken", "Snorkfrøken strikker"))
        assertTrue(Search.matches("lomakuume", "Lomakuumetta"))
        assertTrue(Search.matches("Vihrea", "Vihreä"))
        assertTrue(Search.matches("  ", "anything"))
        assertFalse(Search.matches("ferie", "Holiday Rush"))
    }

    @Test fun catalogEntryIsFoundInEveryLanguage() {
        listOf("holiday", "Ferieklar", "lomakuumetta").forEach { q -> assertTrue(q, catalog.matches(mug, q)) }
        assertFalse(catalog.matches(other, "ferieklar"))
    }

    @Test fun plateWithTheMugsMotifIsFoundByTheMugsNorwegianAndFinnishName() {
        assertTrue(catalog.matches(plate, "ferieklar"))
        assertTrue(catalog.matches(plate, "lomakuumetta"))
        assertEquals(listOf("m182", "p040"), catalog.entries.filter { catalog.matches(it, "Ferieklar") }.map { it.id })
    }

    @Test fun norwegianNameLinksAFreeTextItem() {
        assertEquals("m182", catalog.matchByName("Ferieklar", Category.Kopp)?.id)
    }

    @Test fun bundledCatalogFindsHolidayRushByItsNorwegianName() {
        val text = File("src/main/assets/catalog.json").readText()
        val arr = JSONObject(text).getJSONArray("items")
        val m182 = (0 until arr.length()).map { arr.getJSONObject(it) }.first { it.getString("id") == "m182" }
        val names = m182.getJSONArray("namesNo").let { a -> (0 until a.length()).map { a.getString(it) } }
        assertTrue(names.toString(), names.any { Search.key(it) == "ferieklar" })
    }
}
