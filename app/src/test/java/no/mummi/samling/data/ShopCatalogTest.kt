package no.mummi.samling.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShopCatalogTest {
    private fun entry(id: String, name: String, category: Category = Category.Kopp, shopIds: List<Long> = emptyList()) = CatalogEntry(
        id = id, name = name, otherNames = emptyList(), category = category, year = null, yearEnd = null, ongoing = false,
        season = null, series = null, designer = null, motifSource = null, stamp = null, shopIds = shopIds,
    )

    private fun product(id: Long, title: String, type: String = "Mugs") =
        ShopCatalog.Product(id, title, "handle-$id", type, "<p>Nice &amp; <b>new</b></p>", "https://example.com/$id.jpg")

    @Test fun motifIsTheTitleWithoutBrandKindAndSize() {
        assertEquals("Winternight glow", ShopCatalog.motif("Moomin mug 0,3L Winternight glow"))
        assertEquals("Vinternattsglød", ShopCatalog.motif("Mummi kopp 0,3 l Vinternattsglød"))
        assertEquals("Talviyön hehku", ShopCatalog.motif("Muumi muki 0,3L Talviyön hehku"))
        assertEquals("Moomin house", ShopCatalog.motif("Moomin mug 0,3L Moomin house"))
        assertEquals("Winternight glow", ShopCatalog.motif("Moomin mini plate 10,5cm Winternight glow 2pc"))
        assertEquals("Kjærlighet beige", ShopCatalog.motif("Mummi kopp 0,4 l Kjærlighet beige"))
        assertEquals("Piisamirotta beige", ShopCatalog.motif("Muumi lautanen19cm Piisamirotta beige"))
        assertNull(ShopCatalog.motif("Mummi på eventyr – Flytter kopp 0,3L"))
    }

    @Test fun onlyTablewareCounts() {
        assertEquals(Category.Kopp, ShopCatalog.kind("Mugs"))
        assertEquals(Category.MiniKopp, ShopCatalog.kind("Mini Mugs"))
        assertEquals(Category.Tallerken, ShopCatalog.kind("Mini plates"))
        assertEquals(Category.Bolle, ShopCatalog.kind("Serving Bowls"))
        assertEquals(Category.Kanne, ShopCatalog.kind("Jugs"))
        assertNull(ShopCatalog.kind("Bath Towels"))
    }

    @Test fun findsOnlyTablewareTheCatalogLacks() {
        val catalog = Catalog(
            listOf(entry("m128", "Moominpappa"), entry("m190", "Winternight glow", shopIds = listOf(1L))),
            knownShopIds = setOf(2L),
        )
        val products = listOf(
            product(1, "Moomin mug 0,3L Winternight glow"),            // bundled
            product(2, "Moomin bath towel Groke", "Bath Towels"),       // known, not tableware anyway
            product(3, "Moomin mug 0,3L Moominpappa grey"),            // the Moominpappa mug in its current colour
            product(4, "Moomin mug 0,3L Sweethearts & Loving Care 2pc"), // gift box
            product(5, "Moomin keychain Moomin's Day 2026", "Keychains"),
            product(6, "Moomin mug 0,4L Rebel Moomin"),                 // new
            product(7, "Moomin bowl 15cm Rebel Moomin", "Bowls"),       // new
        )
        val no = mapOf(6L to product(6, "Mummi kopp 0,4 l Opprørsmummi"))
        val found = ShopCatalog.findNew(products, catalog, seen = emptySet(), no = no, now = 42)
        assertEquals(listOf("shop-6", "shop-7"), found.added.map { it.id })
        assertEquals(setOf(3L, 4L), found.known)
        val mug = found.added[0]
        assertEquals("Rebel Moomin 0.4l", mug.name)
        assertEquals(listOf("Opprørsmummi"), mug.namesNo)
        assertEquals("Nice & new", mug.description)
        assertEquals(42L, mug.fetchedAt)
        assertTrue(mug.isNew)
        assertEquals(Category.Bolle, found.added[1].category)
    }

    @Test fun seenProductsAreNotLookedAtAgain() {
        val catalog = Catalog(emptyList())
        val found = ShopCatalog.findNew(listOf(product(6, "Moomin mug 0,3L Rebel Moomin")), catalog, seen = setOf(6L))
        assertTrue(found.added.isEmpty())
    }

    @Test fun aBundledEntryTakesOverAFetchedOne() {
        val catalog = Catalog(listOf(entry("m192", "Rebel Moomin", shopIds = listOf(6L))))
        val fetched = ShopCatalog.findNew(listOf(product(6, "Moomin mug 0,3L Rebel Moomin")), Catalog(emptyList()), emptySet()).added
        catalog.setFetched(fetched)
        assertTrue(catalog.fetched.value.isEmpty())
        // an item linked to the fetched id still finds its entry
        assertEquals("m192", catalog.find("shop-6")?.id)
    }
}
