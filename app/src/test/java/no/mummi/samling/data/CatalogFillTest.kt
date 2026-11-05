package no.mummi.samling.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class CatalogFillTest {
    private val stinky = CatalogEntry(
        id = "m113", name = "Stinky in Action", otherNames = emptyList(), category = Category.Kopp,
        year = 2022, yearEnd = null, ongoing = true, season = null, series = null,
        designer = "Tove Slotte", motifSource = "Moomin Begins a New Life (1956)", stamp = null,
    )
    private val catalog = Catalog(listOf(stinky))

    @Test fun fillsMissingFieldsFromLinkedEntry() {
        val item = CollectionItem(name = "Stinky in Action", catalogId = "m113").withCatalog(catalog)
        assertEquals(2022, item.year)
        assertEquals("Tove Slotte", item.designer)
        assertEquals("Moomin Begins a New Life (1956)", item.motifSource)
    }

    @Test fun usersOwnValuesWin() {
        val item = CollectionItem(name = "x", catalogId = "m113", year = 2023, designer = "Egen").withCatalog(catalog)
        assertEquals(2023, item.year)
        assertEquals("Egen", item.designer)
    }

    @Test fun blankUserValueIsTreatedAsMissing() {
        val item = CollectionItem(name = "x", catalogId = "m113", designer = "  ").withCatalog(catalog)
        assertEquals("Tove Slotte", item.designer)
    }

    @Test fun unlinkedItemIsUntouched() {
        val item = CollectionItem(name = "Stinky in Action")
        assertSame(item, item.withCatalog(catalog))
        assertNull(item.withCatalog(catalog).designer)
    }

    @Test fun matchesByNameOnlyWhenUniqueAndIgnoringCase() {
        assertEquals("m113", catalog.matchByName("  stinky in action ")?.id)
        assertNull(catalog.matchByName("Stinky"))
        val dup = Catalog(listOf(stinky, stinky.copy(id = "m999")))
        assertNull(dup.matchByName("Stinky in Action"))
    }
}
