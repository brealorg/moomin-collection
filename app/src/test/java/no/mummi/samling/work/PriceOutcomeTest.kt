package no.mummi.samling.work

import no.mummi.samling.ai.RecognitionException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PriceOutcomeTest {
    private val hour = 60L * 60 * 1000

    @Test fun nothingFoundWaitsADay() {
        no.mummi.samling.ai.PriceSearch.since = 0L
        val now = 100 * 24 * hour
        assertTrue(PriceOutcome(null, null, at = now - hour).recentNoData(now))
        assertFalse(PriceOutcome(null, null, at = now - 25 * hour).recentNoData(now))
        assertFalse(PriceOutcome(null, null, at = 0).recentNoData(now))  // saved before 0.9.4
    }

    @Test fun nothingFoundBeforeTheSearchChangedIsTriedAgainAtOnce() {
        val changed = 50 * 24 * hour
        no.mummi.samling.ai.PriceSearch.since = changed
        assertFalse(PriceOutcome(null, null, at = changed - hour).recentNoData(changed + hour))
    }

    @Test fun anErrorIsAlwaysTriedAgain() {
        val now = 100 * 24 * hour
        assertFalse(PriceOutcome(RecognitionException.Kind.Network, null, at = now).recentNoData(now))
    }
}
