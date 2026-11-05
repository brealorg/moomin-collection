package no.mummi.samling.sync

import java.security.SecureRandom

/**
 * The invite code is the shared collection's id: 130 random bits as 26 letters/digits, shown in
 * groups of four. Knowing it is what gives access (it cannot be guessed or listed), so share it
 * only with people who should see the collection.
 */
object InviteCode {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
    const val LENGTH = 26

    fun generate(random: SecureRandom = SecureRandom()): String =
        buildString { repeat(LENGTH) { append(ALPHABET[random.nextInt(ALPHABET.length)]) } }

    /** "ABCD-EFGH-…" for showing and typing. */
    fun format(id: String): String = id.chunked(4).joinToString("-")

    /** The id for what the user typed or pasted (spaces, dashes and case ignored), or null if it is not a valid code. */
    fun parse(input: String): String? {
        val id = input.uppercase().filter { it.isLetterOrDigit() }
        return id.takeIf { it.length == LENGTH && it.all { c -> c in ALPHABET } }
    }
}
