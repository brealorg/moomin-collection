package no.mummi.samling.sync

/**
 * Reads an invite from what was scanned or pasted: the plain code, or a link of the form
 * moomin://join/<code> (the app registers that scheme). Nothing hosts a web page for invites,
 * so the share message carries just the code.
 */
object InviteLink {
    /** The id inside a link, a plain code, or anything pasted with a code in it; null if there is none. */
    fun parse(text: String): String? {
        val trimmed = text.trim()
        InviteCode.parse(trimmed)?.let { return it }
        val tail = trimmed.substringAfter("/join/", missingDelimiterValue = "")
            .substringBefore('?').substringBefore('#').trimEnd('/')
        return if (tail.isEmpty()) null else InviteCode.parse(tail)
    }
}
