package no.mummi.samling.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PriceLinksTest {
    @Test fun finnSearchIncludesNameAndYearEncoded() {
        assertEquals("https://www.finn.no/recommerce/forsale/search?q=arabia+mummi+kopp+Stinky+in+Action+2022",
            PriceLinks.finn("Stinky in Action", 2022))
    }

    @Test fun ebayIsRestrictedToSoldAndCompleted() {
        val url = PriceLinks.ebaySold("Green", 1990)
        assertTrue(url.contains("LH_Sold=1") && url.contains("LH_Complete=1"))
        assertTrue(url.contains("_nkw=arabia+moomin+mug+Green+1990"))
    }

    @Test fun yearIsOptionalAndSpecialCharactersAreEncoded() {
        assertEquals("https://www.tori.fi/recommerce/forsale/search?q=arabia+muumimuki+Mymble%27s+Mother",
            PriceLinks.tori("Mymble's Mother", null))
    }
}
