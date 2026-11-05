package no.mummi.samling.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InviteLinkTest {
    private val id = InviteCode.generate()

    @Test fun buildThenParseRoundTrips() {
        assertEquals(id, InviteLink.parse(InviteLink.build(id)))
    }

    @Test fun parsesPlainCodeAndSharedMessage() {
        assertEquals(id, InviteLink.parse(InviteCode.format(id)))
        assertEquals(id, InviteLink.parse("Join: ${InviteLink.build(id)}"))
    }

    @Test fun ignoresQueryFragmentAndTrailingSlash() {
        assertEquals(id, InviteLink.parse("https://example.org/join/$id/?x=1#y"))
        assertEquals(id, InviteLink.parse("moomin://join/$id".replace("moomin://join", "/join")))
    }

    @Test fun rejectsLinksWithoutAValidCode() {
        assertNull(InviteLink.parse("https://example.org/join/"))
        assertNull(InviteLink.parse("https://example.org/join/NOTACODE"))
        assertNull(InviteLink.parse("hello"))
    }
}
