package no.mummi.samling.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class LookupBudgetTest {
    private class MapStorage : BudgetStorage {
        val m = HashMap<String, Int>()
        override fun getInt(key: String, default: Int) = m[key] ?: default
        override fun putInt(key: String, value: Int) { m[key] = value }
    }

    private fun millis(year: Int, month: Int, day: Int) =
        Calendar.getInstance().apply { clear(); set(year, month - 1, day, 12, 0) }.timeInMillis

    @Test fun stopsAtTheLimitAndDoesNotCountRefusedLookups() {
        val b = LookupBudget(MapStorage()) { millis(2026, 11, 5) }
        b.limit = 3
        assertTrue(b.tryUse()); assertTrue(b.tryUse()); assertTrue(b.tryUse())
        assertFalse(b.tryUse())
        assertEquals(3, b.used)
    }

    @Test fun countsStartOverEachCalendarMonth() {
        val s = MapStorage(); var t = millis(2026, 11, 30)
        val b = LookupBudget(s) { t }
        b.limit = 1
        assertTrue(b.tryUse()); assertFalse(b.tryUse())
        t = millis(2026, 12, 1)
        assertEquals(0, b.used); assertTrue(b.tryUse())
    }

    @Test fun zeroMeansNoLimit() {
        val b = LookupBudget(MapStorage()) { millis(2026, 1, 1) }
        b.limit = 0
        repeat(500) { assertTrue(b.tryUse()) }
        assertEquals(500, b.used)
    }

    @Test fun aRefundGivesOneLookupBackButNeverGoesBelowZero() {
        val b = LookupBudget(MapStorage()) { millis(2026, 11, 30) }
        b.limit = 1
        assertTrue(b.tryUse()); assertFalse(b.tryUse())
        b.refund()  // the service was overloaded: that lookup did not count
        assertEquals(0, b.used); assertTrue(b.tryUse())
        b.refund(); b.refund()
        assertEquals(0, b.used)
    }

    @Test fun defaultLimitIsOneHundred() {
        assertEquals(100, LookupBudget(MapStorage()).limit)
    }
}
