package no.mummi.samling.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PriceLinksTest {
    private fun finnQuery(name: String) = PriceLinks.finn(name).substringAfter("search?q=")
    private fun toriQuery(name: String) = PriceLinks.tori(name).substringAfter("search?q=")

    @Test fun finnUsesTheNorwegianCharacterNameAndDropsTheEnglishMotif() {
        // Real Finn listings say "Mummipappa tenker" / "Mummipappa i dype tanker", never "Moominpappa Thinking"
        assertEquals("mummipappa+OR+%22mummi+pappa%22", finnQuery("Moominpappa Thinking"))
        assertEquals("snorkfr%C3%B8ken+OR+snorkfroken+OR+%22snork+fr%C3%B8ken%22", finnQuery("Snorkmaiden and Poet"))
        assertEquals("%22lille+my%22+OR+lillemy", finnQuery("Little My Sliding 1999–2007"))
        assertEquals("snusmumrikken+OR+snusmumriken", finnQuery("ABC Snufkin"))
        assertEquals("stinky", finnQuery("Stinky in Action"))
        assertEquals("mummimamma+OR+%22mummi+mamma%22", finnQuery("Moominmamma and Berries"))
        assertEquals("mummimamma+OR+%22mummi+mamma%22", finnQuery("Moomimamma"))   // the catalog spells it both ways
        assertEquals("mummimamma+OR+%22mummi+mamma%22", finnQuery("Moominmamma’s Mural"))
    }

    @Test fun namesWithoutACharacterFallBackToMummiPlusName() {
        assertEquals("mummi+Green", finnQuery("Green"))
        assertEquals("muumi+Green", toriQuery("Green"))
    }

    @Test fun toriUsesTheFinnishName() {
        assertEquals("muumipappa", toriQuery("Moominpappa Thinking"))
        assertEquals("pikku+myy", toriQuery("Little My"))
    }

    @Test fun toriUsesTheFinnishMugNameWhenThereIsNoCharacter() {
        assertEquals("Uimahyppy", PriceLinks.tori("Dive", "Uimahyppy").substringAfter("search?q="))
        assertEquals("Vuorilla", PriceLinks.tori("In the Mountains", "Vuorilla").substringAfter("search?q="))
        // a character still wins over the Finnish name, since sellers vary the motif words
        assertEquals("muumipappa", PriceLinks.tori("Moominpappa Thinking", "Muumipappa tuumiskelee").substringAfter("search?q="))
    }

    @Test fun colourAndAbcMugsGetMuumimukiInFrontOnTori() {
        assertEquals("muumimuki Vihreä", PriceLinks.toriQuery("Green", "Vihreä"))
        assertEquals("muumimuki Tummansininen", PriceLinks.toriQuery("Dark Blue", "Tummansininen"))
        assertEquals("muumimuki Vihreä", PriceLinks.toriQuery("Green 0.4l", "Vihreä 0,4l"))
        assertEquals("muumimuki ABC P", PriceLinks.toriQuery("ABC P 0.4l", "ABC P 0,4l"))
        assertEquals("Uimahyppy", PriceLinks.toriQuery("Dive", "Uimahyppy"))   // specific names stay alone
    }

    @Test fun theFirstCharacterInTheNameWins() {
        assertEquals("snusmumrikken+OR+snusmumriken", finnQuery("Snufkin and Moomintroll"))
    }

    @Test fun ebayIsRestrictedToSoldAndCompleted() {
        val url = PriceLinks.ebaySold("Green")
        assertTrue(url.contains("LH_Sold=1") && url.contains("LH_Complete=1"))
        assertTrue(url.contains("_nkw=moomin+Green"))
    }

    @Test fun specialCharactersAreEncoded() {
        assertEquals("muumi+Mymble%27s+Mother", toriQuery("Mymble's Mother"))
    }

    @Test fun customWordsBuildTheSameKindOfLinks() {
        assertEquals("https://www.finn.no/recommerce/forsale/search?q=snusmumriken", PriceLinks.finnUrl("snusmumriken"))
        assertEquals("https://www.tori.fi/recommerce/forsale/search?q=Uimahyppy+muki", PriceLinks.toriUrl("Uimahyppy muki"))
        assertTrue(PriceLinks.ebaySoldUrl("moomin dive").contains("LH_Sold=1"))
    }

    @Test fun defaultQueriesAreWhatTheOldLinksUsed() {
        assertEquals(PriceLinks.finn("Moominpappa Thinking"), PriceLinks.finnUrl(PriceLinks.finnQuery("Moominpappa Thinking")))
        assertEquals("mummipappa OR \"mummi pappa\"", PriceLinks.finnQuery("Moominpappa Thinking"))
        assertEquals("Uimahyppy", PriceLinks.toriQuery("Dive", "Uimahyppy"))
        assertEquals("moomin Dive", PriceLinks.ebayQuery("Dive"))
    }

    @Test fun plateBowlAndMiniMugGetTheLocalWordForThatKind() {
        // several spellings joined with OR need parentheses, or the kind word would attach to the last one only
        assertEquals("(mummipappa OR \"mummi pappa\") asjett", PriceLinks.finnQuery("Moominpappa Thinking", Category.Tallerken))
        assertEquals("hemulen bolle", PriceLinks.finnQuery("Hemulen", Category.Bolle))
        assertEquals("mummi Dive minikopp", PriceLinks.finnQuery("Dive", Category.MiniKopp))
        assertEquals("Uimahyppy kulho", PriceLinks.toriQuery("Dive", "Uimahyppy", Category.Bolle))
        assertEquals("muumimuki Vihreä lautanen", PriceLinks.toriQuery("Green", "Vihreä", Category.Tallerken))
        assertEquals("moomin Dive plate", PriceLinks.ebayQuery("Dive", Category.Tallerken))
    }

    @Test fun mugsKeepTheirOldQueries() {
        assertEquals("mummi Dive", PriceLinks.finnQuery("Dive"))
        assertEquals("moomin Dive", PriceLinks.ebayQuery("Dive"))
    }

    @Test fun whatNorwegianShopsCallAMugBeatsTheTranslatedName() {
        assertEquals("hufsa", PriceLinks.finnQuery("Groke", Category.Kopp, "hufsa"))
        assertEquals("(mummi OR mummikopp) fred", PriceLinks.finnQuery("Peace", Category.Kopp, "(mummi OR mummikopp) fred"))
        assertEquals("hufsa asjett", PriceLinks.finnQuery("Groke", Category.Tallerken, "hufsa"))
        // no curated words: the translated character / "mummi <name>" as before
        assertEquals("mummi Dive", PriceLinks.finnQuery("Dive", Category.Kopp, null))
    }
}
