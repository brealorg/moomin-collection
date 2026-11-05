package no.mummi.samling.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MarketValueTest {
    private fun p(item: String, at: Long, low: Int?, high: Int?) =
        PricePoint(itemId = item, checkedAt = at, lowNok = low, highNok = high, basis = "Sold", confidence = "Medium", note = null, sourcesJson = "[]")

    @Test fun comparesLatestWithPreviousForItemsLookedUpTwice() {
        val points = listOf(p("a", 10, 100, 300), p("a", 30, 300, 500), p("b", 20, 400, 600))
        val change = marketChange(points)!!
        // only "a" counts: 200 -> 400. "b" has a single lookup and is left out.
        assertEquals(1, change.items); assertEquals(200L, change.previousNok); assertEquals(400L, change.latestNok)
        assertEquals(200L, change.deltaNok); assertEquals(100.0, change.percent, 0.001)
    }

    @Test fun usesTheTwoLatestPointsWhenThereAreMany() {
        val c = marketChange(listOf(p("a", 1, 100, 100), p("a", 2, 200, 200), p("a", 3, 150, 150)))!!
        assertEquals(200L, c.previousNok); assertEquals(150L, c.latestNok)
    }

    @Test fun noChangeWhenNothingWasLookedUpTwice() {
        assertNull(marketChange(listOf(p("a", 1, 100, 100), p("b", 2, 100, 100))))
        assertNull(marketChange(emptyList()))
    }
}
