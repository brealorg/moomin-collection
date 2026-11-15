package no.mummi.samling.data

import no.mummi.samling.ai.PriceBasis
import no.mummi.samling.ai.PriceConfidence
import no.mummi.samling.ai.PriceEstimate
import no.mummi.samling.ai.PriceSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BasePriceTest {
    private val day = 24L * 60 * 60 * 1000
    private val found = PriceEstimate(300, 500, PriceBasis.Sold, PriceConfidence.Medium, "eBay sold", listOf(PriceSource("eBay", "https://ebay.com/x")), 0L)
        .toBase("m-1", "Kopp")
    private val nothing = found.copy(lowNok = null, highNok = null)

    @Test fun aFoundPriceLastsAMonth() {
        assertTrue(found.isFresh(29 * day))
        assertFalse(found.isFresh(31 * day))
    }

    @Test fun nothingFoundIsTriedAgainAfterAWeek() {
        assertTrue(nothing.isFresh(6 * day))
        assertFalse(nothing.isFresh(8 * day))
    }

    @Test fun aClockSetBackDoesNotCountAsFresh() {
        assertFalse(found.copy(checkedAt = 10 * day).isFresh(day))
    }

    @Test fun roundTripKeepsRangeAndSources() {
        val back = PriceEstimate.fromBase(found)
        assertEquals(300, back.lowNok); assertEquals(500, back.highNok)
        assertEquals(PriceBasis.Sold, back.basis); assertEquals("https://ebay.com/x", back.sources.single().url)
    }
}
