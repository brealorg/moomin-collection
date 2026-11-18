package no.mummi.samling.data

import java.text.Normalizer

/**
 * The one search rule used everywhere in the app: case and accents do not matter, so "lomakuume" finds
 * "Lomakuumetta", "kjaerlighet" finds "kjærlighet" and "snorkfroken" finds "Snorkfrøken".
 */
object Search {
    private val marks = Regex("\\p{Mn}+")

    /** Lowercase, accents removed, æ/ø/œ/ß spelled out, runs of spaces/punctuation made one space. */
    fun key(s: String): String = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
        .replace(marks, "")
        .replace("æ", "ae").replace("ø", "o").replace("œ", "oe").replace("ß", "ss")
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim()

    /** True when [query] is blank or appears inside any of [texts]. */
    fun matches(query: String, texts: Iterable<String?>): Boolean {
        val q = key(query).ifEmpty { return true }
        return texts.any { it != null && key(it).contains(q) }
    }

    fun matches(query: String, vararg texts: String?): Boolean = matches(query, texts.asIterable())
}
