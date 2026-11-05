package no.mummi.samling.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PriceEstimateTest {
    private val src = listOf(PriceSource("eBay", "https://ebay.com/x"))

    @Test fun parsesAReplyWithStrayProseAroundTheJson() {
        val e = PriceEstimate.fromModelReply(
            "Here you go:\n{\"lowNok\": 300, \"highNok\": 700, \"basis\": \"sold\", \"confidence\": \"medium\", \"note\": \"EUR at 11.7\"}\nDone.",
            src, 123L,
        )!!
        assertEquals(300, e.lowNok); assertEquals(700, e.highNok)
        assertEquals(PriceBasis.Sold, e.basis); assertEquals(PriceConfidence.Medium, e.confidence)
        assertEquals(500, e.midNok); assertEquals(src, e.sources)
    }

    @Test fun swapsReversedRangeAndHandlesNulls() {
        val e = PriceEstimate.fromModelReply("{\"lowNok\": 900, \"highNok\": 400, \"basis\": \"asking\", \"confidence\": \"low\"}", src, 1L)!!
        assertEquals(400, e.lowNok); assertEquals(900, e.highNok)
        val none = PriceEstimate.fromModelReply("{\"lowNok\": null, \"highNok\": null, \"basis\": \"unknown\", \"confidence\": \"low\"}", src, 1L)!!
        assertNull(none.midNok)
    }

    @Test fun unreadableReplyGivesNull() {
        assertNull(PriceEstimate.fromModelReply("no json here", src, 1L))
    }
}
