package no.mummi.samling.data

import java.net.URLEncoder

/**
 * Ready-made marketplace searches the user opens in the browser or the marketplace's own app.
 *
 * Marketplaces match every word, and sellers write the character in their own language ("Mummipappa",
 * not "Moominpappa") and the motif in free words ("tenker", "i dype tanker"). So when the mug's name
 * contains a known character, the search is just that character's local name; otherwise it is the
 * local word for Moomin plus the name. Norwegians often split compound words ("Mummi pappa") and spell
 * names two ways, so Finn gets the variants joined with OR (checked on finn.no: more hits than one spelling).
 */
object PriceLinks {
    private fun enc(q: String) = URLEncoder.encode(q.trim(), "UTF-8")

    /** English name pattern, Norwegian name as used in Finn listings, Finnish name. */
    private class Character(val pattern: Regex, val norwegian: List<String>, val finnish: String)

    private val characters = listOf(
        Character(Regex("\\bmoomin?pappa\\b", RegexOption.IGNORE_CASE), listOf("mummipappa", "mummi pappa"), "muumipappa"),
        Character(Regex("\\bmoomin?mamma\\b", RegexOption.IGNORE_CASE), listOf("mummimamma", "mummi mamma"), "muumimamma"),
        Character(Regex("\\bmoomintroll\\b", RegexOption.IGNORE_CASE), listOf("mummitroll", "mummitrollet", "mummi troll"), "muumipeikko"),
        Character(Regex("\\bsnorkmaiden\\b", RegexOption.IGNORE_CASE), listOf("snorkfrøken", "snorkfroken", "snork frøken"), "niiskuneiti"),
        Character(Regex("\\bsnufkin\\b", RegexOption.IGNORE_CASE), listOf("snusmumrikken", "snusmumriken"), "nuuskamuikkunen"),
        Character(Regex("\\blittle my\\b", RegexOption.IGNORE_CASE), listOf("lille my", "lillemy"), "pikku myy"),
        Character(Regex("\\bfillyjonk\\b", RegexOption.IGNORE_CASE), listOf("filifjonka", "fili fjonka"), "vilijonkka"),
        Character(Regex("\\bhemulen\\b", RegexOption.IGNORE_CASE), listOf("hemulen"), "hemuli"),
        Character(Regex("\\bstinky\\b", RegexOption.IGNORE_CASE), listOf("stinky"), "haisuli"),
        Character(Regex("\\bsniff\\b", RegexOption.IGNORE_CASE), listOf("sniff"), "nipsu"),
    )

    /** The character named first in [name], or null. */
    private fun characterIn(name: String): Character? =
        characters.mapNotNull { c -> c.pattern.find(name)?.let { it.range.first to c } }.minByOrNull { it.first }?.second

    /** The search words used by default for each marketplace; the user can change them per mug. */
    fun finnQuery(name: String, kind: Category = Category.Kopp, curated: String? = null): String {
        val word = when (kind) {
            Category.MiniKopp -> "minikopp"
            Category.Bolle -> "bolle"
            Category.Tallerken -> "asjett"       // what Norwegian sellers and shops call a plate
            Category.Kanne -> "kanne"
            Category.Sett -> "sett"
            else -> null
        }
        // What Norwegian shops call this mug beats the translated English name.
        if (curated != null) return if (word == null) curated else "$curated $word"
        val variants = characterIn(name)?.norwegian
        val base = variants?.joinToString(" OR ") { if (' ' in it) "\"$it\"" else it } ?: return "mummi $name" + (word?.let { " $it" } ?: "")
        return if (word == null) base else if (variants.size > 1) "($base) $word" else "$base $word"
    }

    /**
     * Finnish sellers use the Finnish mug name ("Uimahyppy", not "Dive"), so [nameFi] alone is the query when
     * the name has no known character. No extra "muumi" word: every word must match, and it would miss
     * "muumimuki" and similar compounds.
     */
    fun toriQuery(name: String, nameFi: String? = null, kind: Category = Category.Kopp): String {
        val word = when (kind) {
            Category.MiniKopp -> "minimuki"
            Category.Bolle -> "kulho"
            Category.Tallerken -> "lautanen"
            Category.Kanne -> "kaadin"
            Category.Sett -> "setti"
            else -> null
        }
        characterIn(name)?.let { return it.finnish + (word?.let { w -> " $w" } ?: "") }
        if (nameFi == null) return "muumi $name" + (word?.let { " $it" } ?: "")
        // "Vihreä" or "ABC O" alone would find anything, so these get the word for a Moomin mug in front
        val base = nameFi.replace(Regex("\\s*0[.,]\\d+\\s*l$", RegexOption.IGNORE_CASE), "").trim()
        val core = if (generic.matches(name.trim())) "muumimuki $base" else base
        return if (word == null) core else "$core $word"
    }

    /** Mugs whose name is only a colour, or an ABC letter: the names say nothing about Moomin. */
    private val generic = Regex("(?:ABC\\b.*|(?:Dark )?(?:Green|Blue|Rose|Yellow)(?: 0[.,]4l)?)", RegexOption.IGNORE_CASE)

    fun ebayQuery(name: String, kind: Category = Category.Kopp): String = "moomin $name" + when (kind) {
        Category.MiniKopp -> " mini mug"
        Category.Bolle -> " bowl"
        Category.Tallerken -> " plate"
        Category.Kanne -> " pitcher"
        Category.Sett -> " set"
        else -> ""
    }

    fun finnUrl(query: String) = "https://www.finn.no/recommerce/forsale/search?q=" + enc(query)
    fun toriUrl(query: String) = "https://www.tori.fi/recommerce/forsale/search?q=" + enc(query)

    /** eBay, restricted to completed and sold listings so the prices are real sales. */
    fun ebaySoldUrl(query: String) = "https://www.ebay.com/sch/i.html?_nkw=" + enc(query) + "&LH_Sold=1&LH_Complete=1"

    fun finn(name: String): String = finnUrl(finnQuery(name))   // for mugs
    fun tori(name: String, nameFi: String? = null): String = toriUrl(toriQuery(name, nameFi))
    fun ebaySold(name: String): String = ebaySoldUrl(ebayQuery(name))
}
