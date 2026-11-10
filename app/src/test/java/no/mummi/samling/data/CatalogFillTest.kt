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

    private val plate = stinky.copy(id = "p001", category = Category.Tallerken, year = null, series = "Moomin Classics")
    private val mixed = Catalog(listOf(stinky, plate))

    @Test fun nameMatchOnlyLooksAtTheSameKind() {
        val samePlateName = Catalog(listOf(stinky, stinky.copy(id = "p001", category = Category.Tallerken)))
        assertNull(samePlateName.matchByName("Stinky in Action"))                      // ambiguous without a kind
        assertEquals("m113", samePlateName.matchByName("Stinky in Action", Category.Kopp)?.id)
        assertEquals("p001", samePlateName.matchByName("Stinky in Action", Category.Tallerken)?.id)
        assertNull(samePlateName.matchByName("Stinky in Action", Category.Bolle))
    }

    @Test fun sameKindEntryIgnoresAMugsIllustrationOnAPlate() {
        assertEquals("m113", mixed.sameKindEntry(CollectionItem(name = "x", catalogId = "m113", category = Category.Kopp))?.id)
        assertEquals("p001", mixed.sameKindEntry(CollectionItem(name = "x", catalogId = "p001", category = Category.Tallerken))?.id)
        // a plate that only carries the mug's illustration
        assertNull(mixed.sameKindEntry(CollectionItem(name = "x", catalogId = "m113", category = Category.Tallerken)))
        assertNull(mixed.sameKindEntry(CollectionItem(name = "x", catalogId = null)))
    }

    @Test fun promptListMarksEverythingThatIsNotAMug() {
        val lines = mixed.asPromptList().lines()
        assertEquals(false, lines[0].contains("["))
        assertEquals(true, lines[1].endsWith("[Tallerken]"))
    }

    @Test fun itemsAddedToTheCatalogBecomeEntries() {
        val plate = CollectionItem(id = "abc", name = "Snorkmaiden pink", category = Category.Tallerken, year = 2013, catalogId = "u-abc", inCatalog = true)
        val cat = Catalog(listOf(stinky))
        cat.setCustom(listOf(plate.toCatalogEntry("file:///photos/p1.jpg")))
        assertEquals(2, cat.entries.size)
        val e = cat.find("u-abc")!!
        assertEquals("Snorkmaiden pink", e.name)
        assertEquals(true, e.custom)
        assertEquals("file:///photos/p1.jpg", cat.imageUri("u-abc"))
        assertSame(e, cat.sameKindEntry(plate))
        assertEquals(true, cat.asPromptList().contains("u-abc | Snorkmaiden pink | 2013 | [Tallerken]"))
        cat.setCustom(emptyList())
        assertNull(cat.find("u-abc"))
        assertEquals(1, cat.entries.size)
    }
}
