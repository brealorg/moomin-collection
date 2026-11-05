package no.mummi.samling.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InviteCodeTest {
    @Test fun generatedCodesAreValidAndDifferent() {
        val a = InviteCode.generate(); val b = InviteCode.generate()
        assertEquals(InviteCode.LENGTH, a.length); assertTrue(a != b)
        assertEquals(a, InviteCode.parse(a))
    }

    @Test fun formatAndParseRoundTripIgnoringDashesSpacesAndCase() {
        val id = InviteCode.generate()
        val shown = InviteCode.format(id)
        assertEquals(id, InviteCode.parse(shown)); assertEquals(id, InviteCode.parse("  " + shown.lowercase().replace("-", " ") + " "))
    }

    @Test fun rejectsWrongLengthAndForeignCharacters() {
        assertNull(InviteCode.parse("ABCD-EFGH")); assertNull(InviteCode.parse(""))
        assertNull(InviteCode.parse("1".repeat(26)))        // 1 is not in the alphabet
        assertNull(InviteCode.parse("A".repeat(27)))
    }
}
