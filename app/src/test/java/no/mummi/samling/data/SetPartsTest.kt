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

    @Test fun onlySetsHoldCatalogIds() {
        val contents = SetParts.encode(listOf(SetPart("a", "A"), SetPart(null, "B")))
        assertEquals(setOf("a"), CollectionItem(name = "Set", category = Category.Sett, setContents = contents).setCatalogIds())
        assertEquals(emptySet<String>(), CollectionItem(name = "Mug", category = Category.Kopp, setContents = contents).setCatalogIds())
    }
}
