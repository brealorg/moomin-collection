package no.mummi.samling.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SetPartsTest {
    @Test fun roundTrip() {
        val parts = listOf(SetPart("mini-1", "Moomintroll"), SetPart(null, "Little My, \"red\""))
        assertEquals(parts, SetParts.decode(SetParts.encode(parts)))
    }

    @Test fun emptyIsNull() {
        assertNull(SetParts.encode(emptyList()))
        assertEquals(emptyList<SetPart>(), SetParts.decode(null))
        assertEquals(emptyList<SetPart>(), SetParts.decode("not json"))
    }

    @Test fun kindSurvivesAndOldPartsHaveNone() {
        val parts = List(4) { SetPart(null, "Snow Moonlight mini mug", Category.MiniKopp) }
        assertEquals(parts, SetParts.decode(SetParts.encode(parts)))
        assertNull(SetParts.decode("""[{"id":null,"name":"Old part"}]""").single().kind)
    }

    @Test fun aSetCountsItsPieces() {
        val four = SetParts.encode(List(4) { SetPart(null, "Snow Moonlight mini mug", Category.MiniKopp) })
        assertEquals(4, CollectionItem(name = "Snow Moonlight mini mugs", category = Category.Sett, setContents = four).pieces())
        assertEquals(1, CollectionItem(name = "Box, contents not listed", category = Category.Sett).pieces())
        assertEquals(1, CollectionItem(name = "Mug", category = Category.Kopp, setContents = four).pieces())
    }

    @Test fun onlySetsHoldCatalogIds() {
        val contents = SetParts.encode(listOf(SetPart("a", "A"), SetPart(null, "B")))
        assertEquals(setOf("a"), CollectionItem(name = "Set", category = Category.Sett, setContents = contents).setCatalogIds())
        assertEquals(emptySet<String>(), CollectionItem(name = "Mug", category = Category.Kopp, setContents = contents).setCatalogIds())
    }
}
