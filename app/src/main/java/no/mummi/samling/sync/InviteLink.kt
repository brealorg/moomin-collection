package no.mummi.samling.sync

/**
 * An invite as a link: https://<host>/join/<code>. The same text is what the QR code holds, and the app
 * also understands the plain code and the moomin://join/<code> form.
 */
object InviteLink {
    const val HOST = "mummisamling-8ade8.web.app"
    const val PATH = "/join/"

    fun build(id: String): String = "https://$HOST$PATH$id"

    /** The id inside a link, a plain code, or anything pasted with a code in it; null if there is none. */
    fun parse(text: String): String? {
        val trimmed = text.trim()
        InviteCode.parse(trimmed)?.let { return it }
        val tail = trimmed.substringAfter("/join/", missingDelimiterValue = "")
            .substringBefore('?').substringBefore('#').trimEnd('/')
        return if (tail.isEmpty()) null else InviteCode.parse(tail)
    }
}
