package no.mummi.samling.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OverviewTest {
    private fun e(id: String, year: Int?, series: String? = null) = CatalogEntry(
        id = id, name = id, otherNames = emptyList(), category = Category.Kopp, year = year, yearEnd = null,
        ongoing = false, season = null, series = series, designer = null, motifSource = null, stamp = null,
    )

    private val catalog = Catalog(
        listOf(e("a", 1990), e("b", 1996), e("c", 2001), e("d", 2023, "Alphabet"), e("e", 2024, "Alphabet"), e("f", null, "Classics"))
    )

    @Test fun seriesComeFirstThenDecadesInOrder() {
        val groups = buildGroups(catalog, emptySet())
        assertEquals(listOf("Alphabet", "Classics", "1990", "2000", "2020"), groups.map { it.label })
        assertEquals(ProgressGroup.Kind.Series, groups.first().kind)
        assertEquals(ProgressGroup.Kind.Decade, groups.last().kind)
    }

    @Test fun progressCountsOwnedAndListsMissing() {
        val alphabet = buildGroups(catalog, setOf("d")).first { it.label == "Alphabet" }
        assertEquals(1, alphabet.ownedCount)
        assertEquals(2, alphabet.total)
        assertEquals(listOf("e"), alphabet.missing.map { it.id })
        assertEquals(0.5f, alphabet.progress, 0.0001f)
    }

    @Test fun entriesWithoutYearAreNotInAnyDecade() {
        val decadeEntries = buildGroups(catalog, emptySet()).filter { it.kind == ProgressGroup.Kind.Decade }.flatMap { it.entries }
        assertTrue(decadeEntries.none { it.id == "f" })
    }

    @Test fun emptyCatalogGivesNoGroups() {
        assertTrue(buildGroups(Catalog(emptyList()), emptySet()).isEmpty())
    }

    @Test fun platesBowlsAndMiniMugsDoNotCountTowardsProgress() {
        val withOthers = Catalog(
            catalog.entries + listOf(
                e("p1", 2024, "Alphabet").copy(category = Category.Tallerken),
                e("b1", null, "Moomin Classics").copy(category = Category.Bolle),
            )
        )
        val groups = buildGroups(withOthers, emptySet())
        assertEquals(listOf("Alphabet", "Classics", "1990", "2000", "2020"), groups.map { it.label })
        assertEquals(2, groups.first { it.label == "Alphabet" }.total)
    }
}
