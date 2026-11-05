package no.mummi.samling.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StampHintsTest {
    private fun reading(
        crown: Boolean = false,
        year: Int? = null,
        label: StampLabel = StampLabel.None,
        ghost: String? = null,
    ) = StampReading(legible = true, crownStamp = crown, yearStamp = year, label = label, ghostStamp = ghost, notes = null)

    @Test fun yearStampInRangeIsFlaggedAsValuable() {
        assertTrue(StampHint.YearStamp(1998) in reading(crown = true, year = 1998).hints())
    }

    @Test fun yearStampOutsideRangeIsFlaggedForCheck() {
        assertTrue(StampHint.YearStampOutOfRange(2005) in reading(year = 2005).hints())
        assertTrue(StampHint.YearStampOutOfRange(1995) in reading(year = 1995).hints())
    }

    @Test fun yearStampBoundariesAreInclusive() {
        assertTrue(StampHint.YearStamp(1996) in reading(year = 1996).hints())
        assertTrue(StampHint.YearStamp(2001) in reading(year = 2001).hints())
    }

    @Test fun ghostStampDecodesMonthAndYear() {
        // From the collector notes: CR1013 = October 2013.
        assertEquals(listOf(StampHint.GhostStamp("CR1013", 10, 2013)), reading(ghost = "CR1013").hints())
    }

    @Test fun malformedGhostStampIsIgnored() {
        assertTrue(reading(ghost = "CR13").hints().isEmpty())
        assertTrue(reading(ghost = "CR1313").hints().isEmpty()) // month 13
        assertTrue(reading(ghost = "1013").hints().isEmpty())
    }

    @Test fun labelsMapToHints() {
        assertEquals(listOf(StampHint.MadeInFinland), reading(label = StampLabel.MadeInFinland).hints())
        assertEquals(listOf(StampHint.MadeInThailand), reading(label = StampLabel.MadeInThailand).hints())
        assertEquals(listOf(StampHint.DesignedInFinland), reading(label = StampLabel.DesignedInFinland).hints())
    }

    @Test fun noStampGivesNoHints() {
        assertTrue(reading().hints().isEmpty())
    }
}
